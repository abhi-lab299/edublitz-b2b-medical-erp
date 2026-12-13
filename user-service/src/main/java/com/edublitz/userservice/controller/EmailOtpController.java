package com.edublitz.userservice.controller;

import com.edublitz.userservice.dto.EmailOtpRequest;
import com.edublitz.userservice.dto.ResetPasswordRequest;
import com.edublitz.userservice.dto.VerifyEmailOtpRequest;
import com.edublitz.userservice.service.EmailOtpService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class EmailOtpController {
    private final EmailOtpService emailOtpService;

    @PostMapping("/email/verification-otp")
    public ResponseEntity<MessageResponse> sendVerificationOtp(@Valid @RequestBody EmailOtpRequest request) {
        emailOtpService.sendVerificationOtp(request);
        return ResponseEntity.ok(new MessageResponse("If the account needs verification, an OTP has been sent."));
    }

    @PostMapping("/email/verify")
    public ResponseEntity<MessageResponse> verifyEmail(@Valid @RequestBody VerifyEmailOtpRequest request) {
        emailOtpService.verifyEmail(request);
        return ResponseEntity.ok(new MessageResponse("Email verified successfully."));
    }

    @PostMapping("/password/forgot")
    public ResponseEntity<MessageResponse> forgotPassword(@Valid @RequestBody EmailOtpRequest request) {
        emailOtpService.sendPasswordResetOtp(request);
        return ResponseEntity.ok(new MessageResponse("If the account exists, a password reset OTP has been sent."));
    }

    @PostMapping("/password/reset")
    public ResponseEntity<MessageResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        emailOtpService.resetPassword(request);
        return ResponseEntity.ok(new MessageResponse("Password reset successfully. Please log in again."));
    }

    public record MessageResponse(String message) {}
}
