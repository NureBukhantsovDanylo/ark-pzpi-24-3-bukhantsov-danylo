package com.nure.rehabequipment.admin.service;

import com.nure.rehabequipment.shared.People;

import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

@Service
public class AuditLogService {
    private final JdbcClient db;
    private final JsonMapper json;

    public AuditLogService(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void recordCurrent(String action, String targetUri, Map<String, ?> details) {
        var actor = People.current();
        Long staffId = actor.device() ? null : actor.id();
        insert(staffId, actor.source(), action, targetUri, details);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(
            Long actorStaffId,
            String actorSource,
            String action,
            String targetUri,
            Map<String, ?> details) {
        insert(actorStaffId, actorSource, action, targetUri, details);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependent(
            Long actorStaffId,
            String actorSource,
            String action,
            String targetUri,
            Map<String, ?> details) {
        insert(actorStaffId, actorSource, action, targetUri, details);
    }

    private void insert(
            Long actorStaffId,
            String actorSource,
            String action,
            String targetUri,
            Map<String, ?> details) {
        String requestId = MDC.get("requestId");
        String payload = json.writeValueAsString(details == null ? Map.of() : details);
        db.sql(
                        """
                insert into audit_logs(actor_staff_id, actor_source, action, target_uri, request_id, details)
                values (?, ?, ?, ?, ?, ?::jsonb)
                """)
                .param(actorStaffId)
                .param(actorSource)
                .param(action)
                .param(targetUri)
                .param(requestId)
                .param(payload)
                .update();
    }
}
