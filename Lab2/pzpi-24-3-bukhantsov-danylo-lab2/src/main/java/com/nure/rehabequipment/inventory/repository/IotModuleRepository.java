package com.nure.rehabequipment.inventory.repository;

import com.nure.rehabequipment.inventory.entity.IotModule;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IotModuleRepository extends JpaRepository<IotModule, Long> {
    Optional<IotModule> findByDeviceIdentifier(UUID deviceIdentifier);
}
