package com.edublitz.userservice.controller;

import com.edublitz.userservice.dto.UserResponse;
import com.edublitz.userservice.exception.BadRequestException;
import com.edublitz.userservice.exception.ResourceNotFoundException;
import com.edublitz.userservice.model.Organization;
import com.edublitz.userservice.model.User;
import com.edublitz.userservice.repository.OrganizationRepository;
import com.edublitz.userservice.repository.UserRepository;
import com.edublitz.userservice.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/drivers")
@RequiredArgsConstructor
public class DriverManagementController {
    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createDriver(@Valid @RequestBody CreateDriverRequest body,
                                     HttpServletRequest request) {
        String token = bearerToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        String callerOrgId = jwtService.extractOrgId(token);
        String targetOrgId = "ADMIN".equals(role) ? body.getOrganizationId() : callerOrgId;

        if (targetOrgId == null || targetOrgId.isBlank()) {
            throw new BadRequestException("Distributor organization is required");
        }
        Organization organization = organizationRepository.findById(targetOrgId)
                .orElseThrow(() -> new ResourceNotFoundException("Distributor organization not found"));
        if (!organization.isActive() || organization.getType() != Organization.OrganizationType.DISTRIBUTOR) {
            throw new BadRequestException("Drivers must belong to an active distributor organization");
        }

        String email = body.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(email)) {
            throw new BadRequestException("Email is already registered");
        }

        User driver = User.builder()
                .email(email)
                .password(passwordEncoder.encode(body.getPassword()))
                .firstName(body.getFirstName().trim())
                .lastName(body.getLastName().trim())
                .phone(body.getPhone())
                .role(User.Role.DRIVER)
                .organizationId(targetOrgId)
                .active(true)
                .emailVerified(true)
                .emailVerificationPending(false)
                .mustChangePassword(true)
                .build();
        return toResponse(userRepository.save(driver));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    public List<UserResponse> listDrivers(@RequestParam(required = false) String organizationId,
                                          HttpServletRequest request) {
        String token = bearerToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        String orgId = "ADMIN".equals(role) ? organizationId : jwtService.extractOrgId(token);
        if (orgId == null || orgId.isBlank()) {
            throw new BadRequestException("organizationId is required for admin requests");
        }
        return userRepository.findByOrganizationId(orgId).stream()
                .filter(user -> user.getRole() == User.Role.DRIVER)
                .map(this::toResponse)
                .toList();
    }

    @PatchMapping("/{driverId}/active")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    public UserResponse setDriverActive(@PathVariable String driverId,
                                        @RequestParam boolean active,
                                        HttpServletRequest request) {
        String token = bearerToken(request);
        String role = normalizedRole(jwtService.extractRole(token));
        String callerOrgId = jwtService.extractOrgId(token);
        User driver = userRepository.findById(driverId)
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found"));
        if (driver.getRole() != User.Role.DRIVER) {
            throw new BadRequestException("Target user is not a driver");
        }
        if (!"ADMIN".equals(role) && !driver.getOrganizationId().equals(callerOrgId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Driver belongs to another organization");
        }
        driver.setActive(active);
        // Revoke the stored refresh token when access is disabled so the
        // driver cannot silently obtain a fresh access token after deactivation.
        if (!active) {
            driver.setRefreshToken(null);
        }
        return toResponse(userRepository.save(driver));
    }

    private UserResponse toResponse(User user) {
        return UserResponse.builder().id(user.getId()).email(user.getEmail())
                .firstName(user.getFirstName()).lastName(user.getLastName()).phone(user.getPhone())
                .role(user.getRole()).organizationId(user.getOrganizationId())
                .active(user.isActive()).mustChangePassword(user.isMustChangePassword())
                .createdAt(user.getCreatedAt())
                .lastLoginAt(user.getLastLoginAt()).build();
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
    public static class CreateDriverRequest {
        @NotBlank @Size(max = 80) private String firstName;
        @NotBlank @Size(max = 80) private String lastName;
        @NotBlank @Email private String email;
        @NotBlank @Size(min = 8, max = 100) private String password;
        @Size(max = 30) private String phone;
        private String organizationId;
    }
}
