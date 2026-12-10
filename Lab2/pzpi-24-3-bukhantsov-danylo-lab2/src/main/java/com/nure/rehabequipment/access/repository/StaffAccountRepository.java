package com.nure.rehabequipment.access.repository;

import com.nure.rehabequipment.access.entity.StaffAccount;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StaffAccountRepository extends JpaRepository<StaffAccount, Long> {
    Optional<StaffAccount> findByUsername(String username);
}
