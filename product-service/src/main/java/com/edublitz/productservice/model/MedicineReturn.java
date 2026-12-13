package com.edublitz.productservice.model;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.Instant;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
@Document(collection = "medicine_returns")
public class MedicineReturn {
    @Id private String id;
    @Indexed private String inventoryItemId;
    @Indexed private String distributorId;
    private String productId;
    private String productSku;
    private String productName;
    private String batchNumber;
    private String orderNumber;
    private int quantity;
    private ReturnReason reason;
    private ReturnCondition condition;
    private String notes;
    private String receivedByUser;
    private String decision;
    @CreatedDate private Instant createdAt;

    public enum ReturnReason { DAMAGED, EXPIRED, INCORRECT_MEDICINE, CUSTOMER_RETURN, OTHER }
    public enum ReturnCondition { RESTOCKABLE, QUARANTINE }
}