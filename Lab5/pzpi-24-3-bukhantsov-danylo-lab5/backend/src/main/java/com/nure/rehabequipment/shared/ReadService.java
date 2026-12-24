package com.nure.rehabequipment.shared;

import com.nure.rehabequipment.events.dto.EventsDtos.UsageIntervalView;
import com.nure.rehabequipment.events.repository.UsageIntervalQueryRepository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import java.time.*;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class ReadService {
    private final JdbcClient db;
    private final JsonMapper json;
    private final UsageIntervalQueryRepository usage;

    public ReadService(JdbcClient db, JsonMapper json, UsageIntervalQueryRepository usage) {
        this.db = db;
        this.json = json;
        this.usage = usage;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public <T> PageResult<T> list(
            Resource r, Object parent, Map<String, String> args, Class<T> type) {
        var actor = People.require(r.permission);
        verifyParent(r, parent, actor);
        int page = integer(args.getOrDefault("page", "0"), 0, Integer.MAX_VALUE);
        int size = integer(args.getOrDefault("size", "20"), 1, 100);
        var bind = new HashMap<String, Object>();
        var predicates = conditions(r, parent, actor, bind);
        for (var entry : args.entrySet()) {
            if (Set.of("size", "page", "sort").contains(entry.getKey())) continue;
            var spec = r.filters.get(entry.getKey());
            if (spec == null) throw ApiException.bad("Unsupported filter: " + entry.getKey());
            bind.put(spec.name(), filterValue(spec.type(), entry.getValue()));
            predicates.add(spec.predicate());
        }
        checkWindow(bind, "from", "to");
        checkWindow(bind, "dueFrom", "dueTo");
        String from = " from (" + r.query + ") r where " + String.join(" and ", predicates);
        long total = db.sql("select count(*)" + from).params(bind).query(Long.class).single();
        String order = sort(r, args.get("sort"));
        bind.put("limit", size);
        bind.put("offset", (long) page * size);
        var items =
                db.sql(
                                "select to_jsonb(r)::text"
                                        + from
                                        + " order by "
                                        + order
                                        + " limit :limit offset :offset")
                        .params(bind)
                        .query((rs, n) -> json.readValue(rs.getString(1), type))
                        .list();
        return new PageResult<>(items, page, size, total);
    }

    public <T> T visible(Resource r, Object parent, Object id, Class<T> type) {
        var actor = People.require(r.permission);
        verifyParent(r, parent, actor);
        return select(r, parent, id, actor, type);
    }

    public UsageIntervalView usage(UUID checkoutEventId) {
        var actor = People.require(Resource.UsageInterval.permission);
        Long owner = actor.permissions().contains("records.all") ? null : actor.id();
        return usage.findByCheckoutEventId(checkoutEventId, owner)
                .orElseThrow(ApiException::missing);
    }

    // Used after a command has independently authorized the writer (including device ingestion).
    public <T> T result(Resource r, Object parent, Object id, Class<T> type) {
        return select(r, parent, id, null, type);
    }

    private <T> T select(Resource r, Object parent, Object id, People actor, Class<T> type) {
        var bind = new HashMap<String, Object>();
        var conditions = conditions(r, parent, actor, bind);
        conditions.add(quote(r.key) + "=:key");
        bind.put("key", jdbcValue(id));
        return db.sql(
                        "select to_jsonb(r)::text from ("
                                + r.query
                                + ") r where "
                                + String.join(" and ", conditions))
                .params(bind)
                .query((rs, n) -> json.readValue(rs.getString(1), type))
                .optional()
                .orElseThrow(ApiException::missing);
    }

    private List<String> conditions(
            Resource r, Object parent, People actor, Map<String, Object> bind) {
        var where = new ArrayList<String>();
        where.add("true");
        if (!r.parentKey.isEmpty()) {
            where.add(quote(r.parentKey) + "=:parent");
            bind.put("parent", jdbcValue(parent));
        }
        if (actor != null && !actor.permissions().contains("records.all")) {
            String owner =
                    switch (r) {
                        case Reservation, UsageInterval -> "staffAccountId";
                        case Defect -> "reportedByStaffId";
                        default -> null;
                    };
            if (owner != null) {
                where.add(quote(owner) + "=:owner");
                bind.put("owner", actor.id());
            }
        }
        return where;
    }

    private void verifyParent(Resource r, Object parent, People actor) {
        if (r.parentTable.isEmpty()) return;
        if (db.sql("select 1 from " + r.parentTable + " where id=?")
                .param(parent)
                .query(Integer.class)
                .optional()
                .isEmpty()) throw ApiException.missing();
        if (r == Resource.Photo)
            actor.own(
                    db.sql("select reported_by_staff_id from defect_reports where id=?")
                            .param(parent)
                            .query(Long.class)
                            .single());
    }

    private String sort(Resource r, String sort) {
        if (sort == null)
            return r == Resource.Event ? "\"occurredAt\",\"receivedAt\",\"eventId\"" : quote(r.key);
        var pieces = sort.split(",", -1);
        if (pieces.length != 2
                || !Set.of("asc", "desc").contains(pieces[1])
                || Arrays.stream(r.view.getRecordComponents())
                        .noneMatch(c -> c.getName().equals(pieces[0])))
            throw ApiException.bad("Unsupported sort field or direction.");
        return quote(pieces[0]) + " " + pieces[1] + "," + quote(r.key);
    }

    private static void checkWindow(Map<String, Object> args, String start, String end) {
        if (args.get(start) instanceof OffsetDateTime a
                && args.get(end) instanceof OffsetDateTime b
                && !a.isBefore(b))
            throw ApiException.bad("The end of a time window must follow its beginning.");
    }

    private static String quote(String value) {
        return "\"" + value + "\"";
    }

    private static Object jdbcValue(Object v) {
        return v instanceof Instant t ? Times.sql(Times.micro(t)) : v;
    }

    public static int integer(String text, int min, int max) {
        try {
            int n = Integer.parseInt(text);
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) {
        }
        throw ApiException.bad("Integer is outside the supported range.");
    }

    private static Object filterValue(String type, String text) {
        try {
            return switch (type) {
                case "L" -> {
                    long n = Long.parseLong(text);
                    if (n <= 0) throw new IllegalArgumentException();
                    yield n;
                }
                case "u" -> UUID.fromString(text);
                case "t" -> Times.sql(Times.micro(Instant.parse(text)));
                case "b" -> {
                    if (!Set.of("true", "false").contains(text))
                        throw new IllegalArgumentException();
                    yield Boolean.valueOf(text);
                }
                case "h" -> {
                    if (!text.matches("(?:[0-9a-f]{2})+")) throw new IllegalArgumentException();
                    yield text;
                }
                case "EquipmentEventType" ->
                        com.nure.rehabequipment.events.entity.EquipmentEventType.valueOf(text)
                                .name();
                case "EventOutcome" ->
                        com.nure.rehabequipment.events.entity.EventOutcome.valueOf(text).name();
                case "RepairStatus" ->
                        com.nure.rehabequipment.maintenance.entity.RepairStatus.valueOf(text)
                                .name();
                default -> text;
            };
        } catch (RuntimeException e) {
            throw ApiException.bad("Invalid filter value for " + type + ".");
        }
    }
}
