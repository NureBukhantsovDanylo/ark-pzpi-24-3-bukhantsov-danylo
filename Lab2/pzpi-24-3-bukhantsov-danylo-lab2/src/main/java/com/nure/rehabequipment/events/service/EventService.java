package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.events.dto.*;
import com.nure.rehabequipment.events.dto.EventsDtos.*;
import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.mapper.MeasurementMapper;
import com.nure.rehabequipment.inventory.entity.*;
import com.nure.rehabequipment.inventory.repository.IotModuleRepository;
import com.nure.rehabequipment.shared.*;

import io.micrometer.core.instrument.MeterRegistry;

import jakarta.persistence.EntityManager;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@Transactional
public class EventService {
    private final EntityManager em;
    private final JdbcClient db;
    private final Locks locks;
    private final ReplayService replay;
    private final Receipts receipts;
    private final IotModuleRepository modules;
    private final MeterRegistry meters;
    private final Clock clock;
    private final Duration clockSkew;
    private final ReadService reads;

    public record Delivery(boolean created, EventView view) {}

    public EventService(
            EntityManager em,
            JdbcClient db,
            Locks locks,
            ReplayService replay,
            Receipts receipts,
            IotModuleRepository modules,
            MeterRegistry meters,
            Clock clock,
            ReadService reads,
            @Value("${rehab.events.max-future-skew}") Duration clockSkew) {
        this.em = em;
        this.db = db;
        this.locks = locks;
        this.replay = replay;
        this.receipts = receipts;
        this.modules = modules;
        this.meters = meters;
        this.clock = clock;
        this.clockSkew = clockSkew;
        this.reads = reads;
    }

    public Delivery submit(UUID id, EventSubmit body) {
        var actor = People.current();
        boolean diagnostic = body instanceof EventSubmit.Diagnostic;
        if (diagnostic) People.require("maintenance.report");
        else if (!actor.device()) throw ApiException.denied();
        locks.topology(false);
        if (!receipts.reserve("event", id, actor.source(), body, () -> body.equals(original(id))))
            return delivery(id, false);
        if (body.occurredAt().isAfter(clock.instant().plus(clockSkew)))
            throw ApiException.bad("occurredAt is beyond the supported device clock skew.");
        var e = new EquipmentEvent();
        e.setId(id);
        e.setOccurredAt(body.occurredAt());
        e.setEventType(body.eventType());
        Long item = null;
        if (body instanceof EventSubmit.Diagnostic diagnosticBody) {
            var m =
                    modules.findByDeviceIdentifier(diagnosticBody.deviceIdentifier())
                            .orElseThrow(ApiException::missing);
            e.setIotModule(m);
            e.setSourceModule(m);
            e.setReportedByStaff(locks.require(StaffAccount.class, actor.id()));
        } else {
            var a = moduleAt(actor.id(), body.occurredAt());
            item = a.getEquipmentItem().getId();
            locks.item(item);
            e.setIotModuleAssignment(a);
            e.setSourceModule(a.getIotModule());
            if (body instanceof EventSubmit.Handover h) {
                byte[] uid = HexFormat.of().parseHex(h.badgeUid());
                e.setScannedBadgeUid(uid);
                var badge = badgeAt(uid, h.occurredAt());
                if (badge.isPresent()) e.setBadgeAssignment(badge.get());
                else e.setUnmatchedBadgeUid(uid);
            }
        }
        em.persist(e);
        Measurement m =
                switch (body) {
                    case EventSubmit.Telemetry t -> t.measurement();
                    case EventSubmit.Diagnostic d -> d.measurement();
                    default -> null;
                };
        if (m != null) em.persist(MeasurementMapper.toEntity(e, m));
        em.flush();
        if (item != null) replay.replay(item, e.getOccurredAt());
        else replay.append(id, "accepted", null);
        var lag = Duration.between(body.occurredAt(), clock.instant());
        if (!lag.isNegative()) meters.timer("rehab.ingestion.lag").record(lag);
        return delivery(id, true);
    }

    private Delivery delivery(UUID id, boolean created) {
        return new Delivery(created, reads.result(Resource.Event, null, id, EventView.class));
    }

    public IotModuleAssignment moduleAt(long module, Instant at) {
        long id =
                db.sql(
                                "select id from iot_module_assignments where iot_module_id=? and tstzrange(assigned_at,unassigned_at,'[)') @> ?")
                        .param(module)
                        .param(Times.sql(at))
                        .query(Long.class)
                        .optional()
                        .orElseThrow(
                                () ->
                                        ApiException.conflict(
                                                "module_assignment_missing",
                                                "The module had no equipment assignment at occurrence."));
        return locks.require(IotModuleAssignment.class, id);
    }

    public Optional<BadgeAssignment> badgeAt(byte[] uid, Instant at) {
        return db.sql(
                        "select id from badge_assignments where badge_uid=? and tstzrange(assigned_at,unassigned_at,'[)') @> ?")
                .param(uid)
                .param(Times.sql(at))
                .query(Long.class)
                .optional()
                .map(id -> locks.require(BadgeAssignment.class, id));
    }

    @Transactional(readOnly = true)
    public MeasurementView measurement(UUID id) {
        People.require("history.read");
        return MeasurementMapper.view(locks.require(EventMeasurement.class, id));
    }

    public EventSubmit original(UUID id) {
        var e = locks.require(EquipmentEvent.class, id);
        return switch (e.getEventType()) {
            case checkout, return_to_stock ->
                    new EventSubmit.Handover(
                            e.getEventType(),
                            e.getOccurredAt(),
                            HexFormat.of().formatHex(e.getScannedBadgeUid()));
            case ble_diagnostic ->
                    new EventSubmit.Diagnostic(
                            e.getEventType(),
                            e.getOccurredAt(),
                            e.getIotModule().getDeviceIdentifier(),
                            originalMeasurement(id));
            case telemetry ->
                    new EventSubmit.Telemetry(
                            e.getEventType(), e.getOccurredAt(), originalMeasurement(id));
            default -> new EventSubmit.Observation(e.getEventType(), e.getOccurredAt());
        };
    }

    private Measurement originalMeasurement(UUID id) {
        var measurement = em.find(EventMeasurement.class, id);
        return measurement == null ? null : MeasurementMapper.input(measurement);
    }
}
