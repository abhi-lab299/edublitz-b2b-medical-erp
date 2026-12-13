package com.edublitz.userservice.controller;

import com.edublitz.userservice.dto.OrganizationProfileRequest;
import com.edublitz.userservice.exception.ResourceNotFoundException;
import com.edublitz.userservice.model.Organization;
import com.edublitz.userservice.model.User;
import com.edublitz.userservice.repository.OrganizationRepository;
import com.edublitz.userservice.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/organizations/me")
@RequiredArgsConstructor
public class OrganizationProfileController {
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;

    @GetMapping
    public ResponseEntity<Organization> getMyOrganization(
            @AuthenticationPrincipal UserDetails principal) {
        User user = currentUser(principal);
        Organization organization = organizationRepository.findById(user.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        return ResponseEntity.ok(organization);
    }

    @PutMapping
    public ResponseEntity<Organization> updateMyOrganization(
            @Valid @RequestBody OrganizationProfileRequest request,
            @AuthenticationPrincipal UserDetails principal) {
        User user = currentUser(principal);
        Organization organization = organizationRepository.findById(user.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        organization.setName(request.getName().trim());
        organization.setAddress(request.getAddress());
        organization.setContactEmail(request.getContactEmail());
        organization.setContactPhone(request.getContactPhone());
        organization.setLicenseNumber(request.getLicenseNumber());
        // Registration number, organization type, active status, and license expiry
        // remain protected and can only be changed by an administrator.
        return ResponseEntity.ok(organizationRepository.save(organization));
    }

    private User currentUser(UserDetails principal) {
        return userRepository.findByEmail(principal.getUsername())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
