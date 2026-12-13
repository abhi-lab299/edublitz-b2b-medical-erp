package com.edublitz.productservice.repository;

import com.edublitz.productservice.model.InventoryAuditLog;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;

public interface InventoryAuditLogRepository extends MongoRepository<InventoryAuditLog, String> {
    List<InventoryAuditLog> findTop200ByDistributorIdOrderByCreatedAtDesc(String distributorId);
    List<InventoryAuditLog> findTop200ByOrderByCreatedAtDesc();
}