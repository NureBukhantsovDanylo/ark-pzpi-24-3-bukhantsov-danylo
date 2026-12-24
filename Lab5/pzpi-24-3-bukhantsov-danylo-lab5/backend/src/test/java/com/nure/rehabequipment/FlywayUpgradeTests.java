package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.*;
import java.time.OffsetDateTime;
import java.util.*;

class FlywayUpgradeTests extends PostgresSupport {
    @Test
    void upgradesPopulatedV1AndPreservesCustodyEvidence() throws SQLException {
        String temporaryUrl = newSchema();
        Flyway.configure().dataSource(temporaryUrl, user, password).target("1").load().migrate();
        UUID event = UUID.randomUUID(), report = UUID.randomUUID();
        try (var connection = DriverManager.getConnection(temporaryUrl, user, password)) {
            long owner =
                    id(
                            connection,
                            "insert into staff_accounts(username,display_name,password_hash) values ('legacy','Legacy','fixture') returning id");
            long item =
                    id(
                            connection,
                            "insert into equipment_items(inventory_number,name,nfc_tag_uid,inspection_interval_days) values ('old','Legacy','\\x0011',30) returning id");
            long module =
                    id(
                            connection,
                            "insert into iot_modules(device_identifier) values (?) returning id",
                            UUID.randomUUID());
            var since = OffsetDateTime.parse("2026-01-01T09:00:00Z");
            long moduleAssignment =
                    id(
                            connection,
                            "insert into iot_module_assignments(iot_module_id,equipment_item_id,assigned_at) values (?,?,?) returning id",
                            module,
                            item,
                            since);
            execute(connection, "insert into nfc_badges(uid) values ('\\x0022')");
            long badge =
                    id(
                            connection,
                            "insert into badge_assignments(badge_uid,staff_account_id,assigned_at) values ('\\x0022',?,?) returning id",
                            owner,
                            since);
            execute(
                    connection,
                    "insert into equipment_events(id,event_type,iot_module_assignment_id,badge_assignment_id,occurred_at) values (?,'checkout',?,?,?)",
                    event,
                    moduleAssignment,
                    badge,
                    since.plusHours(1));
            execute(
                    connection,
                    "insert into event_decisions(event_id,decision_no,outcome) values (?,1,'accepted')",
                    event);
            execute(
                    connection,
                    "insert into defect_reports(id,equipment_item_id,reported_by_staff_id,reported_at,description) values (?,?,?,?,'Initial defect')",
                    report,
                    item,
                    owner,
                    since);
        }

        var workflow = Flyway.configure().dataSource(temporaryUrl, user, password).target("2").load();
        assertThat(workflow.migrate().migrationsExecuted).isOne();
        var operational = Flyway.configure().dataSource(temporaryUrl, user, password).target("3").load();
        assertThat(operational.migrate().migrationsExecuted).isOne();
        var upgraded = Flyway.configure().dataSource(temporaryUrl, user, password).load();
        assertThat(upgraded.migrate().migrationsExecuted).isOne();
        upgraded.validate();
        try (var connection = DriverManager.getConnection(temporaryUrl, user, password)) {
            assertThat(
                            id(
                                    connection,
                                    "select count(*) from equipment_usage_intervals where checkout_event_id=? and returned_at is null",
                                    event))
                    .isOne();
            assertThat(
                            id(
                                    connection,
                                    "select decision_sequence from equipment_events where id=? and source_module_id is not null and scanned_badge_uid='\\x0022'",
                                    event))
                    .isOne();
            assertThat(
                            id(
                                    connection,
                                    "select count(*) from ingestion_receipts where id in (?,?) and digest is null",
                                    event,
                                    report))
                    .isEqualTo(2L);
            assertThat(id(connection, "select count(*) from checkout_policies where id is not null"))
                    .isOne();
            assertThat(id(connection, "select count(*) from audit_logs")).isZero();
            assertThat(id(connection, "select count(*) from system_settings")).isZero();
        }
    }

    @Test
    void migratesDemoProfileCleanlyThroughV5() throws SQLException {
        String demoUrl = newSchema();
        var flyway =
                Flyway.configure()
                        .dataSource(demoUrl, user, password)
                        .locations("classpath:db/migration", "classpath:db/demo")
                        .load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(5);
        flyway.validate();
        try (var connection = DriverManager.getConnection(demoUrl, user, password)) {
            assertThat(id(connection, "select count(*) from staff_accounts")).isEqualTo(3L);
            assertThat(id(connection, "select count(*) from checkout_policies where id is not null"))
                    .isOne();
        }
    }

    private static long id(Connection connection, String sql, Object... parameters)
            throws SQLException {
        try (var ps = connection.prepareStatement(sql)) {
            bind(ps, parameters);
            try (var result = ps.executeQuery()) {
                assertThat(result.next()).isTrue();
                return result.getLong(1);
            }
        }
    }

    private static void execute(Connection connection, String sql, Object... parameters)
            throws SQLException {
        try (var ps = connection.prepareStatement(sql)) {
            bind(ps, parameters);
            ps.executeUpdate();
        }
    }

    private static void bind(PreparedStatement ps, Object[] parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) ps.setObject(i + 1, parameters[i]);
    }
}
