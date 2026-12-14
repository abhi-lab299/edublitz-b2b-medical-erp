package com.edublitz.productservice.model;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.Instant;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
@Document(collection = "inventory_audit_logs")
public class InventoryAuditLog {
    @Id private String id;
    @Indexed private String inventoryItemId;
    @Indexed private String distributorId;
    private String productId;
    private String batchNumber;
    private String action;
    private int quantityChange;
    private int quantityBefore;
    private int quantityAfter;
    private int quantityReservedBefore;
    private int quantityReservedAfter;
    private String reason;
    private String referenceId;
    private String performedBy;
    @CreatedDate private Instant createdAt;
}