package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@SpringBootTest
@AutoConfigureMockMvc
class AdminApiTests extends PostgresSupport {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcClient db;

    String adminBearer;

    @BeforeEach
    void loginAdmin() throws Exception {
        adminBearer =
                raw(
                                "POST",
                                "auth/tokens",
                                Map.of("username", "integration-admin", "password", bootstrapPassword),
                                null,
                                null,
                                null,
                                200)
                        .get("accessToken")
                        .asString();
    }

    private MockHttpServletResponse perform(
            String method,
            String path,
            Object payload,
            String auth,
            String etag,
            String requestId)
            throws Exception {
        var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), "/api/v1/" + path);
        if (auth != null && auth.startsWith("device:"))
            req.header("X-Device-Key", auth.substring("device:".length()));
        else if (auth != null) req.header("Authorization", "Bearer " + auth);
        if (etag != null) req.header("If-Match", "\"" + etag + "\"");
        if (requestId != null) req.header("X-Request-Id", requestId);
        if (payload != null)
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(payload));
        return mvc.perform(req).andReturn().getResponse();
    }

    private JsonNode raw(
            String method,
            String path,
            Object payload,
            String auth,
            String etag,
            String requestId,
            int status)
            throws Exception {
        var response = perform(method, path, payload, auth, etag, requestId);
        assertThat(response.getStatus())
                .as("%s %s -> %s", method, path, response.getContentAsString())
                .isEqualTo(status);
        return response.getContentAsByteArray().length == 0
                ? null
                : json.readTree(response.getContentAsByteArray());
    }

    @Test
    void enforcesAccessManagePermissionForAllAdminEndpoints() throws Exception {
        String username = "doc-admin-test-" + UUID.randomUUID().toString().substring(0, 8);
        String password = "doctor-password-1234";
        long staffId =
                raw(
                                "POST",
                                "staff-accounts",
                                Map.of(
                                        "username",
                                        username,
                                        "displayName",
                                        "Test Doctor",
                                        "password",
                                        password),
                                adminBearer,
                                null,
                                null,
                                201)
                        .get("id")
                        .asLong();
        long doctorRoleId =
                raw("GET", "roles?code=doctor", null, adminBearer, null, null, 200)
                        .get("items")
                        .get(0)
                        .get("id")
                        .asLong();
        raw(
                "PUT",
                "staff-accounts/" + staffId + "/roles/" + doctorRoleId,
                null,
                adminBearer,
                null,
                null,
                201);
        String doctorBearer =
                raw(
                                "POST",
                                "auth/tokens",
                                Map.of("username", username, "password", password),
                                null,
                                null,
                                null,
                                200)
                        .get("accessToken")
                        .asString();

        raw("GET", "admin/settings", null, doctorBearer, null, null, 403);
        raw(
                "PUT",
                "admin/settings",
                Map.of(
                        "inspectionUpcomingDays",
                        7,
                        "maxFutureSkewSeconds",
                        120,
                        "readinessCacheEnabled",
                        false,
                        "authRateLimitPerMinute",
                        30),
                doctorBearer,
                "0",
                null,
                403);
        raw("GET", "admin/checkout-policies", null, doctorBearer, null, null, 403);
        raw(
                "POST",
                "admin/checkout-policies",
                Map.of(
                        "effectiveFrom",
                        Instant.now().plus(1, ChronoUnit.DAYS),
                        "telemetryMaxAgeSeconds",
                        3600),
                doctorBearer,
                null,
                null,
                403);
        raw("GET", "admin/audit-logs", null, doctorBearer, null, null, 403);
        raw("GET", "admin/rejected-events", null, doctorBearer, null, null, 403);
        raw("GET", "admin/server-logs", null, doctorBearer, null, null, 403);
        raw("GET", "admin/activity", null, doctorBearer, null, null, 403);
    }

    @Test
    void updatesRuntimeSettingsWithOptimisticLockingAndAppliesImmediately() throws Exception {
        var initialResponse = perform("GET", "admin/settings", null, adminBearer, null, null);
        assertThat(initialResponse.getStatus()).isEqualTo(200);
        var initial = json.readTree(initialResponse.getContentAsByteArray());
        long initialVersion = initial.get("version").asLong();
        assertThat(initialResponse.getHeader("ETag")).isEqualTo("\"" + initialVersion + "\"");

        // Missing If-Match -> 428, stale If-Match -> 412
        var updatePayload =
                Map.of(
                        "inspectionUpcomingDays",
                        15,
                        "maxFutureSkewSeconds",
                        300,
                        "readinessCacheEnabled",
                        false,
                        "authRateLimitPerMinute",
                        2);
        raw("PUT", "admin/settings", updatePayload, adminBearer, null, null, 428);
        raw(
                "PUT",
                "admin/settings",
                updatePayload,
                adminBearer,
                Long.toString(initialVersion + 99),
                null,
                412);

        // Create equipment with pending inspection due in 12 days (outside default 7-day window)
        String tag = UUID.randomUUID().toString().replace("-", "");
        long equipmentId =
                raw(
                                "POST",
                                "equipment-items",
                                Map.of(
                                        "inventoryNumber",
                                        "SET-" + UUID.randomUUID().toString().substring(0, 8),
                                        "name",
                                        "Settings Test Unit",
                                        "nfcTagUid",
                                        tag,
                                        "inspectionIntervalDays",
                                        30),
                                adminBearer,
                                null,
                                null,
                                201)
                        .get("id")
                        .asLong();
        var pending =
                raw(
                                "GET",
                                "inspections?equipmentItemId=" + equipmentId + "&completed=false",
                                null,
                                adminBearer,
                                null,
                                null,
                                200)
                        .get("items")
                        .get(0);
        long inspectionId = pending.get("id").asLong();
        String inspectionVersion = pending.get("version").asString();
        raw(
                "PATCH",
                "inspections/" + inspectionId,
                Map.of("dueAt", Instant.now().plus(12, ChronoUnit.DAYS)),
                adminBearer,
                inspectionVersion,
                null,
                200);

        var dueBefore = raw("GET", "inspections/due", null, adminBearer, null, null, 200);
        assertThat(containsInspection(dueBefore, inspectionId)).isFalse();

        long currentVersion = initialVersion;
        try {
            var updated =
                    raw(
                            "PUT",
                            "admin/settings",
                            updatePayload,
                            adminBearer,
                            Long.toString(initialVersion),
                            "settings-update-req",
                            200);
            currentVersion = updated.get("version").asLong();
            assertThat(currentVersion).isEqualTo(initialVersion + 1);
            assertThat(updated.get("inspectionUpcomingDays").asInt()).isEqualTo(15);
            assertThat(updated.get("maxFutureSkewSeconds").asLong()).isEqualTo(300L);
            assertThat(updated.get("authRateLimitPerMinute").asInt()).isEqualTo(2);
            assertThat(updated.get("updatedByStaffId").isNumber()).isTrue();

            // Updated inspectionUpcomingDays = 15 immediately affects dueInspections
            var dueAfter = raw("GET", "inspections/due", null, adminBearer, null, null, 200);
            assertThat(containsInspection(dueAfter, inspectionId)).isTrue();

            // Updated authRateLimitPerMinute = 2 immediately affects /auth/tokens
            String remoteIp = "198.51.100." + (10 + new Random().nextInt(200));
            for (int attempt = 1; attempt <= 2; attempt++) {
                var r =
                        mvc.perform(
                                        MockMvcRequestBuilders.post("/api/v1/auth/tokens")
                                                .with(
                                                        req -> {
                                                            req.setRemoteAddr(remoteIp);
                                                            return req;
                                                        })
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(
                                                        json.writeValueAsBytes(
                                                                Map.of(
                                                                        "username",
                                                                        "missing-user",
                                                                        "password",
                                                                        "wrong-password-123"))))
                                .andReturn()
                                .getResponse();
                assertThat(r.getStatus()).isEqualTo(401);
            }
            var limited =
                    mvc.perform(
                                    MockMvcRequestBuilders.post("/api/v1/auth/tokens")
                                            .with(
                                                    req -> {
                                                        req.setRemoteAddr(remoteIp);
                                                        return req;
                                                    })
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(
                                                    json.writeValueAsBytes(
                                                            Map.of(
                                                                    "username",
                                                                    "missing-user",
                                                                    "password",
                                                                    "wrong-password-123"))))
                            .andReturn()
                            .getResponse();
            assertThat(limited.getStatus()).isEqualTo(429);
        } finally {
            raw(
                    "PUT",
                    "admin/settings",
                    Map.of(
                            "inspectionUpcomingDays",
                            initial.get("inspectionUpcomingDays").asInt(),
                            "maxFutureSkewSeconds",
                            initial.get("maxFutureSkewSeconds").asLong(),
                            "readinessCacheEnabled",
                            initial.get("readinessCacheEnabled").asBoolean(),
                            "authRateLimitPerMinute",
                            initial.get("authRateLimitPerMinute").asInt()),
                    adminBearer,
                    Long.toString(currentVersion),
                    null,
                    200);
        }
    }

    @Test
    void managesCheckoutPoliciesAndReplaysReadiness() throws Exception {
        var policies = raw("GET", "admin/checkout-policies", null, adminBearer, null, null, 200);
        assertThat(policies.get("total").asLong()).isGreaterThanOrEqualTo(1L);
        long baselineId = policies.get("items").get(0).get("id").asLong();
        var baseline =
                raw(
                        "GET",
                        "admin/checkout-policies/" + baselineId,
                        null,
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(baseline.get("telemetryMaxAgeSeconds").asLong()).isEqualTo(86400L);

        // Set up an equipment item with telemetry 2 hours ago
        String hex = UUID.randomUUID().toString().replace("-", "");
        long itemId =
                raw(
                                "POST",
                                "equipment-items",
                                Map.of(
                                        "inventoryNumber",
                                        "POL-" + UUID.randomUUID().toString().substring(0, 8),
                                        "name",
                                        "Policy Test Unit",
                                        "nfcTagUid",
                                        hex,
                                        "inspectionIntervalDays",
                                        30),
                                adminBearer,
                                null,
                                null,
                                201)
                        .get("id")
                        .asLong();
        long inspectionId =
                raw(
                                "GET",
                                "inspections?equipmentItemId=" + itemId + "&completed=false",
                                null,
                                adminBearer,
                                null,
                                null,
                                200)
                        .get("items")
                        .get(0)
                        .get("id")
                        .asLong();
        raw("PUT", "inspections/" + inspectionId + "/completion", null, adminBearer, null, null, 200);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant assignedAt = now.minus(4, ChronoUnit.HOURS);
        Instant telemetryAt = now.minus(2, ChronoUnit.HOURS);
        Instant policyEffectiveFrom = now.minus(3, ChronoUnit.HOURS);

        raw(
                "POST",
                "equipment-items/" + itemId + "/charge-thresholds",
                Map.of("effectiveFrom", assignedAt, "minimumPercent", 50),
                adminBearer,
                null,
                null,
                201);
        long moduleId =
                raw(
                                "POST",
                                "iot-modules",
                                Map.of("deviceIdentifier", UUID.randomUUID()),
                                adminBearer,
                                null,
                                null,
                                201)
                        .get("id")
                        .asLong();
        raw(
                "POST",
                "iot-module-assignments",
                Map.of("moduleId", moduleId, "equipmentItemId", itemId, "assignedAt", assignedAt),
                adminBearer,
                null,
                null,
                201);
        String deviceKey =
                raw(
                                "POST",
                                "iot-modules/" + moduleId + "/credentials",
                                Map.of(),
                                adminBearer,
                                null,
                                null,
                                201)
                        .get("secret")
                        .asString();
        raw(
                "PUT",
                "equipment-events/" + UUID.randomUUID(),
                Map.of(
                        "eventType",
                        "telemetry",
                        "occurredAt",
                        telemetryAt,
                        "measurement",
                        Map.of("chargePercent", 80, "onBase", true)),
                "device:" + deviceKey,
                null,
                null,
                201);

        var readyBefore =
                raw("GET", "equipment-items/" + itemId + "/readiness", null, adminBearer, null, null, 200);
        assertThat(readyBefore.get("eligible").asBoolean()).isTrue();

        Long createdPolicyId = null;
        try {
            var created =
                    raw(
                            "POST",
                            "admin/checkout-policies",
                            Map.of(
                                    "effectiveFrom",
                                    policyEffectiveFrom,
                                    "telemetryMaxAgeSeconds",
                                    3600),
                            adminBearer,
                            null,
                            null,
                            201);
            createdPolicyId = created.get("id").asLong();
            assertThat(created.get("telemetryMaxAgeSeconds").asLong()).isEqualTo(3600L);

            // Duplicate effectiveFrom -> 409 Conflict
            raw(
                    "POST",
                    "admin/checkout-policies",
                    Map.of("effectiveFrom", policyEffectiveFrom, "telemetryMaxAgeSeconds", 7200),
                    adminBearer,
                    null,
                    null,
                    409);

            // Readiness now sees 2h telemetry as stale under 1h policy
            var readyAfter =
                    raw(
                            "GET",
                            "equipment-items/" + itemId + "/readiness",
                            null,
                            adminBearer,
                            null,
                            null,
                            200);
            assertThat(readyAfter.get("eligible").asBoolean()).isFalse();
            assertThat(readyAfter.get("reasons").toString()).contains("telemetry_stale");
        } finally {
            if (createdPolicyId != null) {
                db.sql("delete from checkout_policies where id = ?").param(createdPolicyId).update();
            }
        }
    }

    @Test
    void recordsAuditLogsRejectedEventsServerLogsAndActivitySummary() throws Exception {
        String traceId = "audit-trace-" + UUID.randomUUID().toString().substring(0, 8);
        String username = "audited-user-" + UUID.randomUUID().toString().substring(0, 8);
        long staffId =
                raw(
                                "POST",
                                "staff-accounts",
                                Map.of(
                                        "username",
                                        username,
                                        "displayName",
                                        "Audited User",
                                        "password",
                                        "audited-password-123"),
                                adminBearer,
                                null,
                                traceId,
                                201)
                        .get("id")
                        .asLong();

        // Trigger a failed login and confirm it is persisted independently despite 401 rollback
        String failTraceId = "fail-trace-" + UUID.randomUUID().toString().substring(0, 8);
        raw(
                "POST",
                "auth/tokens",
                Map.of("username", username, "password", "wrong-password-123"),
                null,
                null,
                failTraceId,
                401);

        var createdAudits =
                raw(
                        "GET",
                        "admin/audit-logs?requestId=" + traceId + "&action=staff.created",
                        null,
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(createdAudits.get("total").asLong()).isEqualTo(1L);
        long auditId = createdAudits.get("items").get(0).get("id").asLong();
        var auditDetail =
                raw("GET", "admin/audit-logs/" + auditId, null, adminBearer, null, null, 200);
        assertThat(auditDetail.get("targetUri").asString())
                .isEqualTo("/api/v1/staff-accounts/" + staffId);
        assertThat(auditDetail.get("details").get("username").asString()).isEqualTo(username);

        var failedAudits =
                raw(
                        "GET",
                        "admin/audit-logs?requestId=" + failTraceId + "&action=auth.login_failed",
                        null,
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(failedAudits.get("total").asLong()).isEqualTo(1L);
        assertThat(failedAudits.get("items").get(0).get("details").get("reason").asString())
                .isEqualTo("invalid_password");

        // Verify append-only immutability trigger on audit_logs
        assertThatThrownBy(() -> db.sql("delete from audit_logs where id = ?").param(auditId).update())
                .isInstanceOf(DataAccessException.class);

        // Trigger a rejected event via /api/v1/events (invalid future timestamp)
        UUID rejectedEventId = UUID.randomUUID();
        var ack =
                raw(
                        "POST",
                        "events",
                        Map.of(
                                "eventId",
                                rejectedEventId,
                                "type",
                                "ISSUE",
                                "equipmentItemId",
                                999999,
                                "occurredAt",
                                Instant.now().plus(1, ChronoUnit.DAYS)),
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(ack.get("disposition").asString()).isEqualTo("REJECTED");

        var rejectedList =
                raw(
                        "GET",
                        "admin/rejected-events?eventId=" + rejectedEventId,
                        null,
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(rejectedList.get("total").asLong()).isEqualTo(1L);
        long rejectedRowId = rejectedList.get("items").get(0).get("id").asLong();
        var rejectedDetail =
                raw(
                        "GET",
                        "admin/rejected-events/" + rejectedRowId,
                        null,
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(rejectedDetail.get("eventId").asString()).isEqualTo(rejectedEventId.toString());

        // Emit a test log line and inspect /api/v1/admin/server-logs
        String marker = "admin-log-marker-" + UUID.randomUUID();
        LoggerFactory.getLogger(AdminApiTests.class).warn("Diagnostic check {}", marker);
        var serverLogs =
                raw(
                        "GET",
                        "admin/server-logs?level=WARN&logger=AdminApiTests&limit=20",
                        null,
                        adminBearer,
                        null,
                        null,
                        200);
        assertThat(serverLogs.isArray()).isTrue();
        assertThat(serverLogs.toString()).contains(marker);
        raw("GET", "admin/server-logs?level=INVALID", null, adminBearer, null, null, 400);

        // Verify /api/v1/admin/activity summary
        var activity = raw("GET", "admin/activity", null, adminBearer, null, null, 200);
        assertThat(activity.get("activeStaffCount").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(activity.get("activeSessionsCount").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(activity.get("auditLogsInWindow").asLong()).isGreaterThanOrEqualTo(2L);
        assertThat(activity.get("rejectedEventsInWindow").asLong()).isGreaterThanOrEqualTo(1L);

        // Invalid time window -> 400
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        raw(
                "GET",
                "admin/activity?from=" + now + "&to=" + now.minusSeconds(60),
                null,
                adminBearer,
                null,
                null,
                400);
    }

    private static boolean containsInspection(JsonNode array, long inspectionId) {
        for (var node : array) {
            if (node.get("id").asLong() == inspectionId) return true;
        }
        return false;
    }
}
