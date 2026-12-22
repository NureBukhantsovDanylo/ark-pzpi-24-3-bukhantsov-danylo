package com.nure.rehabequipment.events.controller;

import com.nure.rehabequipment.events.dto.ReportDtos.*;
import com.nure.rehabequipment.events.service.EquipmentReports;

import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportingController {
    private final EquipmentReports reports;

    public ReportingController(EquipmentReports reports) {
        this.reports = reports;
    }

    @GetMapping("/downtime")
    public List<DowntimeView> reportDowntime(
            @RequestParam Instant from, @RequestParam Instant to,
            @RequestParam(required = false) @Positive Long equipmentItemId) {
        return reports.downtime(from, to, equipmentItemId);
    }

    @GetMapping("/usage")
    public List<UsageView> reportUsage(
            @RequestParam Instant from, @RequestParam Instant to,
            @RequestParam(required = false) @Positive Long equipmentItemId,
            @RequestParam(defaultValue = "0") @PositiveOrZero int offset,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return reports.usage(from, to, equipmentItemId, offset, limit);
    }
}
