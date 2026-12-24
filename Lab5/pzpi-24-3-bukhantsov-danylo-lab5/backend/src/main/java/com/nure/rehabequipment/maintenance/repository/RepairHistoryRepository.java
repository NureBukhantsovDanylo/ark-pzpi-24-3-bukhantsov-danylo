package com.nure.rehabequipment.maintenance.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
public class RepairHistoryRepository {
    private final JdbcClient db;

    public RepairHistoryRepository(JdbcClient db) {
        this.db = db;
    }

    public List<String> latestHandovers(long item) {
        return db.sql("""
                select checked_out_at || ' (return ' || coalesce(returned_at::text,'pending') || ')'
                from equipment_usage_intervals where equipment_item_id=? order by checked_out_at desc limit 5
                """).param(item).query(String.class).list();
    }

    public String latestTelemetry(long item) {
        return db.sql("""
                select e.occurred_at, m.charge_percent, m.on_base, m.charging_detected,
                       m.battery_voltage_mv, m.charging_current_ma
                from equipment_events e
                join event_measurements m on m.event_id = e.id
                left join iot_module_assignments a on a.id = e.iot_module_assignment_id
                join lateral (
                    select outcome from event_decisions d where d.event_id = e.id
                    order by decision_no desc limit 1
                ) d on d.outcome = 'accepted'
                where coalesce(a.equipment_item_id, e.staff_equipment_id) = ?
                  and e.event_type = 'telemetry'
                order by e.occurred_at desc, e.received_at desc, e.id desc
                limit 1
                """)
                .param(item)
                .query(
                        (rs, n) -> {
                            var parts = new ArrayList<String>();
                            parts.add(rs.getTimestamp(1).toInstant().toString());
                            parts.add("charge " + rs.getInt(2) + "%");
                            parts.add(rs.getBoolean(3) ? "on base" : "off base");
                            Boolean charging = rs.getObject(4, Boolean.class);
                            if (charging != null) parts.add(charging ? "charging" : "not charging");
                            Integer voltageMv = rs.getObject(5, Integer.class);
                            if (voltageMv != null) parts.add(voltageMv + " mV");
                            Integer currentMa = rs.getObject(6, Integer.class);
                            if (currentMa != null) parts.add(currentMa + " mA");
                            return String.join(", ", parts);
                        })
                .optional()
                .orElse(null);
    }

    public List<String> previousDefects(long item, UUID currentReport) {
        return db.sql("""
                select p.reported_at || ' (' || case when p.closed_at is null then 'open' else 'resolved' end
                    || '): ' || left(d.description,300)
                from defect_readiness_periods p join defect_reports d on d.id=p.id
                where p.equipment_item_id=? and p.id<>?
                order by p.reported_at desc,p.id limit 5
                """).param(item).param(currentReport).query(String.class).list();
    }

    public List<String> previousRepairs(long item, UUID currentReport) {
        return db.sql("""
                select r.created_at || ' (' || coalesce(c.new_status::text,'draft') || '): '
                    || left(coalesce(t.new_draft_text,r.generated_text),300)
                from repair_requests r join defect_reports d on d.id=r.defect_report_id
                left join lateral (select new_status from repair_changes where repair_request_id=r.id
                    and new_status is not null order by revision_no desc limit 1) c on true
                left join lateral (select new_draft_text from repair_changes where repair_request_id=r.id
                    and new_draft_text is not null order by revision_no desc limit 1) t on true
                where d.equipment_item_id=? and d.id<>? order by r.created_at desc,r.id desc limit 5
                """).param(item).param(currentReport).query(String.class).list();
    }

    public List<String> staffIdentifiers() {
        return db.sql("""
                select display_name from staff_accounts
                union
                select username from staff_accounts
                """).query(String.class).list();
    }
}
