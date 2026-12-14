package com.edublitz.userservice.controller;

import com.edublitz.userservice.dto.ChangePasswordRequest;
import com.edublitz.userservice.exception.BadRequestException;
import com.edublitz.userservice.exception.ResourceNotFoundException;
import com.edublitz.userservice.model.User;
import com.edublitz.userservice.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users/me/password")
@RequiredArgsConstructor
public class PasswordController {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @PatchMapping
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal UserDetails principal) {
        User user = userRepository.findByEmail(principal.getUsername())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.getNewPassword(), user.getPassword())) {
            throw new BadRequestException("New password must be different from current password");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setMustChangePassword(false);
        // Revoke refresh token so old sessions cannot silently refresh.
        user.setRefreshToken(null);
        userRepository.save(user);
        return ResponseEntity.noContent().build();
    }
}
