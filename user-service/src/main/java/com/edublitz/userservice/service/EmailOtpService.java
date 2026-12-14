package com.edublitz.userservice.service;

import com.edublitz.userservice.dto.EmailOtpRequest;
import com.edublitz.userservice.dto.ResetPasswordRequest;
import com.edublitz.userservice.dto.VerifyEmailOtpRequest;
import com.edublitz.userservice.exception.BadRequestException;
import com.edublitz.userservice.model.EmailOtp;
import com.edublitz.userservice.model.User;
import com.edublitz.userservice.repository.EmailOtpRepository;
import com.edublitz.userservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class EmailOtpService {
    private static final String VERIFY_EMAIL = "VERIFY_EMAIL";
    private static final String RESET_PASSWORD = "RESET_PASSWORD";
    private static final int MAX_ATTEMPTS = 5;

    private final EmailOtpRepository otpRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.otp.expiry-minutes:10}")
    private long expiryMinutes;
    @Value("${spring.mail.username:}")
    private String fromAddress;

    public void sendVerificationOtp(EmailOtpRequest request) {
        String email = normalize(request.getEmail());
        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null || user.isEmailVerified()) return;
        issueAndSend(email, VERIFY_EMAIL, "Verify your MedFarma email",
                "Use this 6-digit code to verify your email: ");
    }

    public void verifyEmail(VerifyEmailOtpRequest request) {
        String email = normalize(request.getEmail());
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP"));
        if (user.isEmailVerified()) return;
        EmailOtp otp = validOtp(email, VERIFY_EMAIL, request.getOtp());
        otp.setConsumedAt(Instant.now());
        otpRepository.save(otp);
        user.setEmailVerified(true);
        user.setEmailVerificationPending(false);
        userRepository.save(user);
    }

    public void sendPasswordResetOtp(EmailOtpRequest request) {
        String email = normalize(request.getEmail());
        // Same outward response for known and unknown addresses.
        if (userRepository.findByEmail(email).isPresent()) {
            issueAndSend(email, RESET_PASSWORD, "MedFarma password reset",
                    "Use this 6-digit code to reset your password: ");
        }
    }

    public void resetPassword(ResetPasswordRequest request) {
        String email = normalize(request.getEmail());
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP"));
        EmailOtp otp = validOtp(email, RESET_PASSWORD, request.getOtp());
        otp.setConsumedAt(Instant.now());
        otpRepository.save(otp);
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setRefreshToken(null);
        userRepository.save(user);
    }

    private void issueAndSend(String email, String purpose, String subject, String prefix) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            throw new BadRequestException("Email service is not configured. Configure SMTP environment variables first.");
        }
        otpRepository.deleteByEmailAndPurposeAndConsumedAtIsNull(email, purpose);
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        Instant now = Instant.now();
        otpRepository.save(EmailOtp.builder()
                .email(email).purpose(purpose).codeHash(passwordEncoder.encode(code))
                .createdAt(now).expiresAt(now.plus(expiryMinutes, ChronoUnit.MINUTES))
                .attempts(0).build());

        SimpleMailMessage message = new SimpleMailMessage();
        if (fromAddress != null && !fromAddress.isBlank()) message.setFrom(fromAddress);
        message.setTo(email);
        message.setSubject(subject);
        message.setText(prefix + code + "\n\nThis code expires in " + expiryMinutes
                + " minutes. If you did not request it, ignore this email.");
        try {
            sender.send(message);
        } catch (RuntimeException ex) {
            otpRepository.deleteByEmailAndPurposeAndConsumedAtIsNull(email, purpose);
            throw new BadRequestException("Unable to send email right now. Check SMTP configuration.");
        }
    }

    private EmailOtp validOtp(String email, String purpose, String code) {
        EmailOtp otp = otpRepository
                .findFirstByEmailAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(email, purpose)
                .orElseThrow(() -> new BadRequestException("Invalid or expired OTP"));
        if (otp.getExpiresAt() == null || otp.getExpiresAt().isBefore(Instant.now())) {
            throw new BadRequestException("Invalid or expired OTP");
        }
        if (otp.getAttempts() >= MAX_ATTEMPTS) {
            throw new BadRequestException("OTP attempt limit exceeded. Request a new code.");
        }
        if (!passwordEncoder.matches(code, otp.getCodeHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            otpRepository.save(otp);
            throw new BadRequestException("Invalid or expired OTP");
        }
        return otp;
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
