package com.nure.rehabequipment.admin.service;

import com.nure.rehabequipment.admin.dto.AdminDtos.ActivitySummaryView;
import com.nure.rehabequipment.shared.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;

@Service
public class ActivityMonitoringService {
    private final JdbcClient db;
    private final Clock clock;

    public ActivityMonitoringService(JdbcClient db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ActivitySummaryView summary(Instant from, Instant to) {
        People.require("access.manage");
        Instant now = Times.micro(clock.instant());
        Instant windowTo = to == null ? now : Times.micro(to);
        Instant windowFrom = from == null ? windowTo.minus(Duration.ofHours(24)) : Times.micro(from);
        if (!windowTo.isAfter(windowFrom))
            throw ApiException.bad("The end of a time window must follow its beginning.");
        return db.sql(
                        """
                select
                    (select count(*) from staff_accounts where deactivated_at is null),
                    (select count(distinct s.id)
                     from auth_sessions s
                     join auth_tokens t on t.session_id = s.id
                     where s.revoked_at is null and t.refresh_until > :now),
                    (select count(*) from equipment_items where retired_at is null),
                    (select count(*) from equipment_usage_intervals where returned_at is null),
                    (select count(*) from defect_readiness_periods where closed_at is null),
                    (select count(*) from equipment_events where received_at >= :from and received_at < :to),
                    (select count(*) from rejected_events where rejected_at >= :from and rejected_at < :to),
                    (select count(*) from defect_reports where reported_at >= :from and reported_at < :to),
                    (select count(*) from audit_logs where occurred_at >= :from and occurred_at < :to)
                """)
                .param("now", Times.sql(now))
                .param("from", Times.sql(windowFrom))
                .param("to", Times.sql(windowTo))
                .query(
                        (rs, n) ->
                                new ActivitySummaryView(
                                        windowFrom,
                                        windowTo,
                                        now,
                                        rs.getLong(1),
                                        rs.getLong(2),
                                        rs.getLong(3),
                                        rs.getLong(4),
                                        rs.getLong(5),
                                        rs.getLong(6),
                                        rs.getLong(7),
                                        rs.getLong(8),
                                        rs.getLong(9)))
                .single();
    }
}
