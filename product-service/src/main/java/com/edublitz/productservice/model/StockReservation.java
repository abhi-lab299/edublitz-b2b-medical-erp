package com.edublitz.productservice.model;

import com.edublitz.productservice.dto.StockAllocation;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "stock_reservations")
public class StockReservation {

    @Id
    private String id;

    @Indexed(unique = true)
    private String reservationId;

    @Indexed
    private String orderId;

    private String productId;

    private String warehouseId;

    private int requestedQuantity;

    private List<StockAllocation> allocations;

    private ReservationStatus status;

    @CreatedDate
    private Instant createdAt;

    private Instant releasedAt;

    public enum ReservationStatus {
        ACTIVE,
        RELEASED
    }
}