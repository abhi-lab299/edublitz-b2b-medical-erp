package com.edublitz.userservice.config;

import com.edublitz.userservice.model.Organization;
import com.edublitz.userservice.model.User;
import com.edublitz.userservice.repository.OrganizationRepository;
import com.edublitz.userservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "bootstrap.admin.enabled",
        havingValue = "true"
)
public class AdminBootstrap implements ApplicationRunner {

    private static final String ALLOWED_DATABASE = "users_db_test";

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${spring.data.mongodb.database:}")
    private String databaseName;

    @Value("${bootstrap.admin.email:}")
    private String adminEmail;

    @Value("${bootstrap.admin.password:}")
    private String adminPassword;

    @Value("${bootstrap.admin.first-name:}")
    private String firstName;

    @Value("${bootstrap.admin.last-name:}")
    private String lastName;

    @Value("${bootstrap.organization.name:}")
    private String organizationName;

    @Value("${bootstrap.organization.registration-number:}")
    private String registrationNumber;

    @Value("${bootstrap.organization.contact-phone:}")
    private String contactPhone;

    @Override
    public void run(ApplicationArguments args) {

        // SAFETY CHECK: Must run before any database operation.
        if (!ALLOWED_DATABASE.equals(databaseName)) {
            throw new IllegalStateException(
                    "Admin bootstrap blocked. Expected database: "
                            + ALLOWED_DATABASE
                            + ", configured database: "
                            + databaseName
            );
        }

        log.info("Admin bootstrap database guard passed.");

        if (userRepository.existsByEmail(normalizeEmail(adminEmail))
                && userRepository.findByEmail(normalizeEmail(adminEmail))
                .map(user -> user.getRole() == User.Role.ADMIN)
                .orElse(false)) {
            log.info("Bootstrap Admin already exists. Skipping bootstrap.");
            return;
        }

        if (!userRepository.findByRole(User.Role.ADMIN).isEmpty()) {
            log.info("An Admin already exists. Bootstrap skipped.");
            return;
        }

        validateConfiguration();

        String normalizedEmail = normalizeEmail(adminEmail);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalStateException(
                    "Bootstrap email already belongs to a non-admin user."
            );
        }

        Organization organization = organizationRepository
                .findByRegistrationNumber(registrationNumber)
                .orElse(null);

        if (organization == null) {
            organization = Organization.builder()
                    .name(organizationName)
                    .registrationNumber(registrationNumber)
                    .type(Organization.OrganizationType.DISTRIBUTOR)
                    .contactEmail(normalizedEmail)
                    .contactPhone(contactPhone)
                    .active(true)
                    .build();

            organization = organizationRepository.save(organization);

            log.info("Initial distributor organization created.");
        } else {
            if (organization.getType()
                    != Organization.OrganizationType.DISTRIBUTOR
                    || !organization.isActive()) {
                throw new IllegalStateException(
                        "Existing bootstrap organization must be an active DISTRIBUTOR."
                );
            }
        }

        User admin = User.builder()
                .email(normalizedEmail)
                .password(passwordEncoder.encode(adminPassword))
                .firstName(firstName.trim())
                .lastName(lastName.trim())
                .role(User.Role.ADMIN)
                .organizationId(organization.getId())
                .active(true)
                .build();

        userRepository.save(admin);

        log.info("Initial Admin account created successfully.");
        log.warn("IMPORTANT: Disable BOOTSTRAP_ADMIN_ENABLED immediately.");
    }

    private void validateConfiguration() {

        requireValue(adminEmail, "BOOTSTRAP_ADMIN_EMAIL");
        requireValue(adminPassword, "BOOTSTRAP_ADMIN_PASSWORD");
        requireValue(firstName, "BOOTSTRAP_ADMIN_FIRST_NAME");
        requireValue(lastName, "BOOTSTRAP_ADMIN_LAST_NAME");
        requireValue(organizationName, "BOOTSTRAP_ORGANIZATION_NAME");
        requireValue(
                registrationNumber,
                "BOOTSTRAP_ORGANIZATION_REGISTRATION_NUMBER"
        );

        if (adminPassword.length() < 12) {
            throw new IllegalStateException(
                    "Bootstrap Admin password must contain at least 12 characters."
            );
        }
    }

    private void requireValue(String value, String variableName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Missing required bootstrap configuration: " + variableName
            );
        }
    }

    private String normalizeEmail(String email) {
        return email == null
                ? ""
                : email.trim().toLowerCase(Locale.ROOT);
    }
}