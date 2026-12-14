package com.edublitz.productservice.repository;

import com.edublitz.productservice.model.InventoryItem;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryRepository extends MongoRepository<InventoryItem, String> {

    // Find all inventory batches for a product
    List<InventoryItem> findByProductId(String productId);

    // Find a specific batch in a warehouse
    Optional<InventoryItem> findByProductIdAndWarehouseIdAndBatchNumber(
            String productId,
            String warehouseId,
            String batchNumber
    );

    // Find inventory belonging to a distributor
    List<InventoryItem> findByDistributorId(String distributorId);

    // Find inventory in a warehouse
    List<InventoryItem> findByWarehouseId(String warehouseId);

    // Only upcoming expiry batches are included; expired and quarantined batches are separate.
    @Query("""
            {
                'expiryDate': { '$gte': ?0, '$lte': ?1 },
                'status': { '$nin': ['EXPIRED', 'QUARANTINED'] }
            }
            """)
    List<InventoryItem> findExpiringBetween(LocalDate today, LocalDate cutoff);

    // Find eligible batches for stock reservation without warehouse restriction.
    // Expired and quarantined stock is excluded.
    // Batches with no expiry date are allowed, but will be sorted separately.
    @Query("""
            {
                'productId': ?0,
                'status': { '$nin': ['EXPIRED', 'QUARANTINED'] },
                '$or': [
                    { 'expiryDate': null },
                    { 'expiryDate': { '$gte': ?1 } }
                ],
                '$expr': {
                    '$gt': [
                        { '$subtract': ['$quantityAvailable', '$quantityReserved'] },
                        0
                    ]
                }
            }
            """)
    List<InventoryItem> findEligibleBatches(
            String productId,
            LocalDate today
    );

    // Find eligible batches in a particular warehouse
    @Query("""
            {
                'productId': ?0,
                'warehouseId': ?1,
                'status': { '$nin': ['EXPIRED', 'QUARANTINED'] },
                '$or': [
                    { 'expiryDate': null },
                    { 'expiryDate': { '$gte': ?2 } }
                ],
                '$expr': {
                    '$gt': [
                        { '$subtract': ['$quantityAvailable', '$quantityReserved'] },
                        0
                    ]
                }
            }
            """)
    List<InventoryItem> findEligibleBatchesByWarehouse(
            String productId,
            String warehouseId,
            LocalDate today
    );

    // Find low-stock inventory using MongoDB field-to-field comparison.
    // Available stock = quantityAvailable - quantityReserved.
    @Aggregation(pipeline = {
            """
            {
                '$match': {
                    'status': { '$nin': ['EXPIRED', 'QUARANTINED'] }
                }
            }
            """,
            """
            {
                '$match': {
                    '$expr': {
                        '$lte': [
                            {
                                '$subtract': [
                                    '$quantityAvailable',
                                    '$quantityReserved'
                                ]
                            },
                            '$reorderLevel'
                        ]
                    }
                }
            }
            """
    })
    List<InventoryItem> findLowStockItems();
}