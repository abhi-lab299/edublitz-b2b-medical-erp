package com.edublitz.orderservice.client;

import com.edublitz.orderservice.model.Order;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProductServiceClient {

    private final WebClient.Builder webClientBuilder;

    @Value("${services.product-service.base-url}")
    private String productServiceUrl;

    @Value("${internal.service-token}")
    private String internalServiceToken;

    private String baseUrl() {
        return productServiceUrl.replaceAll("/+$", "");
    }

    /**
     * Fetch product details using the user's JWT token.
     */
    public Map<String, Object> getProduct(
            String productId,
            String bearerToken) {

        return webClientBuilder.build()
                .get()
                .uri(baseUrl() + "/products/" + productId)
                .header("Authorization", "Bearer " + bearerToken)
                .retrieve()
                .onStatus(
                        status -> status == HttpStatus.NOT_FOUND,
                        response -> Mono.error(
                                new RuntimeException(
                                        "Product not found: " + productId
                                )
                        )
                )
                .bodyToMono(
                        new ParameterizedTypeReference<Map<String, Object>>() {}
                )
                .block();
    }

    /**
     * Reserve stock using a stable reservation ID.
     */
    public List<Order.StockAllocation> reserveStockWithAllocations(
            String reservationId,
            String productId,
            int quantity) {

        if (reservationId == null || reservationId.isBlank()) {
            throw new IllegalArgumentException(
                    "Reservation ID is required"
            );
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException(
                    "Reservation quantity must be greater than zero"
            );
        }

        try {

            List<Order.StockAllocation> allocations =
                    webClientBuilder.build()
                            .post()
                            .uri(
                                    baseUrl()
                                            + "/products/inventory/reserve"
                                            + "?reservationId={reservationId}"
                                            + "&productId={productId}"
                                            + "&quantity={quantity}",
                                    reservationId,
                                    productId,
                                    quantity
                            )
                            .header(
                                    "X-Internal-Service-Token",
                                    internalServiceToken
                            )
                            .retrieve()
                            .bodyToMono(
                                    new ParameterizedTypeReference<
                                            List<Order.StockAllocation>>() {}
                            )
                            .block();

            if (allocations == null || allocations.isEmpty()) {
                throw new RuntimeException(
                        "No stock allocations returned for product: "
                                + productId
                );
            }

            log.info(
                    "Stock reserved. Reservation ID: {}, Product: {}, Allocations: {}",
                    reservationId,
                    productId,
                    allocations.size()
            );

            return allocations;

        } catch (Exception e) {

            log.error(
                    "Stock reservation failed. Reservation ID: {}, Product: {}",
                    reservationId,
                    productId,
                    e
            );

            throw new RuntimeException(
                    "Unable to reserve stock for product: " + productId,
                    e
            );
        }
    }

    /**
     * Release stock using its reservation ID.
     */
    public void releaseStock(String reservationId) {

        if (reservationId == null || reservationId.isBlank()) {
            throw new IllegalArgumentException(
                    "Reservation ID is required for release"
            );
        }

        try {

            webClientBuilder.build()
                    .post()
                    .uri(
                            baseUrl()
                                    + "/products/inventory/release"
                                    + "?reservationId={reservationId}",
                            reservationId
                    )
                    .header(
                            "X-Internal-Service-Token",
                            internalServiceToken
                    )
                    .retrieve()
                    .bodyToMono(Void.class)
                    .block();

            log.info(
                    "Stock release requested for reservation: {}",
                    reservationId
            );

        } catch (Exception e) {

            log.error(
                    "Stock release failed for reservation: {}",
                    reservationId,
                    e
            );

            throw new RuntimeException(
                    "Unable to release reservation: " + reservationId,
                    e
            );
        }
    }

    public BigDecimal getWholesalePrice(
            Map<String, Object> product) {

        Object price = product.get("wholesalePrice");

        if (price instanceof Number) {
            return new BigDecimal(price.toString());
        }

        return BigDecimal.ZERO;
    }

    public Double getGstRate(
            Map<String, Object> product) {

        Object rate = product.get("gstRate");

        if (rate instanceof Number) {
            return ((Number) rate).doubleValue();
        }

        return 18.0;
    }
}