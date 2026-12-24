package com.nure.rehabequipment.maintenance.service;

import com.nure.rehabequipment.admin.service.AuditLogService;
import com.nure.rehabequipment.events.dto.*;
import com.nure.rehabequipment.events.dto.EventsDtos.Measurement;
import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.service.*;
import com.nure.rehabequipment.inventory.entity.BadgeAssignment;
import com.nure.rehabequipment.maintenance.dto.CorrectionBodies.*;
import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.maintenance.entity.RepairStatus;
import com.nure.rehabequipment.shared.*;

import jakarta.validation.Validator;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

import java.time.*;
import java.util.*;

@Service
@Transactional
public class CorrectionService {
    private final JdbcClient db;
    private final JsonMapper json;
    private final Validator validator;
    private final Locks locks;
    private final ReplayService replay;
    private final EventService events;
    private final Receipts receipts;
    private final AuditLogService audit;

    public CorrectionService(
            JdbcClient db,
            JsonMapper json,
            Validator validator,
            Locks locks,
            ReplayService replay,
            EventService events,
            Receipts receipts,
            AuditLogService audit) {
        this.db = db;
        this.json = json;
        this.validator = validator;
        this.locks = locks;
        this.replay = replay;
        this.events = events;
        this.receipts = receipts;
        this.audit = audit;
    }

    public long apply(CorrectionCreate request) {
        var actor = People.require("history.correct");
        var match = CorrectionTarget.resolve(request.targetUri());
        var target = match.target();
        boolean delete = request.action() == CorrectionAction.delete;
        if (delete == (request.replacement() != null && !request.replacement().isNull()))
            throw ApiException.bad("Replacement data is required only for a replacement.");
        Object input = delete ? null : validated(target, request.replacement());
        locks.topology(true);
        var before = snapshot(match);
        if (before.get("version").asLong() != request.targetVersion())
            throw ApiException.conflict("stale_target", "The historical record has changed.");
        var affected = new TreeMap<Long, Instant>();
        collectEquipment(target, before, affected);
        boolean decisionOverride =
                input instanceof DecisionReplacement && effectiveDecision(before);
        preserveOriginalReceipt(target, before);
        db.sql("select set_config('rehab.correction','on',true)").query(String.class).single();
        if (delete) remove(match, before);
        else if (input instanceof EventSubmit submission) replaceEvent(match, before, submission);
        else {
            var values = columns(input);
            if (input instanceof DecisionReplacement decision) {
                if ((decision.outcome() == EventOutcome.rejected)
                                != (decision.rejectionCode() != null)
                        || (decision.rejectionCode() != null && decision.rejectionCode().isBlank()))
                    throw ApiException.bad(
                            "A rejected decision requires a non-empty rejection code.");
                if (decisionOverride) {
                    clearEarlierOverride(before);
                    values.put("override_policy", true);
                }
            }
            update(match, values);
        }
        JsonNode after = delete ? null : snapshot(match);
        if (after != null) collectEquipment(target, after, affected);
        maintainDerived(target, before, after, affected);
        if (decisionOverride
                && input instanceof DecisionReplacement replacement
                && replacement.outcome() == EventOutcome.accepted
                && !latestOutcome(uuid(before, "event_id")).equals("accepted"))
            throw ApiException.conflict(
                    "decision_conflicts_with_policy",
                    "The event cannot be accepted under the applicable policy.");
        if (!delete) after = snapshot(match);
        long correctionId =
                db.sql(
                                """
                insert into history_corrections(target_type,target_uri,actor_id,action,reason,before_value,after_value)
                values (?,?,?,?,?,?::jsonb,?::jsonb) returning id
                """)
                        .param(target.name())
                        .param(request.targetUri())
                        .param(actor.id())
                        .param(request.action().name())
                        .param(request.reason().strip())
                        .param(before.toString())
                        .param(after == null ? null : after.toString())
                        .query(Long.class)
                        .single();
        audit.record(
                actor.id(),
                actor.source(),
                "history.corrected",
                "/api/v1/admin/corrections/" + correctionId,
                Map.of(
                        "correctionId",
                        correctionId,
                        "targetType",
                        target.name(),
                        "targetUri",
                        request.targetUri(),
                        "action",
                        request.action().name(),
                        "reason",
                        request.reason().strip()));
        return correctionId;
    }

    private boolean effectiveDecision(JsonNode decision) {
        if (decision.get("override_policy").asBoolean()) return true;
        return db.sql("select max(decision_no) from event_decisions where event_id=?")
                        .param(uuid(decision, "event_id"))
                        .query(Integer.class)
                        .single()
                == decision.get("decision_no").asInt();
    }

    private void clearEarlierOverride(JsonNode decision) {
        db.sql(
                        "update event_decisions set override_policy=false,version=version+1 where event_id=? and decision_no<>? and override_policy")
                .param(uuid(decision, "event_id"))
                .param(decision.get("decision_no").asInt())
                .update();
    }

    private String latestOutcome(UUID id) {
        return db.sql(
                        "select outcome::text from event_decisions where event_id=? order by decision_no desc limit 1")
                .param(id)
                .query(String.class)
                .optional()
                .orElse("");
    }

    private Object validated(CorrectionTarget target, JsonNode node) {
        Object dto;
        try {
            dto = json.treeToValue(node, target.body);
        } catch (tools.jackson.core.JacksonException e) {
            throw ApiException.bad("Replacement fields do not match " + target.name() + ".");
        }
        if (!validator.validate(dto).isEmpty())
            throw ApiException.bad("Invalid replacement for " + target.name() + ".");
        return dto;
    }

    private JsonNode snapshot(CorrectionTarget.Match match) {
        String projection = "(to_jsonb(x)-'key_digest')";
        if (match.target() == CorrectionTarget.Event)
            projection +=
                    """
             || jsonb_build_object('decisions',(select coalesce(jsonb_agg(to_jsonb(d) order by d.decision_no),'[]') from event_decisions d where d.event_id=x.id),
                    'measurement',(select to_jsonb(m) from event_measurements m where m.event_id=x.id))
            """;
        if (match.target() == CorrectionTarget.Reservation
                || match.target() == CorrectionTarget.Inspection)
            projection +=
                    " || jsonb_build_object('history',(select jsonb_agg(to_jsonb(h) order by version) from scheduling_history h where h.kind='"
                            + match.target().table
                            + "' and h.record_id=x.id))";
        return db.sql(
                        "select ("
                                + projection
                                + ")::text from "
                                + match.target().table
                                + " x where "
                                + match.predicate()
                                + " for update of x")
                .params(match.keys())
                .query((rs, n) -> json.readTree(rs.getString(1)))
                .optional()
                .orElseThrow(ApiException::missing);
    }

    private void preserveOriginalReceipt(CorrectionTarget target, JsonNode row) {
        if (target != CorrectionTarget.Event && target != CorrectionTarget.Defect) return;
        String kind = target == CorrectionTarget.Event ? "event" : "defect";
        UUID id = uuid(row, "id");
        if (!db.sql(
                        "select exists(select 1 from ingestion_receipts where kind=? and id=? and digest is null)")
                .param(kind)
                .param(id)
                .query(Boolean.class)
                .single()) return;
        Object input =
                target == CorrectionTarget.Event
                        ? events.original(id)
                        : new DefectSubmit(
                                row.get("equipment_item_id").asLong(),
                                Instant.parse(row.get("reported_at").asString()),
                                row.get("description").asString());
        db.sql("update ingestion_receipts set digest=? where kind=? and id=?")
                .param(receipts.digest(input))
                .param(kind)
                .param(id)
                .update();
    }

    private void remove(CorrectionTarget.Match match, JsonNode row) {
        var target = match.target();
        if (target == CorrectionTarget.Event) {
            var id = uuid(row, "id");
            db.sql("delete from event_measurements where event_id=?").param(id).update();
            db.sql("delete from event_decisions where event_id=?").param(id).update();
        }
        if (target == CorrectionTarget.BadgeAssignment) {
            db.sql(
                            """
                update equipment_events set badge_assignment_id=null,unmatched_badge_uid=scanned_badge_uid,
                    updated_at=clock_timestamp(),version=version+1 where badge_assignment_id=?
                """)
                    .param(row.get("id").asLong())
                    .update();
        }
        db.sql("delete from " + target.table + " x where " + match.predicate())
                .params(match.keys())
                .update();
        if (target == CorrectionTarget.Event || target == CorrectionTarget.Defect)
            db.sql("update ingestion_receipts set deleted=true where kind=? and id=?")
                    .param(target == CorrectionTarget.Event ? "event" : "defect")
                    .param(uuid(row, "id"))
                    .update();
    }

    private static UUID uuid(JsonNode row, String field) {
        return UUID.fromString(row.get(field).asString());
    }

    private static Instant instant(JsonNode row, String field) {
        return Instant.parse(row.get(field).asString());
    }

    private static OffsetDateTime timestamp(Instant time) {
        return time == null ? null : Times.sql(Times.micro(time));
    }

    private Map<String, Object> columns(Object dto) {
        var values = new LinkedHashMap<String, Object>();
        switch (dto) {
            case BadgeAssignmentReplacement v -> {
                values.put("badge_uid", HexFormat.of().parseHex(v.badgeUid()));
                values.put("staff_account_id", v.staffAccountId());
                values.put("assigned_at", timestamp(v.assignedAt()));
                values.put("unassigned_at", timestamp(v.unassignedAt()));
            }
            case ModuleAssignmentReplacement v -> {
                values.put("iot_module_id", v.moduleId());
                values.put("equipment_item_id", v.equipmentItemId());
                values.put("assigned_at", timestamp(v.assignedAt()));
                values.put("unassigned_at", timestamp(v.unassignedAt()));
            }
            case ThresholdReplacement v -> {
                values.put("minimum_percent", v.minimumPercent());
            }
            case CredentialReplacement v -> {
                values.put("revoked_at", timestamp(v.revokedAt()));
            }
            case ReservationReplacement v -> {
                values.put("starts_at", timestamp(v.startsAt()));
                values.put("ends_at", timestamp(v.endsAt()));
                values.put("cancelled_at", timestamp(v.cancelledAt()));
            }
            case InspectionReplacement v -> {
                values.put("due_at", timestamp(v.dueAt()));
                values.put("completed_at", timestamp(v.completedAt()));
                values.put("completed_by_staff_id", v.completedByStaffId());
            }
            case DecisionReplacement v -> {
                values.put("outcome", v.outcome() == null ? null : v.outcome().name());
                values.put("rejection_code", v.rejectionCode());
            }
            case MeasurementReplacement v -> {
                values.put("charge_percent", v.chargePercent());
                values.put("on_base", v.onBase());
                values.put("charging_detected", v.chargingDetected());
                values.put("battery_voltage_mv", v.batteryVoltageMv());
                values.put("buffered_event_count", v.bufferedEventCount());
            }
            case DefectReplacement v -> {
                values.put("equipment_item_id", v.equipmentItemId());
                values.put("reported_at", timestamp(v.reportedAt()));
                values.put("description", v.description());
            }
            case PhotoReplacement v -> {
                values.put("object_key", v.objectKey());
            }
            case RepairReplacement v -> {
                values.put("generated_text", v.generatedText());
            }
            case RepairChangeReplacement v -> {
                values.put("new_status", v.newStatus() == null ? null : v.newStatus().name());
                values.put("new_draft_text", v.newDraftText());
            }
            default -> throw new IllegalArgumentException("Unknown correction body");
        }
        return values;
    }

    private void update(CorrectionTarget.Match m, Map<String, Object> values) {
        var sets = new ArrayList<String>();
        values.keySet()
                .forEach(
                        k ->
                                sets.add(
                                        k
                                                + "=:"
                                                + k
                                                + switch (k) {
                                                    case "outcome" -> "::event_outcome";
                                                    case "event_type" -> "::equipment_event_type";
                                                    case "new_status" -> "::repair_status";
                                                    default -> "";
                                                }));
        sets.add("version=version+1");
        switch (m.target()) {
            case Event, Defect, Repair, Reservation, Inspection ->
                    sets.add("updated_at=clock_timestamp()");
            default -> {}
        }
        db.sql(
                        "update "
                                + m.target().table
                                + " x set "
                                + String.join(",", sets)
                                + " where "
                                + m.predicate())
                .params(m.keys())
                .params(values)
                .update();
    }

    private void replaceEvent(CorrectionTarget.Match match, JsonNode before, EventSubmit body) {
        boolean diagnostic = body instanceof EventSubmit.Diagnostic;
        if (diagnostic != before.get("event_type").asString().equals("ble_diagnostic"))
            throw ApiException.bad("A correction must preserve the authenticated source type.");
        var values = new LinkedHashMap<String, Object>();
        values.put("event_type", body.eventType().name());
        values.put("occurred_at", timestamp(body.occurredAt()));
        Measurement measurement = null;
        if (body instanceof EventSubmit.Diagnostic d) {
            long module =
                    db.sql("select id from iot_modules where device_identifier=?")
                            .param(d.deviceIdentifier())
                            .query(Long.class)
                            .optional()
                            .orElseThrow(ApiException::missing);
            values.put("iot_module_id", module);
            values.put("source_module_id", module);
            measurement = d.measurement();
        } else if (before.hasNonNull("staff_equipment_id")) {
            if (body instanceof EventSubmit.Telemetry t) measurement = t.measurement();
        } else {
            var assignment =
                    events.moduleAt(before.get("source_module_id").asLong(), body.occurredAt());
            values.put("iot_module_assignment_id", assignment.getId());
            byte[] scanned =
                    body instanceof EventSubmit.Handover h
                            ? HexFormat.of().parseHex(h.badgeUid())
                            : null;
            Long badge =
                    scanned == null
                            ? null
                            : events.badgeAt(scanned, body.occurredAt())
                                    .map(BadgeAssignment::getId)
                                    .orElse(null);
            values.put("scanned_badge_uid", scanned);
            values.put("badge_assignment_id", badge);
            values.put("unmatched_badge_uid", badge == null ? scanned : null);
            if (body instanceof EventSubmit.Telemetry t) measurement = t.measurement();
        }
        update(match, values);
        UUID id = uuid(before, "id");
        if (measurement == null)
            db.sql("delete from event_measurements where event_id=?").param(id).update();
        else {
            com.nure.rehabequipment.events.mapper.MeasurementMapper.validate(measurement);
            db.sql(
                            """
            insert into event_measurements(event_id,charge_percent,on_base,charging_detected,battery_voltage_mv,buffered_event_count,charging_current_ma)
            values (?,?,?,?,?,?,?) on conflict(event_id) do update set charge_percent=excluded.charge_percent,on_base=excluded.on_base,
                charging_detected=excluded.charging_detected,battery_voltage_mv=excluded.battery_voltage_mv,
                buffered_event_count=excluded.buffered_event_count,charging_current_ma=excluded.charging_current_ma,
                version=event_measurements.version+1
            """)
                    .param(id)
                    .param(measurement.chargePercent())
                    .param(measurement.onBase())
                    .param(measurement.chargingDetected())
                    .param(measurement.batteryVoltageMv())
                    .param(measurement.bufferedEventCount())
                    .param(measurement.chargingCurrentMa())
                    .update();
        }
    }

    private void collectEquipment(CorrectionTarget target, JsonNode row, Map<Long, Instant> items) {
        switch (target) {
            case Event, Decision, Measurement -> {
                UUID event = uuid(row, target == CorrectionTarget.Event ? "id" : "event_id");
                db.sql(
                                """
                    select coalesce(a.equipment_item_id,e.staff_equipment_id),e.occurred_at from equipment_events e
                    left join iot_module_assignments a on a.id=e.iot_module_assignment_id where e.id=?
                        and e.event_type<>'ble_diagnostic'
                    """)
                        .param(event)
                        .query((rs, n) -> Map.entry(rs.getLong(1), rs.getTimestamp(2).toInstant()))
                        .optional()
                        .ifPresent(
                                affected ->
                                        affected(items, affected.getKey(), affected.getValue()));
            }
            case Threshold, ModuleAssignment ->
                    affected(
                            items,
                            row.get("equipment_item_id").asLong(),
                            instant(
                                    row,
                                    target == CorrectionTarget.Threshold
                                            ? "effective_from"
                                            : "assigned_at"));
            case Reservation, Inspection -> {
                Instant first = instant(row, "created_at");
                if (row.get("history").isArray()) {
                    for (var snapshot : row.get("history")) {
                        var effective = instant(snapshot, "effective_at");
                        if (effective.isBefore(first)) first = effective;
                    }
                }
                affected(items, row.get("equipment_item_id").asLong(), first);
            }
            case Defect -> affected(items, row.get("equipment_item_id").asLong(), instant(row, "reported_at"));
            case Repair, RepairChange -> {
                var query = target == CorrectionTarget.Repair
                        ? db.sql("select equipment_item_id,reported_at from defect_reports where id=?")
                                .param(uuid(row, "defect_report_id"))
                        : db.sql("""
                                select d.equipment_item_id,d.reported_at from defect_reports d
                                join repair_requests r on r.defect_report_id=d.id where r.id=?
                                """).param(row.get("repair_request_id").asLong());
                query.query((rs, n) -> Map.entry(rs.getLong(1), rs.getTimestamp(2).toInstant()))
                        .optional().ifPresent(p -> affected(items, p.getKey(), p.getValue()));
            }
            default -> {}
        }
    }

    private static void affected(Map<Long, Instant> items, long item, Instant from) {
        items.merge(item, from, (a, b) -> a.isBefore(b) ? a : b);
    }

    private void maintainDerived(
            CorrectionTarget t, JsonNode before, JsonNode after, Map<Long, Instant> items) {
        switch (t) {
            case BadgeAssignment -> {
                rebindBadge(before);
                if (after != null && !before.get("badge_uid").equals(after.get("badge_uid")))
                    rebindBadge(after);
            }
            case ModuleAssignment -> {
                replay.rebind(before.get("iot_module_id").asLong(), null);
                if (after != null
                        && !before.get("iot_module_id").equals(after.get("iot_module_id")))
                    replay.rebind(after.get("iot_module_id").asLong(), null);
            }
            case Photo -> touchReport(uuid(before, "defect_report_id"));
            case RepairChange -> {
                long repair = before.get("repair_request_id").asLong();
                db.sql(
                                "update repair_requests set updated_at=clock_timestamp(),version=version+1 where id=?")
                        .param(repair)
                        .update();
                UUID report =
                        db.sql("select defect_report_id from repair_requests where id=?")
                                .param(repair)
                                .query(UUID.class)
                                .single();
                verifyRepairs(report);
                touchReport(report);
            }
            case Repair -> verifyRepairs(uuid(before, "defect_report_id"));
            case Decision, Measurement, Event -> {
                if (t != CorrectionTarget.Event || after != null) {
                    var id = uuid(before, t == CorrectionTarget.Event ? "id" : "event_id");
                    if (t != CorrectionTarget.Event)
                        db.sql(
                                        "update equipment_events set version=version+1,updated_at=clock_timestamp() where id=?")
                                .param(id)
                                .update();
                    checkDiagnostic(id);
                }
            }
            default -> {}
        }
        items.forEach(replay::replay);
    }

    private void touchReport(UUID id) {
        db.sql("update defect_reports set updated_at=clock_timestamp(),version=version+1 where id=?")
                .param(id).update();
    }

    private void rebindBadge(JsonNode row) {
        String pgHex = row.get("badge_uid").asString();
        replay.rebind(null, HexFormat.of().parseHex(pgHex.substring(2)));
    }

    private void checkDiagnostic(UUID id) {
        db.sql(
                        """
            select exists(select 1 from event_measurements m where m.event_id=e.id) measured,d.outcome::text,d.rejection_code,
                manual.rejection_code
            from equipment_events e left join lateral(select outcome,rejection_code from event_decisions where event_id=e.id order by decision_no desc limit 1) d on true
            left join event_decisions manual on manual.event_id=e.id and manual.override_policy
            where e.id=? and e.event_type='ble_diagnostic'
            """)
                .param(id)
                .query(
                        (rs, n) ->
                                new String[] {
                                    rs.getBoolean(1) ? null : "measurement_missing",
                                    rs.getString(2),
                                    rs.getString(3),
                                    rs.getString(4)
                                })
                .optional()
                .ifPresent(
                        d -> {
                            String reason = d[3] == null ? d[0] : d[3];
                            String outcome = reason == null ? "accepted" : "rejected";
                            if (!outcome.equals(d[1]) || !Objects.equals(reason, d[2]))
                                replay.append(id, outcome, reason);
                        });
    }

    private void verifyRepairs(UUID report) {
        RepairStatus previous = RepairStatus.rejected;
        for (var id :
                db.sql(
                                "select id from repair_requests where defect_report_id=? order by created_at,id")
                        .param(report)
                        .query(Long.class)
                        .list()) {
            if (previous != RepairStatus.rejected)
                throw ApiException.conflict(
                        "repair_attempt_exists",
                        "A later repair attempt requires an earlier rejection.");
            previous = RepairStatus.draft;
            for (var change :
                    db.sql(
                                    "select new_status::text,new_draft_text from repair_changes where repair_request_id=? order by revision_no")
                            .param(id)
                            .query((rs, n) -> new String[] {rs.getString(1), rs.getString(2)})
                            .list()) {
                var to = change[0] == null ? null : RepairStatus.valueOf(change[0]);
                MaintenanceService.transition(previous, to, change[1]);
                if (to != null) previous = to;
            }
        }
    }
}
