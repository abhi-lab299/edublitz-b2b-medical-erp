package com.edublitz.orderservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "orders")
@CompoundIndex(name = "buyer_status_idx", def = "{'buyerOrgId': 1, 'status': 1}")
@CompoundIndex(name = "distributor_status_idx", def = "{'distributorOrgId': 1, 'status': 1}")
public class Order {

    @Id
    private String id;

    @Indexed(unique = true)
    private String orderNumber;

    @Indexed
    private String buyerOrgId;
    private String buyerOrgName;

    @Indexed
    private String distributorOrgId;
    private String distributorOrgName;
    private String distributorContactEmail;

    private String createdByUserId;
    private String createdByEmail;

    private List<OrderItem> items;

    private OrderStatus status;

    private BigDecimal subtotal;
    private BigDecimal gstAmount;
    private BigDecimal totalAmount;

    private String shippingAddress;

    private String notes;
    private Prescription prescription;
    private String rejectionReason;

    private String approvedByUserId;
    private Instant approvedAt;

    private String assignedDriverUserId;
    private String dispatchedByUserId;
    private Instant dispatchedAt;
    private String trackingNumber;

    private Instant deliveredAt;
    private String deliveryConfirmedBy;

    private Invoice invoice;

    @CreatedDate
    @Indexed
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    public enum OrderStatus {
        DRAFT,
        PENDING,
        APPROVED,
        REJECTED,
        PROCESSING,
        DISPATCHED,
        DELIVERED,
        CANCELLED
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderItem {

        private String productId;
        private String productSku;
        private String productName;

        private int quantity;

        private BigDecimal unitPrice;
        private BigDecimal gstRate;
        private BigDecimal lineTotal;

        // Stable ID created when the order item is created.
        private String reservationId;

        // Exact inventory batches reserved for this order item.
        private List<StockAllocation> stockAllocations;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StockAllocation {

        private String reservationId;

        private String inventoryItemId;

        private String batchNumber;

        private String warehouseId;

        private int quantity;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Prescription {

        private String fileId;
        private String fileName;
        private String contentType;
        private long fileSize;
        private String uploadedByUserId;
        private Instant uploadedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Invoice {

        private String invoiceNumber;
        private Instant invoiceDate;
        private BigDecimal subtotal;
        private BigDecimal gstAmount;
        private BigDecimal totalAmount;
        private String paymentTerms;
        private String paymentStatus;
        private BigDecimal amountPaid;
        private BigDecimal balanceDue;
        private List<PaymentEntry> paymentHistory;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PaymentEntry {
        private BigDecimal amount;
        private String paymentMethod;
        private String referenceNumber;
        private String notes;
        private String recordedByUserId;
        private Instant recordedAt;
    }
}