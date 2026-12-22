package com.nure.rehabequipment.inventory.repository;

import com.nure.rehabequipment.inventory.entity.IotModuleCredential;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IotModuleCredentialRepository extends JpaRepository<IotModuleCredential, Long> {
    Optional<IotModuleCredential> findByIotModuleIdAndRevokedAtIsNull(Long iotModuleId);
}
