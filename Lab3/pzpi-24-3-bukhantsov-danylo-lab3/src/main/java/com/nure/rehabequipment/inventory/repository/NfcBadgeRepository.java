package com.nure.rehabequipment.inventory.repository;

import com.nure.rehabequipment.inventory.entity.BadgeUid;
import com.nure.rehabequipment.inventory.entity.NfcBadge;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NfcBadgeRepository extends JpaRepository<NfcBadge, BadgeUid> {}
