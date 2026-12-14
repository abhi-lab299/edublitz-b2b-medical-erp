package com.edublitz.orderservice.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.time.Duration;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserServiceClient {
    private final WebClient.Builder webClientBuilder;

    @Value("${services.user-service.base-url}")
    private String userServiceUrl;

    public String getOrganizationContactEmail(String organizationId, String bearerToken) {
        if (organizationId == null || organizationId.isBlank()) return null;
        try {
            Map<String, Object> organization = webClientBuilder.build()
                    .get()
                    .uri(userServiceUrl.replaceAll("/+$", "") + "/organizations/" + organizationId)
                    .header("Authorization", "Bearer " + bearerToken)
                    .retrieve()
                    .onStatus(status -> status == HttpStatus.NOT_FOUND,
                            response -> Mono.error(new RuntimeException("Organization not found")))
                    .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                    .block(Duration.ofSeconds(3));
            Object email = organization == null ? null : organization.get("contactEmail");
            return email == null ? null : email.toString();
        } catch (Exception ex) {
            log.warn("Could not resolve distributor contact email for organization {}: {}",
                    organizationId, ex.getMessage());
            return null;
        }
    }
}
