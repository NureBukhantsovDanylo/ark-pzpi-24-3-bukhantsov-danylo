package com.nure.rehabequipment.maintenance.repository;

import com.nure.rehabequipment.maintenance.entity.DefectReport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface DefectReportRepository extends JpaRepository<DefectReport, UUID> {}
