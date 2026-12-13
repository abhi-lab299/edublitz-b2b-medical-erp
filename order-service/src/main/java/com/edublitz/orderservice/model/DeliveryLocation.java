package com.edublitz.orderservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** GPS breadcrumb submitted by an authenticated distributor while an order is in transit. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "delivery_locations")
public class DeliveryLocation {
    @Id
    private String id;

    @Indexed
    private String orderId;

    private String orderNumber;
    private String distributorOrgId;
    private String submittedByUserId;
    private double latitude;
    private double longitude;
    private Double accuracyMeters;
    private Double speedMetersPerSecond;
    private Double headingDegrees;

    @Indexed
    private Instant recordedAt;

    private Instant receivedAt;
}
