package com.edublitz.productservice.controller;

import com.edublitz.productservice.dto.ProductRequest;
import com.edublitz.productservice.dto.StockAllocation;
import com.edublitz.productservice.dto.StockUpdateRequest;
import com.edublitz.productservice.dto.MedicineReturnRequest;
import com.edublitz.productservice.model.MedicineReturn;
import com.edublitz.productservice.model.InventoryAuditLog;
import com.edublitz.productservice.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import com.edublitz.productservice.model.InventoryItem;
import com.edublitz.productservice.model.Product;
import com.edublitz.productservice.security.InternalServiceTokenValidator;
import com.edublitz.productservice.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/products")
@RequiredArgsConstructor
@Tag(name = "Products", description = "Product catalog management")
@SecurityRequirement(name = "bearerAuth")
public class ProductController {

    private final ProductService productService;
    private final InternalServiceTokenValidator internalServiceTokenValidator;
    private final JwtService jwtService;

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    @Operation(summary = "Create a new product")
    public ResponseEntity<Product> create(
            @Valid @RequestBody ProductRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.createProduct(request));
    }

    @GetMapping
    @Operation(summary = "List products")
    public ResponseEntity<Page<Product>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String distributorId,
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(
                productService.listProducts(category, distributorId, pageable)
        );
    }

    @GetMapping("/search")
    @Operation(summary = "Search products by name")
    public ResponseEntity<Page<Product>> search(
            @RequestParam String q,
            @PageableDefault(size = 20) Pageable pageable) {

        return ResponseEntity.ok(
                productService.searchProducts(q, pageable)
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get product by ID")
    public ResponseEntity<Product> getById(
            @PathVariable String id) {

        return ResponseEntity.ok(productService.getProductById(id));
    }

    @GetMapping("/sku/{sku}")
    @Operation(summary = "Get product by SKU")
    public ResponseEntity<Product> getBySku(
            @PathVariable String sku) {

        return ResponseEntity.ok(productService.getProductBySku(sku));
    }

    @PostMapping("/inventory")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    @Operation(summary = "Add or update stock")
    public ResponseEntity<InventoryItem> addStock(
            @Valid @RequestBody StockUpdateRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.addStock(request));
    }

    @GetMapping("/{id}/inventory")
    @Operation(summary = "Get product inventory")
    public ResponseEntity<List<InventoryItem>> getInventory(
            @PathVariable String id) {

        return ResponseEntity.ok(
                productService.getInventoryForProduct(id)
        );
    }

    @GetMapping("/inventory/low-stock")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    @Operation(summary = "Get low-stock items")
    public ResponseEntity<List<InventoryItem>> getLowStock() {

        return ResponseEntity.ok(productService.getLowStockItems());
    }

    @GetMapping("/inventory/expiring")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    @Operation(summary = "Get items expiring within N days")
    public ResponseEntity<List<InventoryItem>> getExpiring(
            @RequestParam(defaultValue = "30") int days) {

        return ResponseEntity.ok(productService.getExpiringItems(days));
    }


    @PostMapping("/inventory/returns")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    @Operation(summary = "Receive medicine return and record inventory audit")
    public ResponseEntity<MedicineReturn> receiveReturn(
            @Valid @RequestBody MedicineReturnRequest request,
            HttpServletRequest httpRequest) {
        String token = bearerToken(httpRequest);
        String orgId = jwtService.extractOrgId(token);
        String user = jwtService.extractUsername(token);
        String role = jwtService.extractRole(token);
        InventoryItem batch = productService.getInventoryBatch(request.getInventoryItemId());
        if (!"ADMIN".equals(role) && (orgId == null || !orgId.equals(batch.getDistributorId()))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(productService.receiveMedicineReturn(request, batch.getDistributorId(), user));
    }

    @GetMapping("/inventory/returns")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    public ResponseEntity<List<MedicineReturn>> getReturns(HttpServletRequest httpRequest) {
        String token = bearerToken(httpRequest);
        String role = jwtService.extractRole(token);
        String orgId = jwtService.extractOrgId(token);
        return ResponseEntity.ok(productService.getReturns(orgId, "ADMIN".equals(role)));
    }

    @GetMapping("/inventory/audit")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISTRIBUTOR')")
    public ResponseEntity<List<InventoryAuditLog>> getInventoryAudit(HttpServletRequest httpRequest) {
        String token = bearerToken(httpRequest);
        String role = jwtService.extractRole(token);
        String orgId = jwtService.extractOrgId(token);
        return ResponseEntity.ok(productService.getInventoryAudit(orgId, "ADMIN".equals(role)));
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        return header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
    }

    /**
     * Internal API:
     * Reserve stock using a stable reservation ID.
     */
    @PostMapping("/inventory/reserve")
    @Operation(summary = "[Internal] Reserve stock with reservation ID")
    public ResponseEntity<List<StockAllocation>> reserveStock(
            @RequestHeader("X-Internal-Service-Token") String internalToken,
            @RequestParam String reservationId,
            @RequestParam String productId,
            @RequestParam(required = false) String warehouseId,
            @RequestParam int quantity) {

        internalServiceTokenValidator.validate(internalToken);

        List<StockAllocation> allocations =
                productService.reserveStockWithAllocations(
                        reservationId,
                        productId,
                        warehouseId,
                        quantity
                );

        return ResponseEntity.ok(allocations);
    }

    /**
     * Internal API:
     * Release a reservation by its stable ID.
     */
    @PostMapping("/inventory/release")
    @Operation(summary = "[Internal] Release stock by reservation ID")
    public ResponseEntity<Void> releaseReservation(
            @RequestHeader("X-Internal-Service-Token") String internalToken,
            @RequestParam String reservationId) {

        internalServiceTokenValidator.validate(internalToken);

        productService.releaseReservation(reservationId);

        return ResponseEntity.noContent().build();
    }
}