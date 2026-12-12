package com.edublitz.productservice.repository;

import com.edublitz.productservice.model.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends MongoRepository<Product, String> {

    // Find product by SKU
    Optional<Product> findBySku(String sku);

    // Check whether SKU already exists
    boolean existsBySku(String sku);

    // Find active products by category
    Page<Product> findByCategoryAndActiveTrue(
            Product.ProductCategory category,
            Pageable pageable
    );

    // Find active products by distributor
    Page<Product> findByDistributorIdAndActiveTrue(
            String distributorId,
            Pageable pageable
    );

    // Find active products by category and distributor
    Page<Product> findByCategoryAndDistributorIdAndActiveTrue(
            Product.ProductCategory category,
            String distributorId,
            Pageable pageable
    );

    // Find all active products
    Page<Product> findByActiveTrue(Pageable pageable);

    // Search active products by name
    @Query("{ 'name': { $regex: ?0, $options: 'i' }, 'active': true }")
    Page<Product> searchByName(
            String namePattern,
            Pageable pageable
    );

    // Find all products belonging to a distributor
    List<Product> findByDistributorId(String distributorId);
}