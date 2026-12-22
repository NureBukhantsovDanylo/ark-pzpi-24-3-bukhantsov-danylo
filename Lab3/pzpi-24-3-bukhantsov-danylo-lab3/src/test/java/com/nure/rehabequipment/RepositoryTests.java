package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.*;

import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.repository.EventDecisionRepository;
import com.nure.rehabequipment.events.repository.EventMeasurementRepository;
import com.nure.rehabequipment.inventory.entity.*;
import com.nure.rehabequipment.inventory.repository.NfcBadgeRepository;
import com.nure.rehabequipment.shared.PersistenceConfig;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.*;
import java.time.*;
import java.util.UUID;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PersistenceConfig.class)
class RepositoryTests extends PostgresSupport {
    @Autowired JdbcTemplate sql;
    @Autowired EntityManager em;
    @Autowired EventDecisionRepository decisions;
    @Autowired EventMeasurementRepository measurements;
    @Autowired NfcBadgeRepository badges;

    @Test
    void roundTripsByteaNamedEnumAndSharedKey() {
        var badge = new NfcBadge();
        var uid = new BadgeUid(new byte[] {0, 0, 8});
        badge.setId(uid);
        em.persist(badge);
        var module = new IotModule();
        var device = UUID.randomUUID();
        module.setDeviceIdentifier(device);
        em.persist(module);
        long staff =
                sql.queryForObject(
                        "insert into staff_accounts(username,display_name,password_hash) values (?,'Test','fixture') returning id",
                        Long.class,
                        UUID.randomUUID().toString());
        var event = new EquipmentEvent();
        var id = UUID.randomUUID();
        event.setId(id);
        event.setEventType(EquipmentEventType.ble_diagnostic);
        event.setIotModule(module);
        event.setSourceModule(module);
        event.setOccurredAt(Instant.parse("2026-01-01T12:00:00Z"));
        event.setReportedByStaff(
                em.getReference(com.nure.rehabequipment.access.entity.StaffAccount.class, staff));
        em.persist(event);
        var measurement = new EventMeasurement();
        measurement.setEvent(event);
        measurement.setChargePercent((short) 55);
        measurement.setOnBase(false);
        em.persist(measurement);
        var decision = new EventDecision();
        decision.setId(new EventDecisionId(id, 1));
        decision.setEvent(event);
        decision.setOutcome(EventOutcome.accepted);
        em.persist(decision);
        em.flush();
        em.clear();
        assertThat(badges.findById(new BadgeUid(new byte[] {0, 0, 8})).orElseThrow().getId())
                .isEqualTo(uid);
        assertThat(decisions.findById(new EventDecisionId(id, 1)).orElseThrow().getOutcome())
                .isEqualTo(EventOutcome.accepted);
        assertThat(measurements.findById(id).orElseThrow().getChargePercent())
                .isEqualTo((short) 55);
        assertThat(
                        sql.queryForObject(
                                "select event_type::text from equipment_events where id=?",
                                String.class,
                                id))
                .isEqualTo("ble_diagnostic");
    }

    @Test
    void databaseEnforcesTemporalRulesAndPartialUniqueness() {
        var suffix = UUID.randomUUID().toString();
        long staff =
                sql.queryForObject(
                        "insert into staff_accounts(username,display_name,password_hash) values (?,'Test','fixture') returning id",
                        Long.class,
                        suffix);
        long equipment = equipment(suffix);
        long secondEquipment = equipment("other-" + suffix);
        long module = module(), secondModule = module();
        sql.update("insert into nfc_badges(uid) values ('\\x0a0c')");
        sql.update(
                "insert into badge_assignments(badge_uid,staff_account_id,assigned_at) values ('\\x0a0c',?,'2027-01-01 00:00Z')",
                staff);
        rejects(
                "23P01",
                "insert into badge_assignments(badge_uid,staff_account_id,assigned_at) values ('\\x0a0c',?,'2027-01-02 00:00Z')",
                staff);

        sql.update(
                "insert into iot_module_assignments(iot_module_id,equipment_item_id,assigned_at) values (?,?,'2027-01-01 00:00Z')",
                module,
                equipment);
        rejects(
                "23P01",
                "insert into iot_module_assignments(iot_module_id,equipment_item_id,assigned_at) values (?,?,'2027-01-02 00:00Z')",
                module,
                secondEquipment);
        rejects(
                "23P01",
                "insert into iot_module_assignments(iot_module_id,equipment_item_id,assigned_at) values (?,?,'2027-01-02 00:00Z')",
                secondModule,
                equipment);

        sql.update(
                "insert into iot_module_credentials(iot_module_id,key_digest) values (?,'\\x0a0c')",
                module);
        rejects(
                "23505",
                "insert into iot_module_credentials(iot_module_id,key_digest) values (?,'\\x0a0d')",
                module);
        sql.update(
                "update iot_module_credentials set revoked_at=now() where iot_module_id=?", module);
        sql.update(
                "insert into iot_module_credentials(iot_module_id,key_digest) values (?,'\\x0a0d')",
                module);

        sql.update(
                "insert into inspections(equipment_item_id,due_at) values (?,'2027-01-02 00:00Z')",
                equipment);
        rejects(
                "23505",
                "insert into inspections(equipment_item_id,due_at) values (?,'2027-01-03 00:00Z')",
                equipment);
        rejects(
                "23514",
                "update inspections set completed_at=now() where equipment_item_id=?",
                equipment);

        sql.update(
                "insert into reservations(equipment_item_id,staff_account_id,starts_at,ends_at) values (?,?,'2027-01-01 00:00Z','2027-01-02 00:00Z')",
                equipment,
                staff);
        sql.update(
                "insert into reservations(equipment_item_id,staff_account_id,starts_at,ends_at) values (?,?,'2027-01-02 00:00Z','2027-01-03 00:00Z')",
                equipment,
                staff);
        rejects(
                "23P01",
                "insert into reservations(equipment_item_id,staff_account_id,starts_at,ends_at) values (?,?,'2027-01-01 12:00Z','2027-01-02 00:00Z')",
                equipment,
                staff);
    }

    private long equipment(String number) {
        return sql.queryForObject(
                "insert into equipment_items(inventory_number,name,nfc_tag_uid,inspection_interval_days) values (?,'Test',?,30) returning id",
                Long.class,
                number,
                number.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private long module() {
        return sql.queryForObject(
                "insert into iot_modules(device_identifier) values (?) returning id",
                Long.class,
                UUID.randomUUID());
    }

    private void rejects(String state, String statement, Object... args) {
        var actual =
                sql.execute(
                        (ConnectionCallback<String>)
                                c -> {
                                    Savepoint checkpoint = c.setSavepoint();
                                    try (var ps = c.prepareStatement(statement)) {
                                        for (int i = 0; i < args.length; i++)
                                            ps.setObject(i + 1, args[i]);
                                        ps.executeUpdate();
                                        return null;
                                    } catch (SQLException e) {
                                        return e.getSQLState();
                                    } finally {
                                        c.rollback(checkpoint);
                                        c.releaseSavepoint(checkpoint);
                                    }
                                });
        assertThat(actual).as(statement).isEqualTo(state);
    }
}
