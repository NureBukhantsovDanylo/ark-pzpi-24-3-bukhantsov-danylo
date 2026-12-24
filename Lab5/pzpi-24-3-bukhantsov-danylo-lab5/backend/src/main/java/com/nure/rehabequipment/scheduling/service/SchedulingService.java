package com.nure.rehabequipment.scheduling.service;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.admin.service.SystemSettingsService;
import com.nure.rehabequipment.events.service.ReplayService;
import com.nure.rehabequipment.events.service.OperationalReadiness;
import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.scheduling.dto.SchedulingDtos.*;
import com.nure.rehabequipment.scheduling.entity.*;
import com.nure.rehabequipment.shared.*;

import jakarta.persistence.EntityManager;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@Transactional
public class SchedulingService {
    private final EntityManager em;
    private final Locks locks;
    private final ReplayService replay;
    private final Clock clock;
    private final JdbcClient db;
    private final OperationalReadiness operational;
    private final SystemSettingsService settings;

    public SchedulingService(
            EntityManager em, Locks locks, ReplayService replay, Clock clock, JdbcClient db,
            OperationalReadiness operational,
            SystemSettingsService settings) {
        this.em = em;
        this.locks = locks;
        this.replay = replay;
        this.clock = clock;
        this.db = db;
        this.operational = operational;
        this.settings = settings;
    }

    public void commission(EquipmentItem item) {
        pending(item, Times.micro(clock.instant()));
    }

    private Inspection pending(EquipmentItem item, Instant due) {
        var i = new Inspection();
        i.setEquipmentItem(item);
        i.setDueAt(due);
        em.persist(i);
        return i;
    }

    public void threshold(long equipment, ThresholdCreate body) {
        People.require("inventory.manage");
        locks.topology(false);
        locks.item(equipment);
        var threshold = new ChargeThreshold();
        threshold.setId(new ChargeThresholdId(equipment, body.effectiveFrom()));
        threshold.setEquipmentItem(locks.require(EquipmentItem.class, equipment));
        threshold.setMinimumPercent(body.minimumPercent().shortValue());
        em.persist(threshold);
        em.flush();
        replay.replay(equipment, body.effectiveFrom());
    }

    public long createReservation(ReservationCreate body) {
        var actor = People.require("booking.manage");
        period(body.startsAt(), body.endsAt());
        locks.topology(false);
        locks.item(body.equipmentItemId());
        var item = locks.require(EquipmentItem.class, body.equipmentItemId());
        if (item.getRetiredAt() != null)
            throw ApiException.conflict("item_retired", "The equipment has been retired.");
        operational.requireBookable(item.getId(), clock.instant());
        var r = new Reservation();
        r.setEquipmentItem(item);
        r.setStaffAccount(locks.require(StaffAccount.class, actor.id()));
        r.setStartsAt(body.startsAt());
        r.setEndsAt(body.endsAt());
        em.persist(r);
        em.flush();
        replay.replay(item.getId(), r.getCreatedAt());
        return r.getId();
    }

    public void reservation(long id, String tag, ReservationPeriod period) {
        var actor = People.require("booking.manage");
        locks.topology(false);
        var r = locks.require(Reservation.class, id);
        locks.item(r.getEquipmentItem().getId());
        em.refresh(r, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        actor.own(r.getStaffAccount().getId());
        Preconditions.match(tag, r.getVersion());
        Instant now = Times.micro(clock.instant());
        if (period == null) {
            if (r.getCancelledAt() == null) r.setCancelledAt(now);
        } else {
            if (r.getCancelledAt() != null)
                throw ApiException.conflict(
                        "reservation_cancelled", "The reservation was cancelled.");
            period(period.startsAt(), period.endsAt());
            if (r.getEquipmentItem().getRetiredAt() != null)
                throw ApiException.conflict("item_retired", "The equipment has been retired.");
            operational.requireBookable(r.getEquipmentItem().getId(), now);
            r.setStartsAt(period.startsAt());
            r.setEndsAt(period.endsAt());
        }
        em.flush();
        replay.replay(r.getEquipmentItem().getId(), now);
    }

    public static void period(Instant start, Instant end) {
        if (!end.isAfter(start)) throw ApiException.bad("endsAt must follow startsAt.");
    }

    public long schedule(InspectionCreate body) {
        People.require("maintenance.manage");
        locks.topology(false);
        locks.item(body.equipmentItemId());
        var i = pending(locks.require(EquipmentItem.class, body.equipmentItemId()), body.dueAt());
        em.flush();
        replay.replay(body.equipmentItemId(), i.getCreatedAt());
        return i.getId();
    }

    @Transactional(readOnly = true)
    public List<DueInspectionView> dueInspections() {
        People.require("maintenance.manage");
        Instant now = clock.instant();
        return db.sql("""
                select i.id,i.equipment_item_id,i.due_at from inspections i
                join equipment_items e on e.id=i.equipment_item_id
                where i.completed_at is null and e.retired_at is null and i.due_at<=?
                order by i.due_at,i.id
                """).param(Times.sql(now.plus(settings.inspectionUpcomingDays(), ChronoUnit.DAYS)))
                .query((rs, n) -> {
                    Instant due = rs.getTimestamp(3).toInstant();
                    return new DueInspectionView(rs.getLong(1), rs.getLong(2), due,
                            due.isAfter(now) ? InspectionUrgency.UPCOMING : InspectionUrgency.OVERDUE);
                }).list();
    }

    public void inspection(long id, String tag, InspectionDue due) {
        var actor = People.require("maintenance.manage");
        locks.topology(false);
        var i = locks.require(Inspection.class, id);
        var item = i.getEquipmentItem();
        locks.item(item.getId());
        em.refresh(i, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (due != null) Preconditions.match(tag, i.getVersion());
        if (i.getCompletedAt() != null) {
            if (due == null) return;
            throw ApiException.conflict("inspection_completed", "The inspection is complete.");
        }
        var now = Times.micro(clock.instant());
        if (due != null) i.setDueAt(due.dueAt());
        else {
            db.sql("select set_config('rehab.schedule_effective_at',?,true)")
                    .param(now.toString())
                    .query(String.class)
                    .single();
            i.setCompletedAt(now);
            i.setCompletedByStaff(locks.require(StaffAccount.class, actor.id()));
            em.flush();
            pending(item, now.plus(item.getInspectionIntervalDays(), ChronoUnit.DAYS));
        }
        em.flush();
        replay.replay(item.getId(), now);
    }
}
