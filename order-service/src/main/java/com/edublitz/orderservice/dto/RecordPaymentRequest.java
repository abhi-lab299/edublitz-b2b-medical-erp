package com.edublitz.orderservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class RecordPaymentRequest {
    @NotNull
    @DecimalMin(value = "0.01")
    private BigDecimal amount;

    @NotBlank
    @Pattern(regexp = "CASH|UPI|BANK_TRANSFER|CHEQUE|OTHER")
    private String paymentMethod;

    @Size(max = 120)
    private String referenceNumber;

    @Size(max = 500)
    private String notes;
}