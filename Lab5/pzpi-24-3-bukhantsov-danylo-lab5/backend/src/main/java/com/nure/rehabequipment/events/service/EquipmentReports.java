package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.events.dto.ReportDtos.*;
import com.nure.rehabequipment.events.repository.ReportingRepository;
import com.nure.rehabequipment.shared.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class EquipmentReports {
    private final ReportingRepository reports;
    private final Clock clock;

    public EquipmentReports(ReportingRepository reports, Clock clock) {
        this.reports = reports;
        this.clock = clock;
    }

    public List<DowntimeView> downtime(Instant from, Instant to, Long item) {
        People.require("history.read");
        return reports.downtime(from, effectiveEnd(from, to), item);
    }

    public List<UsageView> usage(Instant from, Instant to, Long item, int offset, int limit) {
        People.require("history.read");
        return reports.usage(from, effectiveEnd(from, to), item, offset, limit);
    }

    private Instant effectiveEnd(Instant from, Instant to) {
        if (!to.isAfter(from)) throw ApiException.bad("to must follow from.");
        Instant now = clock.instant();
        return to.isAfter(now) ? now : to;
    }
}
