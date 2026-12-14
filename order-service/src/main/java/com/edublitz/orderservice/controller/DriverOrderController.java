package com.edublitz.orderservice.controller;

import com.edublitz.orderservice.model.Order;
import com.edublitz.orderservice.repository.OrderRepository;
import com.edublitz.orderservice.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/driver")
@RequiredArgsConstructor
public class DriverOrderController {
    @Value("${legacy.distributor-org-id:}")
    private String legacyDistributorOrgId;

    @Value("${legacy.distributor-id:}")
    private String legacyDistributorId;

    private final OrderRepository orderRepository;
    private final JwtService jwtService;

    @GetMapping("/available")
    @PreAuthorize("hasRole('DRIVER')")
    public Page<Order> availableOrders(HttpServletRequest request,
                                       @PageableDefault(size = 20) Pageable pageable) {
        String orgId = jwtService.extractOrgId(token(request));
        String distributorId = legacyMappingEnabled() && legacyDistributorOrgId.equals(orgId)
                ? legacyDistributorId : orgId;
        return orderRepository.findByDistributorOrgIdAndStatusAndAssignedDriverUserIdIsNull(
                distributorId, Order.OrderStatus.APPROVED, pageable);
    }

    @GetMapping("/orders")
    @PreAuthorize("hasRole('DRIVER')")
    public Page<Order> myAssignedOrders(HttpServletRequest request,
                                        @PageableDefault(size = 20) Pageable pageable) {
        String userId = jwtService.extractUserId(token(request));
        return orderRepository.findByAssignedDriverUserId(userId, pageable);
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("hasRole('DRIVER')")
    public Order getAssignedOrder(@PathVariable String orderId, HttpServletRequest request) {
        String userId = jwtService.extractUserId(token(request));
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!userId.equals(order.getAssignedDriverUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This order is not assigned to you");
        }
        return order;
    }

    private boolean legacyMappingEnabled() {
        return legacyDistributorOrgId != null && !legacyDistributorOrgId.isBlank()
                && legacyDistributorId != null && !legacyDistributorId.isBlank();
    }

    private String token(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bearer token required");
        }
        return header.substring(7);
    }
}
