package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.repository.EventStreamRepository;
import com.nure.rehabequipment.events.repository.ReadinessFactsRepository;
import com.nure.rehabequipment.events.service.HandoverPolicy.Charge;
import com.nure.rehabequipment.scheduling.dto.SchedulingDtos.ReadinessView;
import com.nure.rehabequipment.shared.*;

import io.micrometer.core.instrument.MeterRegistry;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@Transactional
public class ReplayService {
    private final JdbcClient db;
    private final ReadinessFactsRepository facts;
    private final Locks locks;
    private final Clock clock;
    private final MeterRegistry meters;
    private final EventStreamRepository stream;

    public ReplayService(
            JdbcClient db,
            ReadinessFactsRepository facts,
            Locks locks,
            Clock clock,
            MeterRegistry meters,
            EventStreamRepository stream) {
        this.db = db;
        this.facts = facts;
        this.locks = locks;
        this.clock = clock;
        this.meters = meters;
        this.stream = stream;
    }

    public void replay(long equipment, Instant from) {
        locks.item(equipment);
        meters.timer("rehab.replay.duration").record(() -> evaluate(equipment, from));
    }

    private void evaluate(long equipment, Instant from) {
        var initial =
                from == null
                        ? new EventStreamRepository.State(null, null, null)
                        : stream.stateAt(equipment, from, false);
        Long holder = initial.holder();
        Charge charge = initial.charge();
        Boolean onBase = initial.onBase();
        for (var e : stream.since(equipment, from)) {
            List<String> gates = List.of();
            if (e.type() == EquipmentEventType.checkout && e.staff() != null)
                gates = checkoutReasons(facts.at(equipment, e.staff(), e.at()), e.at(), holder, charge, onBase);
            String reason =
                    HandoverPolicy.decide(e.type(), e.staff(), e.badgeActive(), holder, gates);
            if (e.type() == EquipmentEventType.telemetry && e.charge() == null)
                reason = "measurement_missing";
            if (e.manualRejection() != null) reason = e.manualRejection();
            String outcome = reason == null ? "accepted" : "rejected";
            if (!outcome.equals(e.outcome()) || !Objects.equals(reason, e.reason()))
                append(
                        e.id(),
                        outcome,
                        reason,
                        e.manualRejection() != null ? "administrative_rejection" : reason);
            if (reason != null) continue;
            if (e.onBase() != null) onBase = e.onBase();
            switch (e.type()) {
                case checkout -> holder = e.staff();
                case return_to_stock -> holder = null;
                case telemetry -> charge = new Charge(e.at(), e.charge());
                default -> {}
            }
        }
    }

    public void append(UUID event, String outcome, String reason) {
        append(event, outcome, reason, reason);
    }

    private void append(UUID event, String outcome, String reason, String meterReason) {
        int no =
                db.sql(
                                "update equipment_events set decision_sequence=decision_sequence+1,version=version+1,updated_at=? where id=? returning decision_sequence")
                        .param(Times.sql(clock.instant()))
                        .param(event)
                        .query(Integer.class)
                        .single();
        db.sql(
                        "insert into event_decisions(event_id,decision_no,outcome,rejection_code,decided_at) values (?,?,?::event_outcome,?,?)")
                .param(event)
                .param(no)
                .param(outcome)
                .param(reason)
                .param(Times.sql(clock.instant()))
                .update();
        if (meterReason != null)
            meters.counter("rehab.event.rejections", "reason", meterReason).increment();
        if (reason != null)
            db.sql("""
                    insert into rejected_events(event_id,source,reason,decision_no)
                    select id,case when staff_equipment_id is not null or event_type='ble_diagnostic'
                        then 'staff:'||reported_by_staff_id else 'module:'||source_module_id end, ?, ?
                    from equipment_events where id=?
                    on conflict do nothing
                    """).param(reason).param(no).param(event).update();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReadinessView readiness(long equipment, Instant at) {
        var actor = People.require("inventory.read");
        Instant when = at == null ? Times.micro(clock.instant()) : Times.micro(at);
        var state = stream.stateAt(equipment, when, true);
        Long holder = state.holder();
        Charge charge = state.charge();
        var f = facts.at(equipment, actor.id(), when);
        var reasons = checkoutReasons(f, when, holder, charge, state.onBase());
        var snapshot = OperationalReadiness.snapshot(equipment, when, f, state);
        return new ReadinessView(
                equipment,
                when,
                reasons.isEmpty(),
                reasons,
                f.minimum(),
                charge == null ? null : charge.percent(),
                charge == null ? null : charge.at(),
                f.dueAt(),
                holder,
                snapshot.status(),
                snapshot.onBase(),
                snapshot.charging(),
                snapshot.telemetryFreshness(),
                snapshot.observedAt());
    }

    private static List<String> checkoutReasons(HandoverPolicy.Facts facts, Instant at, Long holder,
            Charge charge, Boolean onBase) {
        var reasons = HandoverPolicy.readiness(facts, at, holder, charge);
        if (!Boolean.FALSE.equals(onBase)) return reasons;
        var withPresence = new ArrayList<>(reasons);
        withPresence.add("off_base");
        return List.copyOf(withPresence);
    }

    public void replayForStaff(long staffId, Instant from) {
        var items =
                db.sql(
                                """
                select distinct coalesce(a.equipment_item_id,e.staff_equipment_id) equipment_item_id
                from equipment_events e
                left join iot_module_assignments a on a.id=e.iot_module_assignment_id
                left join badge_assignments b on b.id=e.badge_assignment_id
                where coalesce(b.staff_account_id,e.reported_by_staff_id)=?
                    and e.event_type='checkout' and e.occurred_at>=? order by equipment_item_id
                """)
                        .param(staffId)
                        .param(Times.sql(from))
                        .query(Long.class)
                        .list();
        items.forEach(item -> replay(item, from));
    }

    // Caller holds the exclusive topology lock. Re-resolve scanned identities after an assignment
    // edit.
    public void rebind(Long module, byte[] badge) {
        record Binding(
                UUID id,
                long oldItem,
                Long newItem,
                Long assignment,
                Long badgeId,
                byte[] scanned,
                Instant at) {}
        String predicate =
                module != null ? "e.source_module_id=:source" : "e.scanned_badge_uid=:source";
        var changes =
                db.sql(
                                """
            select e.id,old.equipment_item_id,ma.equipment_item_id,ma.id,ba.id,e.scanned_badge_uid,e.occurred_at
            from equipment_events e join iot_module_assignments old on old.id=e.iot_module_assignment_id
            left join iot_module_assignments ma on ma.iot_module_id=e.source_module_id
                and tstzrange(ma.assigned_at,ma.unassigned_at,'[)') @> e.occurred_at
            left join badge_assignments ba on ba.badge_uid=e.scanned_badge_uid
                and tstzrange(ba.assigned_at,ba.unassigned_at,'[)') @> e.occurred_at
            where """
                                        + " "
                                        + predicate)
                        .param("source", module != null ? module : badge)
                        .query(
                                (r, i) ->
                                        new Binding(
                                                r.getObject(1, UUID.class),
                                                r.getLong(2),
                                                r.getObject(3, Long.class),
                                                r.getObject(4, Long.class),
                                                r.getObject(5, Long.class),
                                                r.getBytes(6),
                                                r.getTimestamp(7).toInstant()))
                        .list();
        var affected = new TreeMap<Long, Instant>();
        for (var c : changes) {
            if (c.assignment() == null)
                throw ApiException.conflict(
                        "module_assignment_missing",
                        "An existing hardware event would lose its historical assignment.");
            affected.merge(c.oldItem(), c.at(), ReplayService::earlier);
            affected.merge(c.newItem(), c.at(), ReplayService::earlier);
        }
        affected.keySet().forEach(locks::item);
        for (var c : changes)
            db.sql(
                            """
            update equipment_events set iot_module_assignment_id=:assignment,badge_assignment_id=:badge,
                unmatched_badge_uid=:unmatched,version=version+1,updated_at=clock_timestamp()
            where id=:id and (iot_module_assignment_id is distinct from :assignment or badge_assignment_id is distinct from :badge)
            """)
                    .param("assignment", c.assignment())
                    .param("badge", c.badgeId(), java.sql.Types.BIGINT)
                    .param(
                            "unmatched",
                            c.badgeId() == null ? c.scanned() : null,
                            java.sql.Types.BINARY)
                    .param("id", c.id())
                    .update();
        affected.forEach(this::replay);
    }

    private static Instant earlier(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
