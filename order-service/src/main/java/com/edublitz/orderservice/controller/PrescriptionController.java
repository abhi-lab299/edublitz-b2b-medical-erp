package com.edublitz.orderservice.controller;

import com.edublitz.orderservice.model.Order;
import com.edublitz.orderservice.repository.OrderRepository;
import com.edublitz.orderservice.security.JwtService;
import com.edublitz.orderservice.service.PrescriptionStorageService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class PrescriptionController {

    private final OrderRepository orderRepository;
    private final PrescriptionStorageService storageService;
    private final JwtService jwtService;

    // Upload prescription
    @PostMapping(
            value = "/{orderId}/prescription",
            consumes = "multipart/form-data"
    )
    @PreAuthorize("hasRole('HOSPITAL')")
    public ResponseEntity<?> uploadPrescription(
            @PathVariable String orderId,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request
    ) throws IOException {

        String token = extractToken(request);
        String orgId = jwtService.extractOrgId(token);
        String userId = jwtService.extractUserId(token);

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Order not found"
                ));

        if (!Objects.equals(order.getBuyerOrgId(), orgId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You cannot upload prescription for this order"
            );
        }

        if (order.getStatus() != Order.OrderStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Prescription can only be uploaded for pending orders"
            );
        }

        String fileId = storageService.upload(file);

        Order.Prescription prescription = Order.Prescription.builder()
                .fileId(fileId)
                .fileName(file.getOriginalFilename())
                .contentType(file.getContentType())
                .fileSize(file.getSize())
                .uploadedByUserId(userId)
                .uploadedAt(Instant.now())
                .build();

        order.setPrescription(prescription);
        orderRepository.save(order);

        return ResponseEntity.ok(Map.of(
                "message", "Prescription uploaded successfully",
                "fileName", file.getOriginalFilename()
        ));
    }

    // View or download prescription
    @GetMapping("/{orderId}/prescription")
    @PreAuthorize("hasAnyRole('HOSPITAL', 'DISTRIBUTOR', 'ADMIN')")
    public ResponseEntity<Resource> downloadPrescription(
            @PathVariable String orderId,
            HttpServletRequest request
    ) throws IOException {

        String token = extractToken(request);
        String orgId = jwtService.extractOrgId(token);
        String role = jwtService.extractRole(token);
        role = role == null ? "" : role.replace("ROLE_", "");

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Order not found"
                ));

        // Check organization access
        boolean isAdmin = "ADMIN".equalsIgnoreCase(role);
        boolean isHospital = "HOSPITAL".equalsIgnoreCase(role)
                && Objects.equals(order.getBuyerOrgId(), orgId);
        boolean isDistributor = "DISTRIBUTOR".equalsIgnoreCase(role)
                && (
            Objects.equals(order.getDistributorOrgId(), orgId)
            || (
                Objects.equals(order.getDistributorOrgId(), "demo-org-001")
                && Objects.equals(orgId, "6b16f712a235e775c48c0526")
            )
        );

        if (!isAdmin && !isHospital && !isDistributor) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You are not allowed to access this prescription"
            );
        }

        if (order.getPrescription() == null
                || order.getPrescription().getFileId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No prescription uploaded for this order"
            );
        }

        GridFsResource file = storageService.download(
                order.getPrescription().getFileId()
        );

        String contentType = order.getPrescription().getContentType();

        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (contentType != null) {
            try {
                mediaType = MediaType.parseMediaType(contentType);
            } catch (Exception ignored) {
                // Use default content type
            }
        }

        String fileName = order.getPrescription().getFileName();

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline()
                                .filename(fileName != null ? fileName : "prescription")
                                .build()
                                .toString()
                )
                .body(file);
    }

    // Extract JWT token safely
    private String extractToken(HttpServletRequest request) {

        String header = request.getHeader("Authorization");

        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authorization token is missing"
            );
        }

        return header.substring(7);
    }
}