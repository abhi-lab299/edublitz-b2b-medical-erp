package com.edublitz.orderservice.repository;

import com.edublitz.orderservice.model.DeliveryLocation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface DeliveryLocationRepository extends MongoRepository<DeliveryLocation, String> {
    List<DeliveryLocation> findTop100ByOrderIdOrderByRecordedAtDesc(String orderId);
}
