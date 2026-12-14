package com.edublitz.orderservice.service;

import com.edublitz.orderservice.client.ProductServiceClient;
import com.edublitz.orderservice.client.UserServiceClient;
import com.edublitz.orderservice.dto.CreateOrderRequest;
import com.edublitz.orderservice.dto.RecordPaymentRequest;
import com.edublitz.orderservice.exception.BadRequestException;
import com.edublitz.orderservice.exception.ResourceNotFoundException;
import com.edublitz.orderservice.model.Order;
import com.edublitz.orderservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final MongoTemplate mongoTemplate;
    private final ProductServiceClient productServiceClient;
    private final UserServiceClient userServiceClient;
    private final OrderNotificationService orderNotificationService;

    private static final AtomicInteger SEQUENCE =
            new AtomicInteger(10000);

    // --------------------------------------------------
    // CREATE ORDER
    // --------------------------------------------------

    public Order createOrder(
            CreateOrderRequest request,
            String userId,
            String userEmail,
            String orgId,
            String orgName,
            String bearerToken) {

        List<Order.OrderItem> items =
                buildOrderItems(request.getItems(), request.getDistributorOrgId(), bearerToken);

        BigDecimal subtotal = items.stream()
                .map(Order.OrderItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal gstAmount = items.stream()
                .map(item -> item.getLineTotal()
                        .multiply(item.getGstRate())
                        .divide(
                                BigDecimal.valueOf(100),
                                2,
                                RoundingMode.HALF_UP
                        ))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal total = subtotal.add(gstAmount);

        String lookupDistributorId = "demo-org-001".equals(request.getDistributorOrgId())
                ? "6b16f712a235e775c48c0526" : request.getDistributorOrgId();
        String distributorContactEmail = userServiceClient.getOrganizationContactEmail(
                lookupDistributorId, bearerToken);

        Order order = Order.builder()
                .orderNumber(generateOrderNumber())
                .buyerOrgId(orgId)
                .buyerOrgName(orgName)
                .distributorOrgId(request.getDistributorOrgId())
                .distributorContactEmail(distributorContactEmail)
                .createdByUserId(userId)
                .createdByEmail(userEmail)
                .items(items)
                .status(Order.OrderStatus.PENDING)
                .subtotal(subtotal)
                .gstAmount(gstAmount)
                .totalAmount(total)
                .shippingAddress(request.getShippingAddress())
                .notes(request.getNotes())
                .build();

        Order saved = orderRepository.save(order);
        orderNotificationService.orderCreated(saved);
        return saved;
    }

    // --------------------------------------------------
    // GET ORDERS
    // --------------------------------------------------

    public Order getOrder(String id) {

        return orderRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Order not found: " + id
                        )
                );
    }

    public Order getOrderByNumber(String orderNumber) {

        return orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Order not found: " + orderNumber
                        )
                );
    }

    public Page<Order> getOrdersByBuyer(
            String buyerOrgId,
            Pageable pageable) {

        return orderRepository.findByBuyerOrgId(
                buyerOrgId,
                pageable
        );
    }

    public Page<Order> getOrdersByDistributor(
            String distributorOrgId,
            Pageable pageable) {

        return orderRepository.findByDistributorOrgId(
                distributorOrgId,
                pageable
        );
    }

    // --------------------------------------------------
    // DELETE PENDING ORDER
    // --------------------------------------------------

    public void deletePendingOrder(
            String id,
            String buyerOrgId) {

        Order order = getOrder(id);

        if (!buyerOrgId.equals(order.getBuyerOrgId())) {
            throw new BadRequestException(
                    "You can only delete your own orders"
            );
        }

        if (order.getStatus() != Order.OrderStatus.PENDING) {
            throw new BadRequestException(
                    "Only pending orders can be deleted"
            );
        }

        orderRepository.delete(order);

        log.info(
                "Pending order deleted: {}",
                order.getOrderNumber()
        );
    }

    // --------------------------------------------------
    // APPROVE ORDER AND RESERVE STOCK
    // --------------------------------------------------

    public Order approveOrder(
            String id,
            String approvedByUserId,
            String bearerToken) {

        Order order = getOrder(id);

        validateTransition(
                order.getStatus(),
                Order.OrderStatus.APPROVED
        );

        List<String> attemptedReservationIds = new ArrayList<>();

        try {

            for (Order.OrderItem item : order.getItems()) {

                String reservationId = item.getReservationId();

                if (reservationId == null
                        || reservationId.isBlank()) {

                    throw new IllegalStateException(
                            "Reservation ID missing for product: "
                                    + item.getProductId()
                    );
                }

                // Add before calling Product Service.
                // This also handles network timeout after server-side success.
                attemptedReservationIds.add(reservationId);

                List<Order.StockAllocation> allocations =
                        productServiceClient.reserveStockWithAllocations(
                                reservationId,
                                item.getProductId(),
                                item.getQuantity()
                        );

                if (allocations == null || allocations.isEmpty()) {
                    throw new BadRequestException(
                            "Insufficient stock for product: "
                                    + item.getProductName()
                    );
                }

                int allocatedQuantity = allocations.stream()
                        .mapToInt(Order.StockAllocation::getQuantity)
                        .sum();

                if (allocatedQuantity != item.getQuantity()) {
                    throw new BadRequestException(
                            "Stock allocation quantity mismatch for product: "
                                    + item.getProductName()
                    );
                }

                item.setStockAllocations(allocations);
            }

            order.setStatus(Order.OrderStatus.APPROVED);
            order.setApprovedByUserId(approvedByUserId);
            order.setApprovedAt(Instant.now());

            // If save fails, catch block attempts to release reservations.
            Order saved = orderRepository.save(order);
            orderNotificationService.orderApproved(saved);
            return saved;

        } catch (RuntimeException approvalError) {

            log.error(
                    "Order approval failed for order {}. "
                            + "Attempting rollback of {} reservations.",
                    order.getOrderNumber(),
                    attemptedReservationIds.size(),
                    approvalError
            );

            rollbackReservations(attemptedReservationIds);

            throw new BadRequestException(
                    "Order approval failed because stock could not be "
                            + "reserved or order could not be saved. "
                            + "Please verify the order and inventory."
            );
        }
    }

    // --------------------------------------------------
    // STOCK ROLLBACK
    // --------------------------------------------------

    private void rollbackReservations(
            List<String> reservationIds) {

        for (String reservationId : reservationIds) {

            try {

                productServiceClient.releaseStock(reservationId);

            } catch (RuntimeException rollbackError) {

                log.error(
                        "CRITICAL: Stock rollback failed for reservation {}. "
                                + "Manual inventory reconciliation required.",
                        reservationId,
                        rollbackError
                );
            }
        }
    }

    // --------------------------------------------------
    // REJECT ORDER
    // --------------------------------------------------

    public Order rejectOrder(
            String id,
            String reason,
            String rejectedByUserId) {

        Order order = getOrder(id);

        validateTransition(
                order.getStatus(),
                Order.OrderStatus.REJECTED
        );

        order.setStatus(Order.OrderStatus.REJECTED);
        order.setRejectionReason(reason);

        Order saved = orderRepository.save(order);
        orderNotificationService.orderRejected(saved);
        return saved;
    }

    // --------------------------------------------------
    // DISPATCH ORDER
    // --------------------------------------------------

    public Order dispatchOrder(
            String id,
            String trackingNumber,
            String dispatchedByUserId) {

        Order order = getOrder(id);

        validateTransition(
                order.getStatus(),
                Order.OrderStatus.DISPATCHED
        );

        order.setStatus(Order.OrderStatus.DISPATCHED);
        order.setTrackingNumber(trackingNumber);
        order.setDispatchedByUserId(dispatchedByUserId);
        order.setDispatchedAt(Instant.now());

        order.setInvoice(generateInvoice(order));

        Order saved = orderRepository.save(order);
        orderNotificationService.orderDispatched(saved);
        return saved;
    }

    // --------------------------------------------------
    // DELIVERY OPERATOR CLAIM
    // --------------------------------------------------

    public Order claimDelivery(String id, String driverUserId) {
        if (driverUserId == null || driverUserId.isBlank()) {
            throw new BadRequestException("Authenticated user is required");
        }

        // Atomic conditional update prevents two drivers claiming the same order concurrently.
        Query claimQuery = Query.query(
                Criteria.where("_id").is(id)
                        .and("status").is(Order.OrderStatus.APPROVED)
                        .and("assignedDriverUserId").is(null)
        );
        Update claimUpdate = new Update().set("assignedDriverUserId", driverUserId);
        Order claimed = mongoTemplate.findAndModify(
                claimQuery,
                claimUpdate,
                FindAndModifyOptions.options().returnNew(true),
                Order.class
        );
        if (claimed != null) return claimed;

        Order current = getOrder(id);
        if (current.getStatus() != Order.OrderStatus.APPROVED) {
            throw new BadRequestException("Only approved orders can be claimed for delivery");
        }
        if (driverUserId.equals(current.getAssignedDriverUserId())) {
            return current; // Safe retry after a network timeout.
        }
        throw new BadRequestException("This order has already been claimed by another delivery operator");
    }

    // --------------------------------------------------
    // CONFIRM DELIVERY
    // --------------------------------------------------

    public Order confirmDelivery(
            String id,
            String confirmedByUserId) {

        Order order = getOrder(id);

        validateTransition(
                order.getStatus(),
                Order.OrderStatus.DELIVERED
        );

        order.setStatus(Order.OrderStatus.DELIVERED);
        order.setDeliveredAt(Instant.now());
        order.setDeliveryConfirmedBy(confirmedByUserId);

        Order saved = orderRepository.save(order);
        orderNotificationService.orderDelivered(saved);
        return saved;
    }

    // --------------------------------------------------
    // CANCEL ORDER
    // --------------------------------------------------

    public Order cancelOrder(
            String id,
            String cancelledByUserId,
            String bearerToken) {

        Order order = getOrder(id);

        if (order.getStatus() == Order.OrderStatus.DISPATCHED
                || order.getStatus() == Order.OrderStatus.DELIVERED) {

            throw new BadRequestException(
                    "Cannot cancel an order that has been dispatched "
                            + "or delivered"
            );
        }

        if (order.getStatus() == Order.OrderStatus.CANCELLED) {
            throw new BadRequestException(
                    "Order is already cancelled"
            );
        }

        if (order.getStatus() == Order.OrderStatus.APPROVED
                || order.getStatus() == Order.OrderStatus.PROCESSING) {

            for (Order.OrderItem item : order.getItems()) {

                String reservationId = item.getReservationId();

                if (reservationId == null
                        || reservationId.isBlank()) {

                    throw new BadRequestException(
                            "Cannot safely cancel order. Reservation ID "
                                    + "is missing for product: "
                                    + item.getProductName()
                    );
                }
            }

            // Release by reservation ID.
            // Product Service must make this operation idempotent.
            for (Order.OrderItem item : order.getItems()) {

                productServiceClient.releaseStock(
                        item.getReservationId()
                );
            }
        }

        order.setStatus(Order.OrderStatus.CANCELLED);

        return orderRepository.save(order);
    }

    // --------------------------------------------------
    // BUILD ORDER ITEMS
    // --------------------------------------------------

    private List<Order.OrderItem> buildOrderItems(
            List<CreateOrderRequest.OrderItemRequest> requests,
            String requestedDistributorOrgId,
            String bearerToken) {

        List<Order.OrderItem> items = new ArrayList<>();

        for (CreateOrderRequest.OrderItemRequest req : requests) {

            if (req.getQuantity() <= 0) {
                throw new BadRequestException(
                        "Product quantity must be greater than zero"
                );
            }

            Map<String, Object> product =
                    productServiceClient.getProduct(
                            req.getProductId(),
                            bearerToken
                    );

            String actualDistributorId = String.valueOf(product.get("distributorId"));
            if (requestedDistributorOrgId == null || requestedDistributorOrgId.isBlank()
                    || !requestedDistributorOrgId.equals(actualDistributorId)) {
                throw new BadRequestException(
                        "All products in an order must belong to the selected distributor");
            }

            BigDecimal unitPrice =
                    productServiceClient.getWholesalePrice(product);

            Double gstRate =
                    productServiceClient.getGstRate(product);

            BigDecimal lineTotal =
                    unitPrice.multiply(
                            BigDecimal.valueOf(req.getQuantity())
                    );

            items.add(
                    Order.OrderItem.builder()
                            .productId(req.getProductId())
                            .productSku((String) product.get("sku"))
                            .productName((String) product.get("name"))
                            .quantity(req.getQuantity())
                            .unitPrice(unitPrice)
                            .gstRate(BigDecimal.valueOf(gstRate))
                            .lineTotal(lineTotal)
                            .reservationId(UUID.randomUUID().toString())
                            .build()
            );
        }

        return items;
    }

    // --------------------------------------------------
    // INVOICE
    // --------------------------------------------------

    public Order recordPayment(String id, RecordPaymentRequest request, String recordedByUserId) {
        BigDecimal paymentAmount = request.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (paymentAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Payment amount must be greater than zero");
        }

        Order current = getOrder(id);
        if (current.getInvoice() == null) {
            throw new BadRequestException("Invoice is available only after dispatch");
        }

        Order.PaymentEntry entry = Order.PaymentEntry.builder()
                .amount(paymentAmount)
                .paymentMethod(request.getPaymentMethod())
                .referenceNumber(request.getReferenceNumber())
                .notes(request.getNotes())
                .recordedByUserId(recordedByUserId)
                .recordedAt(Instant.now())
                .build();

        // Conditional atomic update prevents concurrent requests from overpaying an invoice.
        Query paymentQuery = Query.query(
                Criteria.where("_id").is(id)
                        .and("invoice.balanceDue").gte(paymentAmount)
        );
        Update paymentUpdate = new Update()
                .inc("invoice.amountPaid", paymentAmount)
                .inc("invoice.balanceDue", paymentAmount.negate())
                .set("invoice.paymentStatus", "PARTIAL")
                .push("invoice.paymentHistory").value(entry);
        Order saved = mongoTemplate.findAndModify(
                paymentQuery,
                paymentUpdate,
                FindAndModifyOptions.options().returnNew(true),
                Order.class
        );

        if (saved == null) {
            Order latest = getOrder(id);
            BigDecimal balance = latest.getInvoice() == null || latest.getInvoice().getBalanceDue() == null
                    ? BigDecimal.ZERO
                    : latest.getInvoice().getBalanceDue();
            throw new BadRequestException("Payment exceeds the current outstanding balance: " + balance);
        }

        if (saved.getInvoice().getBalanceDue().compareTo(BigDecimal.ZERO) <= 0) {
            Query paidQuery = Query.query(Criteria.where("_id").is(id)
                    .and("invoice.balanceDue").lte(BigDecimal.ZERO));
            mongoTemplate.updateFirst(paidQuery,
                    new Update().set("invoice.paymentStatus", "PAID"), Order.class);
            saved.getInvoice().setPaymentStatus("PAID");
        }

        orderNotificationService.paymentRecorded(saved, paymentAmount);
        return saved;
    }

    private Order.Invoice generateInvoice(Order order) {

        String invoiceNum =
                "INV-" + order.getOrderNumber()
                        .replace("MED-ORD-", "");

        return Order.Invoice.builder()
                .invoiceNumber(invoiceNum)
                .invoiceDate(Instant.now())
                .subtotal(order.getSubtotal())
                .gstAmount(order.getGstAmount())
                .totalAmount(order.getTotalAmount())
                .paymentTerms("NET-30")
                .paymentStatus("PENDING")
                .amountPaid(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .balanceDue(order.getTotalAmount())
                .build();
    }

    // --------------------------------------------------
    // ORDER NUMBER
    // --------------------------------------------------

    private String generateOrderNumber() {

        String date = DateTimeFormatter.ofPattern("yyyyMMdd")
                .withZone(ZoneOffset.UTC)
                .format(Instant.now());

        return "MED-ORD-" + date + "-"
                + SEQUENCE.incrementAndGet();
    }

    // --------------------------------------------------
    // STATUS TRANSITIONS
    // --------------------------------------------------

    private void validateTransition(
            Order.OrderStatus current,
            Order.OrderStatus target) {

        boolean valid = switch (target) {

            case APPROVED ->
                    current == Order.OrderStatus.PENDING;

            case REJECTED ->
                    current == Order.OrderStatus.PENDING;

            case PROCESSING ->
                    current == Order.OrderStatus.APPROVED;

            case DISPATCHED ->
                    current == Order.OrderStatus.APPROVED
                            || current == Order.OrderStatus.PROCESSING;

            case DELIVERED ->
                    current == Order.OrderStatus.DISPATCHED;

            case CANCELLED ->
                    current != Order.OrderStatus.DELIVERED
                            && current != Order.OrderStatus.CANCELLED;

            default -> false;
        };

        if (!valid) {
            throw new BadRequestException(
                    "Cannot transition order from "
                            + current + " to " + target
            );
        }
    }
}