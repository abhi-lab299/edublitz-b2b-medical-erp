package com.edublitz.productservice.repository;

import com.edublitz.productservice.model.StockReservation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StockReservationRepository
        extends MongoRepository<StockReservation, String> {

    Optional<StockReservation> findByReservationId(String reservationId);

    Optional<StockReservation> findByReservationIdAndStatus(
            String reservationId,
            StockReservation.ReservationStatus status
    );

    boolean existsByReservationId(String reservationId);
}