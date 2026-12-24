package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.admin.service.SystemSettingsService;
import com.nure.rehabequipment.events.dto.*;
import com.nure.rehabequipment.events.dto.EventsDtos.*;
import com.nure.rehabequipment.events.dto.IngestionDtos.*;
import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.mapper.MeasurementMapper;
import com.nure.rehabequipment.events.service.DeviceSyncService.CaptureTime;
import com.nure.rehabequipment.inventory.entity.*;
import com.nure.rehabequipment.inventory.repository.IotModuleRepository;
import com.nure.rehabequipment.shared.*;

import io.micrometer.core.instrument.MeterRegistry;

import jakarta.persistence.EntityManager;

import org.springframework.http.HttpStatus;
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
    private final SystemSettingsService settings;
    private final ReadService reads;

    public record Delivery(boolean created, EventView view) {}

    private record Candidate(EquipmentEvent event, Long item, Measurement measurement) {}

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
            SystemSettingsService settings) {
        this.em = em;
        this.db = db;
        this.locks = locks;
        this.replay = replay;
        this.receipts = receipts;
        this.modules = modules;
        this.meters = meters;
        this.clock = clock;
        this.settings = settings;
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
        store(prepare(id, body, actor, null));
        return delivery(id, true);
    }

    public EventAck submitIncoming(IncomingEvent input, CaptureTime captured, boolean valid) {
        var actor = People.current();
        var id = input.eventId();
        locks.topology(false);
        boolean reserved;
        try {
            reserved = receipts.reserve("event", id, actor.source(), input, () -> false);
        } catch (ApiException collision) {
            return reject(input, actor, collision.code, false);
        }
        if (!reserved) {
            var failure = db.sql("select rejection_code from ingestion_receipts where kind='event' and id=?")
                    .param(id).query((rs, n) -> Optional.ofNullable(rs.getString(1))).single();
            return failure.map(code -> new EventAck(id, Disposition.DUPLICATE, EventOutcome.rejected,
                            code, null, null))
                    .orElseGet(() -> acknowledgement(delivery(id, false).view(), true));
        }

        Candidate prepared;
        try {
            if (!valid || captured == null) throw ApiException.bad("Invalid event fields or clock data.");
            if (captured.at().isBefore(Instant.EPOCH)
                    || (input.occurredAt() != null && (input.occurredAt().isBefore(Instant.EPOCH)
                            || input.occurredAt().isAfter(clock.instant().plus(settings.maxFutureSkew())))))
                throw ApiException.bad("Event timestamps fall outside the supported range.");
            if (!actor.device() && input.equipmentItemId() == null)
                throw ApiException.bad("Staff events require equipmentItemId.");
            if (actor.device() && input.type().handover() != (input.badgeUid() != null))
                throw ApiException.bad("A device badge UID applies only to an issue or return.");
            if (!actor.device() && (input.badgeUid() != null || input.bootId() != null
                    || input.uptimeMs() != null || input.sequence() != null))
                throw ApiException.bad("Staff events derive identity and time from the signed-in client.");
            if ((input.type() == Type.TELEMETRY) != (input.measurement() != null))
                throw ApiException.bad("Telemetry requires measurement and other events omit it.");
            var type = input.type().stored;
            EventSubmit body = switch (input.type()) {
                case ISSUE, RETURN -> new EventSubmit.Handover(type, captured.at(), input.badgeUid());
                case TELEMETRY -> new EventSubmit.Telemetry(type, captured.at(), input.measurement());
                default -> new EventSubmit.Observation(type, captured.at());
            };
            prepared = prepare(id, body, actor, input.equipmentItemId());
            prepared.event().recordCapture(input, captured.quality());
        } catch (ApiException invalid) {
            if (invalid.status.equals(HttpStatus.FORBIDDEN)) throw invalid;
            return reject(input, actor, invalid.code, true);
        }
        store(prepared);
        return acknowledgement(delivery(id, true).view(), false);
    }

    private EventAck reject(IncomingEvent input, People actor, String reason, boolean reserved) {
        if (reserved)
            db.sql("update ingestion_receipts set rejection_code=? where kind='event' and id=?")
                    .param(reason).param(input.eventId()).update();
        db.sql("""
                insert into rejected_events(event_id,source,reason,payload_digest)
                values (?,?,?,?) on conflict do nothing
                """).param(input.eventId()).param(actor.source()).param(reason).param(receipts.digest(input)).update();
        return new EventAck(input.eventId(), Disposition.REJECTED, EventOutcome.rejected, reason, null, null);
    }

    private static EventAck acknowledgement(EventView result, boolean duplicate) {
        var disposition = duplicate ? Disposition.DUPLICATE
                : result.outcome() == EventOutcome.accepted ? Disposition.ACCEPTED : Disposition.REJECTED;
        return new EventAck(result.eventId(), disposition, result.outcome(), result.rejectionCode(),
                result.occurredAt(), result.timeQuality());
    }

    private Candidate prepare(UUID id, EventSubmit body, People actor, Long requestedItem) {
        if (body.occurredAt().isAfter(clock.instant().plus(settings.maxFutureSkew())))
            throw ApiException.bad("occurredAt is beyond the supported device clock skew.");
        Measurement measurement = switch (body) {
            case EventSubmit.Telemetry t -> t.measurement();
            case EventSubmit.Diagnostic d -> d.measurement();
            default -> null;
        };
        if (measurement != null) MeasurementMapper.validate(measurement);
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
        } else if (actor.device()) {
            var a = moduleAt(actor.id(), body.occurredAt());
            item = a.getEquipmentItem().getId();
            if (requestedItem != null && !requestedItem.equals(item))
                throw ApiException.conflict("equipment_assignment_mismatch", "The event does not match the device assignment.");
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
        } else {
            item = requestedItem;
            locks.item(item);
            e.setStaffEquipment(locks.require(EquipmentItem.class, item));
            e.setReportedByStaff(locks.require(StaffAccount.class, actor.id()));
        }
        return new Candidate(e, item, measurement);
    }

    private void store(Candidate candidate) {
        var event = candidate.event();
        em.persist(event);
        if (candidate.measurement() != null)
            em.persist(MeasurementMapper.toEntity(event, candidate.measurement()));
        em.flush();
        if (candidate.item() != null) replay.replay(candidate.item(), event.getOccurredAt());
        else replay.append(event.getId(), "accepted", null);
        var lag = Duration.between(event.getOccurredAt(), clock.instant());
        if (!lag.isNegative()) meters.timer("rehab.ingestion.lag").record(lag);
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
                            e.getScannedBadgeUid() == null ? null : HexFormat.of().formatHex(e.getScannedBadgeUid()));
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
