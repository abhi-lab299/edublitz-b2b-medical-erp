package com.edublitz.productservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockAllocation {

    private String reservationId;

    private String inventoryItemId;

    private String batchNumber;

    private String warehouseId;

    private int quantity;
}