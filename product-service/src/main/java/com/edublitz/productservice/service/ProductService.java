package com.edublitz.productservice.service;

import com.edublitz.productservice.dto.ProductRequest;
import com.edublitz.productservice.dto.StockAllocation;
import com.edublitz.productservice.dto.StockUpdateRequest;
import com.edublitz.productservice.exception.BadRequestException;
import com.edublitz.productservice.exception.ResourceNotFoundException;
import com.edublitz.productservice.model.InventoryItem;
import com.edublitz.productservice.model.MedicineReturn;
import com.edublitz.productservice.model.InventoryAuditLog;
import com.edublitz.productservice.dto.MedicineReturnRequest;
import com.edublitz.productservice.repository.MedicineReturnRepository;
import com.edublitz.productservice.repository.InventoryAuditLogRepository;
import com.edublitz.productservice.model.Product;
import com.edublitz.productservice.model.StockReservation;
import com.edublitz.productservice.repository.InventoryRepository;
import com.edublitz.productservice.repository.ProductRepository;
import com.edublitz.productservice.repository.StockReservationRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.BasicQuery;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final StockReservationRepository stockReservationRepository;
    private final MongoTemplate mongoTemplate;
    private final MedicineReturnRepository medicineReturnRepository;
    private final InventoryAuditLogRepository inventoryAuditLogRepository;

    @Value("${stock.low-threshold:10}")
    private int lowStockThreshold;

    // --------------------------------------------------
    // PRODUCT MANAGEMENT
    // --------------------------------------------------

    public Product createProduct(ProductRequest request) {

        if (productRepository.existsBySku(request.getSku())) {
            throw new BadRequestException(
                    "SKU already exists: " + request.getSku()
            );
        }

        Product product = Product.builder()
                .sku(request.getSku())
                .name(request.getName())
                .genericName(request.getGenericName())
                .description(request.getDescription())
                .manufacturer(request.getManufacturer())
                .category(request.getCategory())
                .type(request.getType())
                .dosageForm(request.getDosageForm())
                .strength(request.getStrength())
                .unit(request.getUnit())
                .mrp(request.getMrp())
                .wholesalePrice(request.getWholesalePrice())
                .prescriptionRequired(request.isPrescriptionRequired())
                .controlledSubstance(request.isControlledSubstance())
                .hsnCode(request.getHsnCode())
                .gstRate(request.getGstRate())
                .drugLicenseNumber(request.getDrugLicenseNumber())
                .distributorId(request.getDistributorId())
                .active(true)
                .build();

        return productRepository.save(product);
    }

    public Page<Product> listProducts(
            String category,
            String distributorId,
            Pageable pageable
    ) {

        if (category != null && distributorId != null) {
            Product.ProductCategory cat =
                    Product.ProductCategory.valueOf(category.toUpperCase());

            return productRepository
                    .findByCategoryAndDistributorIdAndActiveTrue(
                            cat, distributorId, pageable
                    );
        }

        if (category != null) {
            Product.ProductCategory cat =
                    Product.ProductCategory.valueOf(category.toUpperCase());

            return productRepository.findByCategoryAndActiveTrue(
                    cat, pageable
            );
        }

        if (distributorId != null) {
            return productRepository.findByDistributorIdAndActiveTrue(
                    distributorId, pageable
            );
        }

        return productRepository.findByActiveTrue(pageable);
    }

    public Product getProductById(String id) {

        return productRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Product not found: " + id
                        )
                );
    }

    public Product getProductBySku(String sku) {

        return productRepository.findBySku(sku)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Product not found with SKU: " + sku
                        )
                );
    }

    public Page<Product> searchProducts(
            String query,
            Pageable pageable
    ) {
        return productRepository.searchByName(query, pageable);
    }

    // --------------------------------------------------
    // INVENTORY MANAGEMENT
    // --------------------------------------------------

    public InventoryItem addStock(StockUpdateRequest request, String performedBy) {

        Product product = getProductById(request.getProductId());
        if (request.getQuantity() <= 0) {
            throw new BadRequestException("Stock quantity must be greater than zero");
        }
        if (request.getBatchNumber() == null || request.getBatchNumber().isBlank()) {
            throw new BadRequestException("Batch number is required");
        }
        if (request.getWarehouseId() == null || request.getWarehouseId().isBlank()) {
            throw new BadRequestException("Warehouse ID is required");
        }
        if (request.getExpiryDate() != null
                && request.getExpiryDate().isBefore(LocalDate.now())) {
            throw new BadRequestException("Cannot add an already expired batch");
        }

        InventoryItem saved = inventoryRepository
                .findByProductIdAndWarehouseIdAndBatchNumber(
                        request.getProductId(), request.getWarehouseId(), request.getBatchNumber())
                .map(existing -> {
                    if (!java.util.Objects.equals(existing.getDistributorId(), request.getDistributorId())) {
                        throw new BadRequestException("Batch belongs to a different distributor");
                    }
                    if (existing.getStatus() == InventoryItem.StockStatus.QUARANTINED
                            || existing.getStatus() == InventoryItem.StockStatus.EXPIRED) {
                        throw new BadRequestException("Cannot add stock to a quarantined or expired batch");
                    }
                    if (existing.getExpiryDate() != null && request.getExpiryDate() != null
                            && !existing.getExpiryDate().equals(request.getExpiryDate())) {
                        throw new BadRequestException("Expiry date does not match the existing batch");
                    }
                    int before = existing.getQuantityAvailable();
                    existing.setQuantityAvailable(before + request.getQuantity());
                    existing.setStatus(computeStatus(existing));
                    InventoryItem updated = inventoryRepository.save(existing);
                    writeInventoryAudit(updated, "STOCK_ADDED", request.getQuantity(),
                            before, updated.getQuantityAvailable(), "Stock replenishment", null, performedBy);
                    return updated;
                })
                .orElseGet(() -> {
                    InventoryItem item = InventoryItem.builder()
                            .productId(request.getProductId())
                            .productSku(product.getSku())
                            .productName(product.getName())
                            .warehouseId(request.getWarehouseId())
                            .warehouseLocation(request.getWarehouseLocation())
                            .batchNumber(request.getBatchNumber())
                            .manufacturingDate(request.getManufacturingDate())
                            .expiryDate(request.getExpiryDate())
                            .quantityAvailable(request.getQuantity())
                            .quantityReserved(0)
                            .reorderLevel(request.getReorderLevel())
                            .distributorId(request.getDistributorId())
                            .status(computeStatus(InventoryItem.builder()
                                    .quantityAvailable(request.getQuantity())
                                    .quantityReserved(0)
                                    .expiryDate(request.getExpiryDate())
                                    .build()))
                            .build();
                    InventoryItem created = inventoryRepository.save(item);
                    writeInventoryAudit(created, "STOCK_CREATED", request.getQuantity(),
                            0, created.getQuantityAvailable(), "Initial stock entry", null, performedBy);
                    return created;
                });
        return saved;
    }

    private void writeReservationAudit(InventoryItem item, String action, int change,
                                       int reservedBefore, int reservedAfter,
                                       String reason, String referenceId) {
        inventoryAuditLogRepository.save(InventoryAuditLog.builder()
                .inventoryItemId(item.getId())
                .distributorId(item.getDistributorId())
                .productId(item.getProductId())
                .batchNumber(item.getBatchNumber())
                .action(action)
                .quantityChange(change)
                .quantityBefore(item.getQuantityAvailable())
                .quantityAfter(item.getQuantityAvailable())
                .quantityReservedBefore(reservedBefore)
                .quantityReservedAfter(reservedAfter)
                .reason(reason)
                .referenceId(referenceId)
                .performedBy("SYSTEM")
                .createdAt(Instant.now())
                .build());
    }

    private void writeInventoryAudit(InventoryItem item, String action, int change,
                                     int before, int after, String reason,
                                     String referenceId, String performedBy) {
        inventoryAuditLogRepository.save(InventoryAuditLog.builder()
                .inventoryItemId(item.getId())
                .distributorId(item.getDistributorId())
                .productId(item.getProductId())
                .batchNumber(item.getBatchNumber())
                .action(action)
                .quantityChange(change)
                .quantityBefore(before)
                .quantityAfter(after)
                .reason(reason)
                .referenceId(referenceId)
                .performedBy(performedBy)
                .createdAt(Instant.now())
                .build());
    }

    public InventoryItem getInventoryBatch(String id) {
        return inventoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory batch not found: " + id));
    }

    @Transactional
    public MedicineReturn receiveMedicineReturn(MedicineReturnRequest request, String distributorId, String performedBy) {
        InventoryItem item = getInventoryBatch(request.getInventoryItemId());
        if (distributorId == null || !distributorId.equals(item.getDistributorId())) {
            throw new BadRequestException("Inventory batch does not belong to your distributor organization");
        }
        if (request.getQuantity() <= 0) throw new BadRequestException("Return quantity must be greater than zero");
        if (request.getCondition() == MedicineReturn.ReturnCondition.RESTOCKABLE
                && item.getExpiryDate() != null && item.getExpiryDate().isBefore(LocalDate.now())) {
            throw new BadRequestException("Expired medicines cannot be restocked; choose QUARANTINE");
        }
        if (request.getCondition() == MedicineReturn.ReturnCondition.RESTOCKABLE
                && (item.getStatus() == InventoryItem.StockStatus.QUARANTINED
                || item.getStatus() == InventoryItem.StockStatus.EXPIRED)) {
            throw new BadRequestException("A quarantined or expired batch cannot be restored to sellable stock");
        }

        int before = item.getQuantityAvailable();
        item.setQuantityAvailable(before + request.getQuantity());
        boolean quarantine = request.getCondition() == MedicineReturn.ReturnCondition.QUARANTINE
                || request.getReason() == MedicineReturn.ReturnReason.DAMAGED
                || request.getReason() == MedicineReturn.ReturnReason.EXPIRED;
        item.setStatus(quarantine ? InventoryItem.StockStatus.QUARANTINED : computeStatus(item));
        inventoryRepository.save(item);

        MedicineReturn record = medicineReturnRepository.save(MedicineReturn.builder()
                .inventoryItemId(item.getId()).distributorId(item.getDistributorId())
                .productId(item.getProductId()).productSku(item.getProductSku())
                .productName(item.getProductName()).batchNumber(item.getBatchNumber())
                .orderNumber(request.getOrderNumber()).quantity(request.getQuantity())
                .reason(request.getReason()).condition(request.getCondition())
                .notes(request.getNotes()).receivedByUser(performedBy)
                .decision(quarantine ? "QUARANTINED_NOT_SELLABLE" : "RESTOCKED")
                .createdAt(Instant.now()).build());

        inventoryAuditLogRepository.save(InventoryAuditLog.builder()
                .inventoryItemId(item.getId()).distributorId(item.getDistributorId())
                .productId(item.getProductId()).batchNumber(item.getBatchNumber())
                .action(quarantine ? "RETURN_QUARANTINED" : "RETURN_RESTOCKED")
                .quantityChange(request.getQuantity()).quantityBefore(before)
                .quantityAfter(item.getQuantityAvailable()).reason(request.getReason().name())
                .referenceId(record.getId()).performedBy(performedBy).createdAt(Instant.now()).build());
        return record;
    }

    public List<MedicineReturn> getReturns(String distributorId, boolean admin) {
        return admin ? medicineReturnRepository.findAll()
                : medicineReturnRepository.findByDistributorIdOrderByCreatedAtDesc(distributorId);
    }

    public List<InventoryAuditLog> getInventoryAudit(String distributorId, boolean admin) {
        return admin ? inventoryAuditLogRepository.findTop200ByOrderByCreatedAtDesc()
                : inventoryAuditLogRepository.findTop200ByDistributorIdOrderByCreatedAtDesc(distributorId);
    }

    public List<InventoryItem> getInventoryForProduct(String productId) {
        return inventoryRepository.findByProductId(productId);
    }

    public List<InventoryItem> getAllInventory(String distributorId, boolean admin) {
        return admin ? inventoryRepository.findAll() : inventoryRepository.findByDistributorId(distributorId);
    }

    public List<InventoryItem> getLowStockItems() {

        return inventoryRepository.findLowStockItems();
    }

    public List<InventoryItem> getExpiringItems(int daysAhead) {

        if (daysAhead < 0) {
            throw new BadRequestException(
                    "Days ahead cannot be negative"
            );
        }

        LocalDate cutoff = LocalDate.now().plusDays(daysAhead);

        return inventoryRepository.findExpiringBetween(LocalDate.now(), cutoff);
    }

    /**
     * Mark batches as expired once their expiry date has passed.
     * Quarantined batches retain their quarantine state for audit purposes.
     */
    @Scheduled(cron = "0 0 1 * * *")
    public void markExpiredInventory() {
        LocalDate today = LocalDate.now();
        Query query = Query.query(
                Criteria.where("expiryDate").lt(today)
                        .and("status").nin(
                                InventoryItem.StockStatus.EXPIRED.name(),
                                InventoryItem.StockStatus.QUARANTINED.name()
                        )
        );
        Update update = new Update().set("status", InventoryItem.StockStatus.EXPIRED.name());
        long modified = mongoTemplate.updateMulti(query, update, InventoryItem.class).getModifiedCount();
        if (modified > 0) {
            log.info("Marked {} inventory batches as expired", modified);
        }
    }

    // --------------------------------------------------
    // FEFO STOCK RESERVATION WITH IDEMPOTENCY
    // --------------------------------------------------

    @Transactional
    public List<StockAllocation> reserveStockWithAllocations(
            String reservationId,
            String productId,
            String warehouseId,
            int quantity
    ) {

        if (reservationId == null || reservationId.isBlank()) {
            throw new BadRequestException(
                    "Reservation ID is required"
            );
        }

        if (productId == null || productId.isBlank()) {
            throw new BadRequestException(
                    "Product ID is required"
            );
        }

        if (quantity <= 0) {
            throw new BadRequestException(
                    "Reservation quantity must be greater than zero"
            );
        }

        // Check whether this reservation already exists.
        StockReservation existing =
                stockReservationRepository
                        .findByReservationId(reservationId)
                        .orElse(null);

        if (existing != null) {

            boolean sameRequest =
                    productId.equals(existing.getProductId())
                    && quantity == existing.getRequestedQuantity()
                    && normalizeWarehouse(warehouseId).equals(
                            normalizeWarehouse(existing.getWarehouseId())
                    );

            if (!sameRequest) {
                throw new BadRequestException(
                        "Reservation ID already exists with different details"
                );
            }

            if (existing.getStatus()
                    == StockReservation.ReservationStatus.RELEASED) {

                throw new BadRequestException(
                        "This reservation has already been released"
                );
            }

            log.info(
                    "Returning existing reservation: {}",
                    reservationId
            );

            return existing.getAllocations();
        }

        LocalDate today = LocalDate.now();

        List<InventoryItem> batches;

        if (warehouseId == null || warehouseId.isBlank()) {

            batches = inventoryRepository.findEligibleBatches(
                    productId,
                    today
            );

        } else {

            batches = inventoryRepository.findEligibleBatchesByWarehouse(
                    productId,
                    warehouseId,
                    today
            );
        }

        // FEFO: First Expiry, First Out.
        batches.sort(
                Comparator.comparing(
                        InventoryItem::getExpiryDate,
                        Comparator.nullsLast(Comparator.naturalOrder())
                )
        );

        List<StockAllocation> allocations = new ArrayList<>();

        int remaining = quantity;

        for (InventoryItem batch : batches) {

            if (remaining <= 0) {
                break;
            }

            int available = batch.getQuantityOnHand();

            if (available <= 0) {
                continue;
            }

            int reserveQuantity = Math.min(
                    available,
                    remaining
            );

            InventoryItem updated = reserveBatchAtomically(
                    batch,
                    reserveQuantity,
                    today
            );

            if (updated == null) {
                continue;
            }

            allocations.add(
                    StockAllocation.builder()
                            .reservationId(reservationId)
                            .inventoryItemId(updated.getId())
                            .batchNumber(updated.getBatchNumber())
                            .warehouseId(updated.getWarehouseId())
                            .quantity(reserveQuantity)
                            .build()
            );
            writeReservationAudit(updated, "STOCK_RESERVED", -reserveQuantity,
                    batch.getQuantityReserved(), updated.getQuantityReserved(),
                    "Order stock reservation", reservationId);

            remaining -= reserveQuantity;
        }

        // Throwing inside the transaction rolls back all earlier
        // inventory increments.
        if (remaining > 0) {

            throw new BadRequestException(
                    "Insufficient available stock for product: "
                            + productId
            );
        }

        StockReservation reservation = StockReservation.builder()
                .reservationId(reservationId)
                .productId(productId)
                .warehouseId(warehouseId)
                .requestedQuantity(quantity)
                .allocations(allocations)
                .status(StockReservation.ReservationStatus.ACTIVE)
                .createdAt(Instant.now())
                .build();

        stockReservationRepository.save(reservation);

        log.info(
                "Stock reserved successfully. Reservation ID: {}, Product: {}, Quantity: {}",
                reservationId,
                productId,
                quantity
        );

        return allocations;
    }

    // --------------------------------------------------
    // ATOMIC INVENTORY UPDATE
    // --------------------------------------------------

    private InventoryItem reserveBatchAtomically(
            InventoryItem batch,
            int quantity,
            LocalDate today
    ) {

        Document queryDocument = new Document()
                .append("_id", batch.getId())
                .append("productId", batch.getProductId())
                .append("status", new Document(
                        "$nin",
                        List.of("EXPIRED", "QUARANTINED")
                ))
                .append("$or", List.of(
                        new Document("expiryDate", null),
                        new Document(
                                "expiryDate",
                                new Document("$gte", today)
                        )
                ))
                .append("$expr", new Document(
                        "$gte",
                        List.of(
                                new Document(
                                        "$subtract",
                                        List.of(
                                                "$quantityAvailable",
                                                "$quantityReserved"
                                        )
                                ),
                                quantity
                        )
                ));

        Query query = new BasicQuery(queryDocument);

        Update update = new Update()
                .inc("quantityReserved", quantity);

        InventoryItem updated = mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                InventoryItem.class
        );

        if (updated != null) {
            updateInventoryStatus(updated);
        }

        return updated;
    }

    // --------------------------------------------------
    // RELEASE STOCK USING RESERVATION ID
    // --------------------------------------------------

    @Transactional
    public void releaseReservation(String reservationId) {

        if (reservationId == null || reservationId.isBlank()) {
            throw new BadRequestException(
                    "Reservation ID is required"
            );
        }

        StockReservation reservation =
                stockReservationRepository
                        .findByReservationId(reservationId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Reservation not found: " + reservationId
                                )
                        );

        // Idempotent release: never decrement twice.
        if (reservation.getStatus()
                == StockReservation.ReservationStatus.RELEASED) {

            log.info(
                    "Reservation already released: {}",
                    reservationId
            );

            return;
        }

        for (StockAllocation allocation : reservation.getAllocations()) {

            if (allocation.getInventoryItemId() == null
                    || allocation.getQuantity() <= 0) {

                throw new IllegalStateException(
                        "Invalid allocation in reservation: "
                                + reservationId
                );
            }

            Query query = Query.query(
                    Criteria.where("_id")
                            .is(allocation.getInventoryItemId())
                            .and("quantityReserved")
                            .gte(allocation.getQuantity())
            );

            Update update = new Update()
                    .inc(
                            "quantityReserved",
                            -allocation.getQuantity()
                    );

            InventoryItem updated = mongoTemplate.findAndModify(
                    query,
                    update,
                    FindAndModifyOptions.options().returnNew(true),
                    InventoryItem.class
            );

            if (updated == null) {
                throw new IllegalStateException(
                        "Unable to release inventory item: "
                                + allocation.getInventoryItemId()
                );
            }

            updateInventoryStatus(updated);
            writeReservationAudit(updated, "RESERVATION_RELEASED", allocation.getQuantity(),
                    updated.getQuantityReserved() + allocation.getQuantity(),
                    updated.getQuantityReserved(),
                    "Order reservation released", reservationId);
        }

        reservation.setStatus(
                StockReservation.ReservationStatus.RELEASED
        );

        reservation.setReleasedAt(Instant.now());

        stockReservationRepository.save(reservation);

        log.info(
                "Stock reservation released successfully: {}",
                reservationId
        );
    }

    // --------------------------------------------------
    // UPDATE INVENTORY STATUS WITHOUT STALE SAVE
    // --------------------------------------------------

    private void updateInventoryStatus(InventoryItem item) {

        Query query = Query.query(
                Criteria.where("_id").is(item.getId())
        );

        Update update = new Update()
                .set("status", computeStatus(item));

        mongoTemplate.updateFirst(
                query,
                update,
                InventoryItem.class
        );
    }

    // --------------------------------------------------
    // STOCK STATUS
    // --------------------------------------------------

    private InventoryItem.StockStatus computeStatus(
            InventoryItem item
    ) {

        if (item.getExpiryDate() != null
                && item.getExpiryDate().isBefore(LocalDate.now())) {

            return InventoryItem.StockStatus.EXPIRED;
        }

        int onHand = item.getQuantityOnHand();

        if (onHand <= 0) {
            return InventoryItem.StockStatus.OUT_OF_STOCK;
        }

        if (onHand <= lowStockThreshold) {
            return InventoryItem.StockStatus.LOW_STOCK;
        }

        return InventoryItem.StockStatus.IN_STOCK;
    }

    private String normalizeWarehouse(String warehouseId) {

        return warehouseId == null || warehouseId.isBlank()
                ? ""
                : warehouseId.trim();
    }
}