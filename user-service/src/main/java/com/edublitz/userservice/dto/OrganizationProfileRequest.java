package com.edublitz.userservice.dto;

import com.edublitz.userservice.model.Organization;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class OrganizationProfileRequest {
    @NotBlank
    @Size(max = 150)
    private String name;

    @Valid
    private Organization.Address address;

    @Email
    private String contactEmail;

    @Size(max = 30)
    private String contactPhone;

    @Size(max = 100)
    private String licenseNumber;
}
