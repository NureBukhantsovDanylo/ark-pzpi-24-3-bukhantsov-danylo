package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.shared.Times;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class DeviceSyncRepository {
    public record Anchor(Instant epochAtZero, boolean estimated) {}
    public record Badge(String uid, long staffId) {}

    private final JdbcClient db;

    public DeviceSyncRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<Anchor> anchor(long module, UUID boot) {
        return db.sql("""
                select epoch_at_zero,estimated from device_clock_anchors where module_id=? and boot_id=?
                """).param(module).param(boot)
                .query((rs, n) -> new Anchor(rs.getTimestamp(1).toInstant(), rs.getBoolean(2))).optional();
    }

    public Anchor remember(long module, UUID boot, Instant epochAtZero, boolean estimated) {
        db.sql("""
                insert into device_clock_anchors(module_id,boot_id,epoch_at_zero,estimated)
                values (?,?,?,?) on conflict do nothing
                """).param(module).param(boot).param(Times.sql(epochAtZero)).param(estimated).update();
        return anchor(module, boot).orElseThrow();
    }

    public List<Badge> badges(Instant now) {
        return db.sql("""
                select encode(b.uid,'hex'),a.staff_account_id from badge_assignments a
                join nfc_badges b on b.uid=a.badge_uid join staff_accounts s on s.id=a.staff_account_id
                where (b.retired_at is null or b.retired_at>:at)
                    and (s.deactivated_at is null or s.deactivated_at>:at)
                    and tstzrange(a.assigned_at,a.unassigned_at,'[)') @> :at
                order by b.uid
                """).param("at", Times.sql(now))
                .query((rs, n) -> new Badge(rs.getString(1), rs.getLong(2))).list();
    }
}
