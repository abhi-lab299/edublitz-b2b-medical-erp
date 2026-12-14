package com.edublitz.orderservice.controller;

import com.edublitz.orderservice.dto.CreateOrderRequest;
import com.edublitz.orderservice.dto.RecordPaymentRequest;
import com.edublitz.orderservice.model.Order;
import com.edublitz.orderservice.security.JwtService;
import com.edublitz.orderservice.service.OrderService;
import com.edublitz.orderservice.service.InvoicePdfService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.math.BigDecimal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
@Tag(name = "Orders", description = "Order lifecycle management")
@SecurityRequirement(name = "bearerAuth")
public class OrderController {

    private final OrderService orderService;
    private final JwtService jwtService;
    private final InvoicePdfService invoicePdfService;

    // Optional compatibility mapping for records created before organization IDs were normalized.
    @Value("${legacy.distributor-org-id:}")
    private String legacyDistributorOrgId;

    @Value("${legacy.distributor-id:}")
    private String legacyDistributorId;

    @PostMapping
    @PreAuthorize("hasRole('HOSPITAL')")
    @Operation(summary = "Create a new purchase order")
    public ResponseEntity<Order> createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @AuthenticationPrincipal UserDetails userDetails,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String userId = jwtService.extractUserId(token);
        String orgId = jwtService.extractOrgId(token);

        Order order = orderService.createOrder(
                request,
                userId,
                userDetails.getUsername(),
                orgId,
                null,
                token
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get order by ID")
    public ResponseEntity<Order> getById(@PathVariable String id, HttpServletRequest request) {
        Order order = orderService.getOrder(id);
        assertOrderPartyAccess(order, request);
        return ResponseEntity.ok(order);
    }

    @GetMapping("/number/{orderNumber}")
    public ResponseEntity<Order> getByNumber(
            @PathVariable String orderNumber,
            HttpServletRequest request
    ) {
        Order order = orderService.getOrderByNumber(orderNumber);
        assertOrderPartyAccess(order, request);
        return ResponseEntity.ok(order);
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('HOSPITAL')")
    @Operation(summary = "Get orders placed by my organization")
    public ResponseEntity<Page<Order>> getMyOrders(
            @AuthenticationPrincipal UserDetails userDetails,
            HttpServletRequest httpRequest,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        String token = extractToken(httpRequest);
        String orgId = jwtService.extractOrgId(token);

        return ResponseEntity.ok(
                orderService.getOrdersByBuyer(orgId, pageable)
        );
    }

    @GetMapping("/incoming")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'ADMIN')")
    @Operation(summary = "Get incoming orders for my distributor org")
    public ResponseEntity<Page<Order>> getIncomingOrders(
            HttpServletRequest httpRequest,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        String token = extractToken(httpRequest);
        String orgId = jwtService.extractOrgId(token);

        // Apply the legacy bridge only when both IDs are explicitly configured.
        String distributorId = legacyMappingEnabled() && legacyDistributorOrgId.equals(orgId)
                ? legacyDistributorId : orgId;

        return ResponseEntity.ok(
                orderService.getOrdersByDistributor(
                        distributorId,
                        pageable
                )
        );
    }

    @PatchMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'ADMIN')")
    @Operation(summary = "Approve a pending order")
    public ResponseEntity<Order> approve(
            @PathVariable String id,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String userId = jwtService.extractUserId(token);
        assertDistributorAccess(orderService.getOrder(id), httpRequest);

        return ResponseEntity.ok(
                orderService.approveOrder(id, userId, token)
        );
    }

    @PatchMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'ADMIN')")
    @Operation(summary = "Reject a pending order")
    public ResponseEntity<Order> reject(
            @PathVariable String id,
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String userId = jwtService.extractUserId(token);
        assertDistributorAccess(orderService.getOrder(id), httpRequest);

        return ResponseEntity.ok(
                orderService.rejectOrder(
                        id,
                        body.get("reason"),
                        userId
                )
        );
    }

    @PostMapping("/{id}/driver/claim")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'DRIVER')")
    @Operation(summary = "Claim an approved order for delivery")
    public ResponseEntity<Order> claimDelivery(
            @PathVariable String id,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        assertDistributorAccess(orderService.getOrder(id), httpRequest);
        return ResponseEntity.ok(orderService.claimDelivery(
                id, jwtService.extractUserId(token)));
    }

    @PatchMapping("/{id}/dispatch")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'ADMIN')")
    @Operation(summary = "Mark order as dispatched")
    public ResponseEntity<Order> dispatch(
            @PathVariable String id,
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String userId = jwtService.extractUserId(token);
        assertDistributorAccess(orderService.getOrder(id), httpRequest);

        return ResponseEntity.ok(
                orderService.dispatchOrder(
                        id,
                        body.get("trackingNumber"),
                        userId
                )
        );
    }

    @PatchMapping("/{id}/deliver")
    @PreAuthorize("hasRole('HOSPITAL')")
    @Operation(summary = "Confirm delivery of an order")
    public ResponseEntity<Order> confirmDelivery(
            @PathVariable String id,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String userId = jwtService.extractUserId(token);
        assertHospitalBuyerAccess(orderService.getOrder(id), httpRequest);

        return ResponseEntity.ok(
                orderService.confirmDelivery(id, userId)
        );
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('HOSPITAL', 'ADMIN')")
    @Operation(summary = "Cancel an order")
    public ResponseEntity<Order> cancel(
            @PathVariable String id,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String userId = jwtService.extractUserId(token);
        assertHospitalBuyerAccess(orderService.getOrder(id), httpRequest);

        return ResponseEntity.ok(
                orderService.cancelOrder(id, userId, token)
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('HOSPITAL')")
    @Operation(summary = "Delete my pending order")
    public ResponseEntity<Void> deletePendingOrder(
            @PathVariable String id,
            HttpServletRequest httpRequest
    ) {
        String token = extractToken(httpRequest);
        String orgId = jwtService.extractOrgId(token);
        assertHospitalBuyerAccess(orderService.getOrder(id), httpRequest);

        orderService.deletePendingOrder(id, orgId);

        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/payments")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'ADMIN')")
    public ResponseEntity<Order> recordPayment(
            @PathVariable String id,
            @Valid @RequestBody RecordPaymentRequest body,
            HttpServletRequest request) {
        String token = extractToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        String orgId = jwtService.extractOrgId(token);
        String userId = jwtService.extractUserId(token);
        Order order = orderService.getOrder(id);
        if (!"ADMIN".equals(role) && !("DISTRIBUTOR".equals(role) && isOwnDistributor(orgId, order))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(orderService.recordPayment(id, body, userId));
    }

    @GetMapping("/{id}/invoice/pdf")
    public ResponseEntity<byte[]> downloadInvoice(
            @PathVariable String id,
            HttpServletRequest request) {
        String token = extractToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        String orgId = jwtService.extractOrgId(token);
        Order order = orderService.getOrder(id);
        boolean allowed = "ADMIN".equals(role)
                || ("HOSPITAL".equals(role) && orgId != null && orgId.equals(order.getBuyerOrgId()))
                || ("DISTRIBUTOR".equals(role) && isOwnDistributor(orgId, order));
        if (!allowed) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (order.getInvoice() == null) return ResponseEntity.status(HttpStatus.CONFLICT).build();
        byte[] pdf = invoicePdfService.generate(order);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + order.getInvoice().getInvoiceNumber() + ".pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    private void assertOrderPartyAccess(Order order, HttpServletRequest request) {
        String role = normalizedRole(jwtService.extractRole(extractToken(request)));
        if ("ADMIN".equals(role)) return;
        String orgId = jwtService.extractOrgId(extractToken(request));
        boolean hospital = "HOSPITAL".equals(role) && orgId != null
                && orgId.equals(order.getBuyerOrgId());
        boolean distributor = "DISTRIBUTOR".equals(role) && isOwnDistributor(orgId, order);
        boolean assignedDriver = "DRIVER".equals(role)
                && java.util.Objects.equals(jwtService.extractUserId(extractToken(request)), order.getAssignedDriverUserId());
        if (!hospital && !distributor && !assignedDriver) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not allowed to access this order");
        }
    }

    private void assertDistributorAccess(Order order, HttpServletRequest request) {
        String token = extractToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        if ("ADMIN".equals(role)) return;
        String orgId = jwtService.extractOrgId(token);
        boolean driverOwnsOrg = "DRIVER".equals(role) && isOwnDistributor(orgId, order);
        if (!driverOwnsOrg && (!"DISTRIBUTOR".equals(role) || !isOwnDistributor(orgId, order))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This order does not belong to your distributor organization");
        }
    }

    private void assertHospitalBuyerAccess(Order order, HttpServletRequest request) {
        String token = extractToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        if ("ADMIN".equals(role)) return;
        String orgId = jwtService.extractOrgId(token);
        if (!"HOSPITAL".equals(role) || orgId == null || !orgId.equals(order.getBuyerOrgId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are not allowed to modify this order");
        }
    }

    private boolean isOwnDistributor(String orgId, Order order) {
        return orgId != null && (orgId.equals(order.getDistributorOrgId())
                || (legacyMappingEnabled() && legacyDistributorOrgId.equals(orgId)
                && legacyDistributorId.equals(order.getDistributorOrgId())));
    }

    private boolean legacyMappingEnabled() {
        return legacyDistributorOrgId != null && !legacyDistributorOrgId.isBlank()
                && legacyDistributorId != null && !legacyDistributorId.isBlank();
    }

    private String normalizedRole(String role) {
        return role == null ? "" : role.replace("ROLE_", "");
    }

    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");

        return (header != null && header.startsWith("Bearer "))
                ? header.substring(7)
                : "";
    }
}