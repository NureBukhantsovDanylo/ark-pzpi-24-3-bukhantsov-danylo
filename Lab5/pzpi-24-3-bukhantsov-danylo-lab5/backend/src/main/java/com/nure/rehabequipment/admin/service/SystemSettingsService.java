package com.nure.rehabequipment.admin.service;

import com.nure.rehabequipment.admin.dto.AdminDtos.*;
import com.nure.rehabequipment.events.service.ReplayService;
import com.nure.rehabequipment.shared.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.LinkedHashMap;

@Service
public class SystemSettingsService implements ApplicationRunner {
    private final JdbcClient db;
    private final Locks locks;
    private final ReplayService replay;
    private final AuditLogService audit;
    private final Clock clock;
    private final int defaultUpcomingDays;
    private final long defaultMaxFutureSkewSeconds;
    private final boolean defaultReadinessCacheEnabled;
    private final int defaultAuthRateLimitPerMinute;

    public SystemSettingsService(
            JdbcClient db,
            Locks locks,
            ReplayService replay,
            AuditLogService audit,
            Clock clock,
            @Value("${rehab.inspections.upcoming-days}") int defaultUpcomingDays,
            @Value("${rehab.events.max-future-skew}") Duration defaultMaxFutureSkew,
            @Value("${rehab.readiness.cache-enabled}") boolean defaultReadinessCacheEnabled,
            @Value("${rehab.auth.rate-limit-per-minute:30}") int defaultAuthRateLimitPerMinute) {
        this.db = db;
        this.locks = locks;
        this.replay = replay;
        this.audit = audit;
        this.clock = clock;
        this.defaultUpcomingDays = defaultUpcomingDays;
        this.defaultMaxFutureSkewSeconds = defaultMaxFutureSkew.toSeconds();
        this.defaultReadinessCacheEnabled = defaultReadinessCacheEnabled;
        this.defaultAuthRateLimitPerMinute = defaultAuthRateLimitPerMinute;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedIfAbsent();
    }

    private void seedIfAbsent() {
        db.sql(
                        """
                insert into system_settings(
                    id, inspection_upcoming_days, max_future_skew_seconds,
                    readiness_cache_enabled, auth_rate_limit_per_minute, updated_at, version)
                values (1, ?, ?, ?, ?, ?, 0)
                on conflict (id) do nothing
                """)
                .param(defaultUpcomingDays)
                .param(defaultMaxFutureSkewSeconds)
                .param(defaultReadinessCacheEnabled)
                .param(defaultAuthRateLimitPerMinute)
                .param(Times.sql(Times.micro(clock.instant())))
                .update();
    }

    @Transactional(readOnly = true)
    public SystemSettingsView current() {
        return db.sql(
                        """
                select inspection_upcoming_days, max_future_skew_seconds, readiness_cache_enabled,
                       auth_rate_limit_per_minute, updated_by_staff_id, updated_at, version
                from system_settings where id = 1
                """)
                .query(
                        (rs, n) ->
                                new SystemSettingsView(
                                        rs.getInt(1),
                                        rs.getLong(2),
                                        rs.getBoolean(3),
                                        rs.getInt(4),
                                        rs.getObject(5, Long.class),
                                        rs.getTimestamp(6).toInstant(),
                                        rs.getLong(7)))
                .optional()
                .orElseGet(
                        () ->
                                new SystemSettingsView(
                                        defaultUpcomingDays,
                                        defaultMaxFutureSkewSeconds,
                                        defaultReadinessCacheEnabled,
                                        defaultAuthRateLimitPerMinute,
                                        null,
                                        Times.micro(clock.instant()),
                                        0L));
    }

    @Transactional(readOnly = true)
    public SystemSettingsView getSettings() {
        People.require("access.manage");
        return current();
    }

    public int inspectionUpcomingDays() {
        return current().inspectionUpcomingDays();
    }

    public Duration maxFutureSkew() {
        return Duration.ofSeconds(current().maxFutureSkewSeconds());
    }

    public boolean readinessCacheEnabled() {
        return current().readinessCacheEnabled();
    }

    public int authRateLimitPerMinute() {
        return current().authRateLimitPerMinute();
    }

    @Transactional
    public SystemSettingsView updateSettings(String tag, SystemSettingsWrite body) {
        var actor = People.require("access.manage");
        seedIfAbsent();
        var before =
                db.sql(
                                """
                select inspection_upcoming_days, max_future_skew_seconds, readiness_cache_enabled,
                       auth_rate_limit_per_minute, updated_by_staff_id, updated_at, version
                from system_settings where id = 1 for update
                """)
                        .query(
                                (rs, n) ->
                                        new SystemSettingsView(
                                                rs.getInt(1),
                                                rs.getLong(2),
                                                rs.getBoolean(3),
                                                rs.getInt(4),
                                                rs.getObject(5, Long.class),
                                                rs.getTimestamp(6).toInstant(),
                                                rs.getLong(7)))
                        .single();
        Preconditions.match(tag, before.version());
        Instant now = Times.micro(clock.instant());
        db.sql(
                        """
                update system_settings
                set inspection_upcoming_days = ?,
                    max_future_skew_seconds = ?,
                    readiness_cache_enabled = ?,
                    auth_rate_limit_per_minute = ?,
                    updated_by_staff_id = ?,
                    updated_at = ?,
                    version = version + 1
                where id = 1
                """)
                .param(body.inspectionUpcomingDays())
                .param(body.maxFutureSkewSeconds())
                .param(body.readinessCacheEnabled())
                .param(body.authRateLimitPerMinute())
                .param(actor.id())
                .param(Times.sql(now))
                .update();
        var after =
                new SystemSettingsView(
                        body.inspectionUpcomingDays(),
                        body.maxFutureSkewSeconds(),
                        body.readinessCacheEnabled(),
                        body.authRateLimitPerMinute(),
                        actor.id(),
                        now,
                        before.version() + 1);
        var details = new LinkedHashMap<String, Object>();
        details.put("before", before);
        details.put("after", after);
        audit.record(actor.id(), actor.source(), "settings.updated", "/api/v1/admin/settings", details);
        return after;
    }

    @Transactional
    public long createCheckoutPolicy(CheckoutPolicyCreate body) {
        var actor = People.require("access.manage");
        locks.topology(true);
        Instant now = Times.micro(clock.instant());
        long id =
                db.sql(
                                """
                insert into checkout_policies(effective_from, telemetry_max_age, created_by_staff_id, created_at)
                values (?, make_interval(secs => ?), ?, ?)
                returning id
                """)
                        .param(Times.sql(body.effectiveFrom()))
                        .param(body.telemetryMaxAgeSeconds())
                        .param(actor.id())
                        .param(Times.sql(now))
                        .query(Long.class)
                        .single();
        for (long equipmentId :
                db.sql("select id from equipment_items order by id").query(Long.class).list()) {
            replay.replay(equipmentId, body.effectiveFrom());
        }
        var details = new LinkedHashMap<String, Object>();
        details.put("policyId", id);
        details.put("effectiveFrom", body.effectiveFrom());
        details.put("telemetryMaxAgeSeconds", body.telemetryMaxAgeSeconds());
        audit.record(
                actor.id(),
                actor.source(),
                "checkout_policy.created",
                "/api/v1/admin/checkout-policies/" + id,
                details);
        return id;
    }
}
