package com.edublitz.productservice.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class InternalServiceTokenValidator {

    private final String configuredToken;

    public InternalServiceTokenValidator(
            @Value("${internal.service-token}") String configuredToken) {
        this.configuredToken = configuredToken;
    }

    public void validate(String providedToken) {

        if (providedToken == null || providedToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Missing internal service token"
            );
        }

        boolean valid = MessageDigest.isEqual(
                configuredToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8)
        );

        if (!valid) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid internal service token"
            );
        }
    }
}