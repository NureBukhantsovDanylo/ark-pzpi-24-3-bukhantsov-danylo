package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.dto.ReportDtos.*;
import com.nure.rehabequipment.shared.Times;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class ReportingRepository {
    private final JdbcClient db;

    public ReportingRepository(JdbcClient db) {
        this.db = db;
    }

    public List<DowntimeView> downtime(Instant from, Instant to, Long equipment) {
        return db.sql("""
                with history as (
                    select equipment_item_id, effective_at,
                        lead(effective_at) over (partition by record_id order by effective_at,version) superseded_at,
                        (facts->>'due_at')::timestamptz due_at,
                        (facts->>'completed_at')::timestamptz completed_at
                    from scheduling_history where kind='inspections'
                        and (:item::bigint is null or equipment_item_id=:item)
                ), periods as (
                    select equipment_item_id, greatest(reported_at,:start) starts,
                        least(coalesce(closed_at,:end),:end) ends
                    from defect_readiness_periods where (:item::bigint is null or equipment_item_id=:item)
                    union all
                    select equipment_item_id, greatest(due_at,effective_at,:start),
                        least(coalesce(completed_at,:end),coalesce(superseded_at,:end),:end)
                    from history
                ), merged as (
                    select equipment_item_id, range_agg(tstzrange(starts,ends,'[)')) periods
                    from periods where starts<ends group by equipment_item_id
                )
                select e.id, coalesce((select sum(extract(epoch from upper(p)-lower(p))) from unnest(m.periods) p),0)
                from equipment_items e left join merged m on m.equipment_item_id=e.id
                where (:item::bigint is null or e.id=:item) order by e.id
                """).param("start", Times.sql(from)).param("end", Times.sql(to))
                .param("item", equipment, java.sql.Types.BIGINT)
                .query((rs, n) -> new DowntimeView(rs.getLong(1), rs.getBigDecimal(2))).list();
    }

    public List<UsageView> usage(Instant from, Instant to, Long equipment, int offset, int limit) {
        return db.sql("""
                select checkout_event_id,equipment_item_id,staff_account_id,checked_out_at,returned_at,
                    extract(epoch from least(coalesce(returned_at,:end),:end)-greatest(checked_out_at,:start))
                from equipment_usage_intervals
                where :end>:start and checked_out_at<:end and (returned_at is null or returned_at>:start)
                    and (:item::bigint is null or equipment_item_id=:item)
                order by checked_out_at desc,checkout_event_id limit :limit offset :offset
                """).param("start", Times.sql(from)).param("end", Times.sql(to))
                .param("item", equipment, java.sql.Types.BIGINT).param("limit", limit).param("offset", offset)
                .query((rs, n) -> new UsageView(rs.getObject(1, UUID.class), rs.getLong(2), rs.getLong(3),
                        rs.getTimestamp(4).toInstant(),
                        rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(),
                        rs.getBigDecimal(6))).list();
    }
}
