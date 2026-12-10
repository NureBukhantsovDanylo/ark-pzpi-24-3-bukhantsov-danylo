package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.dto.EventsDtos.UsageIntervalView;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Repository
public class UsageIntervalQueryRepository {
    public static final String PROJECTION =
            """
            select checkout_event_id as "checkoutEventId",equipment_item_id as "equipmentItemId",
                staff_account_id as "staffAccountId",checked_out_at as "checkedOutAt",
                return_event_id as "returnEventId",returned_at as "returnedAt"
            from equipment_usage_intervals
            """;

    private final JdbcClient db;

    public UsageIntervalQueryRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<UsageIntervalView> findByCheckoutEventId(UUID checkout, Long staffOwner) {
        String sql =
                """
                select checkout_event_id,equipment_item_id,staff_account_id,checked_out_at,return_event_id,returned_at
                from equipment_usage_intervals where checkout_event_id=:checkout
                """;
        if (staffOwner != null) sql += " and staff_account_id=:owner";
        var query = db.sql(sql).param("checkout", checkout);
        if (staffOwner != null) query.param("owner", staffOwner);
        return query.query(
                        (r, i) -> {
                            Timestamp returned = r.getTimestamp(6);
                            return new UsageIntervalView(
                                    r.getObject(1, UUID.class),
                                    r.getLong(2),
                                    r.getLong(3),
                                    r.getTimestamp(4).toInstant(),
                                    r.getObject(5, UUID.class),
                                    returned == null ? null : returned.toInstant());
                        })
                .optional();
    }
}
