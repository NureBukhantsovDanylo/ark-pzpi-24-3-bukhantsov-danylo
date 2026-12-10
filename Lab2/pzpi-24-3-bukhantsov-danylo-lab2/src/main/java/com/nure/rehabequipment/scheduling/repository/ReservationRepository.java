package com.nure.rehabequipment.scheduling.repository;

import com.nure.rehabequipment.scheduling.entity.Reservation;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {}
