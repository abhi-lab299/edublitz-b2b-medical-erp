package com.edublitz.productservice.dto;

import com.edublitz.productservice.model.MedicineReturn;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MedicineReturnRequest {
    @NotBlank private String inventoryItemId;
    private String orderNumber;
    @Min(1) private int quantity;
    @NotNull private MedicineReturn.ReturnReason reason;
    @NotNull private MedicineReturn.ReturnCondition condition;
    private String notes;
}