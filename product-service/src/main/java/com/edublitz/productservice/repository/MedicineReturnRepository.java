package com.edublitz.productservice.repository;

import com.edublitz.productservice.model.MedicineReturn;
import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;

public interface MedicineReturnRepository extends MongoRepository<MedicineReturn, String> {
    List<MedicineReturn> findByDistributorIdOrderByCreatedAtDesc(String distributorId);
}