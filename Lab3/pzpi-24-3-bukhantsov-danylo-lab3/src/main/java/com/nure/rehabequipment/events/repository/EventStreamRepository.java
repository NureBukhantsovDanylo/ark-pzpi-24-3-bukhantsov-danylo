package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.entity.EquipmentEventType;
import com.nure.rehabequipment.events.service.HandoverPolicy.Charge;
import com.nure.rehabequipment.shared.Times;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.*;

@Repository
public class EventStreamRepository {
    public record Entry(
            UUID id,
            EquipmentEventType type,
            Instant at,
            Long staff,
            boolean badgeActive,
            Integer charge,
            Boolean onBase,
            String outcome,
            String reason,
            String manualRejection) {}

    public record Presence(Instant at, boolean onBase, boolean charging) {}

    public record State(Long holder, Charge charge, Presence presence) {
        public Boolean onBase() {
            return presence == null ? null : presence.onBase();
        }
    }

    private final JdbcClient db;

    public EventStreamRepository(JdbcClient db) {
        this.db = db;
    }

    public List<Entry> since(long item, Instant from) {
        String bound = from == null ? "" : " and e.occurred_at>=:from";
        Map<String, ?> args =
                from == null ? Map.of("item", item) : Map.of("item", item, "from", Times.sql(from));
        return db.sql(
                        """
                select e.id,e.event_type,e.occurred_at,coalesce(b.staff_account_id,e.reported_by_staff_id),
                  badge.retired_at is null or badge.retired_at>e.occurred_at,
                  m.charge_percent,
                  case e.event_type when 'dock_arrival' then true when 'charging_started' then true
                    when 'dock_departure' then false when 'unauthorized_movement' then false
                    else m.on_base end as on_base,
                  d.outcome,d.rejection_code,manual.rejection_code
                from equipment_events e left join iot_module_assignments a on a.id=e.iot_module_assignment_id
                left join badge_assignments b on b.id=e.badge_assignment_id
                left join nfc_badges badge on badge.uid=b.badge_uid
                left join event_measurements m on m.event_id=e.id
                left join lateral (select outcome,rejection_code from event_decisions where event_id=e.id
                    order by decision_no desc limit 1) d on true
                left join event_decisions manual on manual.event_id=e.id and manual.override_policy
                where coalesce(a.equipment_item_id,e.staff_equipment_id)=:item
                """
                                + bound
                                + " order by e.occurred_at,e.received_at,e.id")
                .params(args)
                .query(
                        (r, i) ->
                                new Entry(
                                        r.getObject(1, UUID.class),
                                        EquipmentEventType.valueOf(r.getString(2)),
                                        r.getTimestamp(3).toInstant(),
                                        r.getObject(4, Long.class),
                                        r.getBoolean(5),
                                        r.getObject(6, Integer.class),
                                        r.getObject(7, Boolean.class),
                                        r.getString(8),
                                        r.getString(9),
                                        r.getString(10)))
                .list();
    }

    public State stateAt(long item, Instant at, boolean inclusive) {
        String comparator = inclusive ? "<=" : "<";
        return db.sql(
                        """
                with accepted as not materialized (
                    select e.* from equipment_events e left join iot_module_assignments a on a.id=e.iot_module_assignment_id
                    join lateral(select outcome from event_decisions where event_id=e.id order by decision_no desc limit 1) d
                      on d.outcome='accepted'
                    where coalesce(a.equipment_item_id,e.staff_equipment_id)=:item and e.occurred_at %s :at
                )
                select handover.holder,telemetry.occurred_at,telemetry.charge_percent,
                    presence.occurred_at,presence.on_base,
                    presence.on_base and (
                        coalesce(presence.charging_detected,false) or coalesce(presence.charging_current_ma>0,false)
                        or presence.event_type='charging_started'
                        or coalesce(presence.battery_voltage_mv>previous.battery_voltage_mv,false))
                from (select 1) anchor
                left join lateral (
                    select case when e.event_type='checkout' then coalesce(b.staff_account_id,e.reported_by_staff_id) end holder
                    from accepted e left join badge_assignments b on b.id=e.badge_assignment_id
                    where e.event_type in ('checkout','return_to_stock')
                    order by e.occurred_at desc,e.received_at desc,e.id desc limit 1
                ) handover on true
                left join lateral (
                    select e.occurred_at,m.charge_percent from accepted e join event_measurements m on m.event_id=e.id
                    where e.event_type='telemetry' order by e.occurred_at desc,e.received_at desc,e.id desc limit 1
                ) telemetry on true
                left join lateral (
                    select e.id,e.event_type,e.occurred_at,e.received_at,
                        case e.event_type when 'telemetry' then m.on_base
                            when 'dock_arrival' then true when 'charging_started' then true else false end on_base,
                        m.charging_detected,m.charging_current_ma,m.battery_voltage_mv
                    from accepted e left join event_measurements m on m.event_id=e.id
                    where e.event_type in ('telemetry','dock_arrival','dock_departure','charging_started','unauthorized_movement')
                    order by e.occurred_at desc,e.received_at desc,e.id desc limit 1
                ) presence on true
                left join lateral (
                    select case when m.on_base then m.battery_voltage_mv end as battery_voltage_mv
                    from accepted e left join event_measurements m on m.event_id=e.id
                    where e.event_type in ('telemetry','dock_arrival','dock_departure','unauthorized_movement')
                      and (e.occurred_at,e.received_at,e.id)<(presence.occurred_at,presence.received_at,presence.id)
                      and e.occurred_at>=presence.occurred_at-interval '5 minutes'
                    order by e.occurred_at desc,e.received_at desc,e.id desc limit 1
                ) previous on presence.event_type='telemetry'
                """
                                .formatted(comparator))
                .param("item", item)
                .param("at", Times.sql(at))
                .query(
                        (rs, n) -> {
                            var received = rs.getTimestamp(2);
                            var charge =
                                    received == null
                                            ? null
                                            : new Charge(received.toInstant(), rs.getInt(3));
                            var observed = rs.getTimestamp(4);
                            return new State(rs.getObject(1, Long.class), charge, observed == null
                                    ? null
                                    : new Presence(observed.toInstant(), rs.getBoolean(5), rs.getBoolean(6)));
                        })
                .single();
    }
}
