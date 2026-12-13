package com.edublitz.userservice.model;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "email_otps")
public class EmailOtp {
    @Id
    private String id;
    @Indexed
    private String email;
    private String purpose;
    private String codeHash;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant consumedAt;
    @Builder.Default
    private int attempts = 0;
}
