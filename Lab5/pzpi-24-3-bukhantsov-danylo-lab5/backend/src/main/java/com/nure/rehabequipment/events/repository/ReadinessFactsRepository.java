package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.service.HandoverPolicy.Facts;
import com.nure.rehabequipment.shared.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.*;

@Repository
public class ReadinessFactsRepository {
    private final JdbcClient db;

    public ReadinessFactsRepository(JdbcClient db) {
        this.db = db;
    }

    public Facts at(long equipment, long staff, Instant instant) {
        return db.sql(
                        """
            with snapshots as (
                select distinct on(kind,record_id) kind,facts from scheduling_history
                where equipment_item_id=:item and effective_at<=:at
                order by kind,record_id,effective_at desc,version desc
            ), inspections_at as (
                select (facts->>'completed_at')::timestamptz completed,(facts->>'due_at')::timestamptz due
                from snapshots where kind='inspections'
            )
            select i.created_at <= :at and (i.retired_at is null or i.retired_at>:at),
                exists(select 1 from staff_accounts s where s.id=:staff and s.created_at<=:at and (s.deactivated_at is null or s.deactivated_at>:at)),
                exists(select 1 from snapshots where kind='reservations' and (facts->>'staff_account_id')::bigint<>:staff
                    and tstzrange((facts->>'starts_at')::timestamptz,(facts->>'ends_at')::timestamptz,'[)') @> :at
                    and ((facts->>'cancelled_at') is null or (facts->>'cancelled_at')::timestamptz>:at)),
                exists(select 1 from inspections_at where completed<=:at),
                (select min(due) from inspections_at where completed is null or completed>:at),
                (select minimum_percent from charge_thresholds where equipment_item_id=:item and effective_from<=:at order by effective_from desc limit 1),
                (select extract(epoch from telemetry_max_age)::bigint from checkout_policies where effective_from<=:at order by effective_from desc limit 1),
                exists(select 1 from snapshots where kind='reservations'
                    and tstzrange((facts->>'starts_at')::timestamptz,(facts->>'ends_at')::timestamptz,'[)') @> :at
                    and ((facts->>'cancelled_at') is null or (facts->>'cancelled_at')::timestamptz>:at)),
                exists(select 1 from defect_readiness_periods d where d.equipment_item_id=:item
                    and d.reported_at<=:at and (d.closed_at is null or d.closed_at>:at))
            from equipment_items i where i.id=:item
            """)
                .param("item", equipment)
                .param("staff", staff)
                .param("at", Times.sql(instant))
                .query(
                        (rs, n) ->
                                new Facts(
                                        rs.getBoolean(1),
                                        rs.getBoolean(2),
                                        rs.getBoolean(3),
                                        rs.getBoolean(4),
                                        rs.getTimestamp(5) == null
                                                ? null
                                                : rs.getTimestamp(5).toInstant(),
                                        rs.getObject(6, Integer.class),
                                        Duration.ofSeconds(rs.getLong(7)),
                                        rs.getBoolean(8),
                                        rs.getBoolean(9)))
                .optional()
                .orElseThrow(ApiException::missing);
    }

    public java.util.List<Long> activeItems() {
        return db.sql("select id from equipment_items where retired_at is null order by id")
                .query(Long.class).list();
    }
}
