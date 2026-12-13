package com.edublitz.userservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResetPasswordRequest {
    @NotBlank @Email
    private String email;
    @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "OTP must contain 6 digits")
    private String otp;
    @NotBlank @Size(min = 8, max = 72)
    private String newPassword;
}
