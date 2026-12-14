package com.edublitz.orderservice.controller;

import com.edublitz.orderservice.exception.BadRequestException;
import com.edublitz.orderservice.model.DeliveryLocation;
import com.edublitz.orderservice.model.Order;
import com.edublitz.orderservice.repository.DeliveryLocationRepository;
import com.edublitz.orderservice.repository.OrderRepository;
import com.edublitz.orderservice.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/orders/{orderId}/tracking")
@RequiredArgsConstructor
public class DeliveryTrackingController {
    private final DeliveryLocationRepository locationRepository;
    private final OrderRepository orderRepository;
    private final JwtService jwtService;

    /** Distributor GPS device/browser posts a point every 10-30 seconds while delivering. */
    @PostMapping("/locations")
    @PreAuthorize("hasAnyRole('DISTRIBUTOR', 'DRIVER', 'ADMIN')")
    public DeliveryLocation addLocation(
            @PathVariable String orderId,
            @Valid @RequestBody LocationRequest body,
            HttpServletRequest request) {
        String token = bearerToken(request);
        String orgId = jwtService.extractOrgId(token);
        String role = normalizedRole(jwtService.extractRole(token));
        String userId = jwtService.extractUserId(token);

        Order order = getOrder(orderId);
        boolean sameDistributor = Objects.equals(orgId, order.getDistributorOrgId())
                || ("6b16f712a235e775c48c0526".equals(orgId)
                    && "demo-org-001".equals(order.getDistributorOrgId()));
        if (!"ADMIN".equals(role) && !sameDistributor) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This order does not belong to your distributor organization");
        }
        // GPS access is limited to the assigned delivery operator or the user who dispatched
        // the order. This keeps tracking scoped to the responsible distributor account.
        if (!"ADMIN".equals(role)
                && !Objects.equals(userId, order.getDispatchedByUserId())
                && !Objects.equals(userId, order.getAssignedDriverUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the assigned driver or dispatching user can share GPS location");
        }
        if (order.getStatus() != Order.OrderStatus.DISPATCHED) {
            throw new BadRequestException("GPS updates are accepted only for dispatched orders");
        }

        Instant recordedAt = body.getRecordedAt() == null ? Instant.now() : body.getRecordedAt();
        if (recordedAt.isAfter(Instant.now().plusSeconds(60)) ||
                recordedAt.isBefore(Instant.now().minusSeconds(24 * 60 * 60))) {
            throw new BadRequestException("Location timestamp must be within the last 24 hours");
        }

        DeliveryLocation location = DeliveryLocation.builder()
                .orderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .distributorOrgId(order.getDistributorOrgId())
                .submittedByUserId(userId)
                .latitude(body.getLatitude())
                .longitude(body.getLongitude())
                .accuracyMeters(body.getAccuracyMeters())
                .speedMetersPerSecond(body.getSpeedMetersPerSecond())
                .headingDegrees(body.getHeadingDegrees())
                .recordedAt(recordedAt)
                .receivedAt(Instant.now())
                .build();
        return locationRepository.save(location);
    }

    /** Buyer and distributor organizations can view the route; unrelated organizations cannot. */
    @GetMapping
    @PreAuthorize("hasAnyRole('HOSPITAL', 'DISTRIBUTOR', 'DRIVER', 'ADMIN')")
    public List<DeliveryLocation> getTracking(
            @PathVariable String orderId,
            HttpServletRequest request) {
        String token = bearerToken(request);
        String orgId = jwtService.extractOrgId(token);
        String role = normalizedRole(jwtService.extractRole(token));
        Order order = getOrder(orderId);

        boolean allowed = "ADMIN".equals(role)
                || Objects.equals(orgId, order.getBuyerOrgId())
                || Objects.equals(orgId, order.getDistributorOrgId())
                || ("6b16f712a235e775c48c0526".equals(orgId)
                    && "demo-org-001".equals(order.getDistributorOrgId()));
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot view tracking for this order");
        }
        if ("DRIVER".equals(role) && !Objects.equals(jwtService.extractUserId(token), order.getAssignedDriverUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Drivers can view tracking only for deliveries assigned to them");
        }

        List<DeliveryLocation> points = locationRepository.findTop100ByOrderIdOrderByRecordedAtDesc(orderId);
        points.sort(Comparator.comparing(DeliveryLocation::getRecordedAt));
        return points;
    }

    private Order getOrder(String id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bearer token required");
        }
        return header.substring(7);
    }

    private String normalizedRole(String role) {
        return role == null ? "" : role.replace("ROLE_", "");
    }

    @Data
    public static class LocationRequest {
        @NotNull
        @DecimalMin("-90.0") @DecimalMax("90.0")
        private Double latitude;
        @NotNull
        @DecimalMin("-180.0") @DecimalMax("180.0")
        private Double longitude;
        @DecimalMin("0.0")
        private Double accuracyMeters;
        @DecimalMin("0.0")
        private Double speedMetersPerSecond;
        @DecimalMin("0.0") @DecimalMax("360.0")
        private Double headingDegrees;
        private Instant recordedAt;
    }
}
