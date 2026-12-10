package com.nure.rehabequipment.shared;

import jakarta.persistence.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class Locks {
    private final JdbcClient db;
    private final EntityManager em;

    public Locks(JdbcClient db, EntityManager em) {
        this.db = db;
        this.em = em;
    }

    // Ingest shares this lock. Assignment edits and retrospective corrections take it exclusively.
    public void topology(boolean exclusive) {
        String function = exclusive ? "pg_advisory_xact_lock" : "pg_advisory_xact_lock_shared";
        db.sql("select " + function + "(7824351201)").query((rs, i) -> true).single();
    }

    public void item(long id) {
        lock("equipment_items", id);
    }

    public void module(long id) {
        lock("iot_modules", id);
    }

    public void staff(long id) {
        lock("staff_accounts", id);
    }

    private void lock(String table, long id) {
        db.sql("select id from " + table + " where id=? for update")
                .param(id)
                .query(Long.class)
                .optional()
                .orElseThrow(ApiException::missing);
    }

    public <T> T require(Class<T> type, Object key) {
        return Optional.ofNullable(em.find(type, key)).orElseThrow(ApiException::missing);
    }

    public <T> T edit(Class<T> type, Object key) {
        return Optional.ofNullable(em.find(type, key, LockModeType.PESSIMISTIC_WRITE))
                .orElseThrow(ApiException::missing);
    }
}
