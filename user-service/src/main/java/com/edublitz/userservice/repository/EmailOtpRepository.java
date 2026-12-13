package com.edublitz.userservice.repository;

import com.edublitz.userservice.model.EmailOtp;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.Optional;

public interface EmailOtpRepository extends MongoRepository<EmailOtp, String> {
    Optional<EmailOtp> findFirstByEmailAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(String email, String purpose);
    void deleteByEmailAndPurposeAndConsumedAtIsNull(String email, String purpose);
}
