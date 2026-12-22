package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.*;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@SpringBootTest
@AutoConfigureMockMvc
class WorkflowApiTests extends PostgresSupport {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    String bearer;
    String device;

    @BeforeEach
    void login() throws Exception {
        bearer =
                raw(
                                "POST",
                                "auth/tokens",
                                Map.of(
                                        "username",
                                        "integration-admin",
                                        "password",
                                        bootstrapPassword),
                                null,
                                null,
                                200)
                        .get("accessToken")
                        .asString();
    }

    JsonNode raw(String method, String path, Object payload, String auth, String etag, int status)
            throws Exception {
        var response = perform(method, path, payload, auth, etag);
        assertThat(response.getStatus())
                .as("%s %s -> %s", method, path, response.getContentAsString())
                .isEqualTo(status);
        return response.getContentAsByteArray().length == 0
                ? null
                : json.readTree(response.getContentAsByteArray());
    }

    private MockHttpServletResponse perform(
            String method, String path, Object payload, String auth, String etag) throws Exception {
        var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), "/api/v1/" + path);
        if (auth != null && auth.equals("device")) req.header("X-Device-Key", device);
        else if (auth != null) req.header("Authorization", "Bearer " + auth);
        if (etag != null) req.header("If-Match", "\"" + etag + "\"");
        if (payload != null)
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(payload));
        return mvc.perform(req).andReturn().getResponse();
    }

    JsonNode post(String path, Object body) throws Exception {
        return raw("POST", path, body, bearer, null, 201);
    }

    JsonNode get(String path) throws Exception {
        return raw("GET", path, null, bearer, null, 200);
    }

    UUID uuid() {
        return UUID.randomUUID();
    }

    private record Fleet(
            long item, long module, UUID deviceIdentifier, String badge, Instant start) {}

    private Fleet fleet() throws Exception {
        String badge = uuid().toString().replace("-", "");
        long staff =
                get("staff-accounts?username=integration-admin")
                        .get("items")
                        .get(0)
                        .get("id")
                        .asLong();
        var item =
                post(
                        "equipment-items",
                        Map.of(
                                "inventoryNumber",
                                uuid(),
                                "name",
                                "Gait trainer",
                                "nfcTagUid",
                                badge,
                                "inspectionIntervalDays",
                                30));
        long id = item.get("id").asLong();
        var inspection =
                get("inspections?equipmentItemId=" + id + "&completed=false").get("items").get(0);
        long inspectionId = inspection.get("id").asLong();
        var completed =
                raw("PUT", "inspections/" + inspectionId + "/completion", null, bearer, null, 200);
        raw("PUT", "inspections/" + inspectionId + "/completion", null, bearer, null, 200);
        Instant start = Instant.parse(completed.get("completedAt").asString());
        post("badges", Map.of("uid", badge));
        post(
                "badge-assignments",
                Map.of("badgeUid", badge, "staffAccountId", staff, "assignedAt", start));
        UUID deviceIdentifier = uuid();
        var module = post("iot-modules", Map.of("deviceIdentifier", deviceIdentifier));
        long moduleId = module.get("id").asLong();
        post(
                "iot-module-assignments",
                Map.of("moduleId", moduleId, "equipmentItemId", id, "assignedAt", start));
        device =
                post("iot-modules/" + moduleId + "/credentials", Map.of()).get("secret").asString();
        post(
                "equipment-items/" + id + "/charge-thresholds",
                Map.of("minimumPercent", 45, "effectiveFrom", start));
        return new Fleet(id, moduleId, deviceIdentifier, badge, start);
    }

    @Test
    void handoverReplayAndAuditedDeletion() throws Exception {
        var fleet = fleet();
        String badge = fleet.badge();
        Instant start = fleet.start();
        UUID checkout = uuid(), returned = uuid(), telemetry = uuid();
        var checkoutBody =
                Map.of(
                        "eventType",
                        "checkout",
                        "occurredAt",
                        start.plusSeconds(5),
                        "badgeUid",
                        badge);
        var missing =
                raw(
                        "PUT",
                        "equipment-events/" + checkout,
                        Map.of(
                                "eventType",
                                "checkout",
                                "occurredAt",
                                start.minusSeconds(1),
                                "badgeUid",
                                badge),
                        "device",
                        null,
                        409);
        assertThat(missing.get("code").asString()).isEqualTo("module_assignment_missing");
        assertThat(
                        raw(
                                        "PUT",
                                        "equipment-events/" + checkout,
                                        checkoutBody,
                                        "device",
                                        null,
                                        201)
                                .get("rejectionCode")
                                .asString())
                .isEqualTo("telemetry_missing");
        var measurement = Map.of("chargePercent", 45, "onBase", true);
        raw(
                "PUT",
                "equipment-events/" + telemetry,
                Map.of("eventType", "telemetry", "occurredAt", start, "measurement", measurement),
                "device",
                null,
                201);
        assertThat(get("equipment-events/" + checkout).get("outcome").asString())
                .isEqualTo("accepted");
        var returnBody =
                Map.of(
                        "eventType",
                        "return_to_stock",
                        "occurredAt",
                        start.plusSeconds(10),
                        "badgeUid",
                        badge);
        raw("PUT", "equipment-events/" + returned, returnBody, "device", null, 201);
        assertThat(get("usage-intervals/" + checkout).get("returnEventId").asString())
                .isEqualTo(returned.toString());
        var effectiveDecision = "/api/v1/equipment-events/" + checkout + "/decisions/2";
        post(
                "admin/corrections",
                Map.of(
                        "targetUri",
                        effectiveDecision,
                        "targetVersion",
                        0,
                        "action",
                        "replace",
                        "reason",
                        "Review",
                        "replacement",
                        Map.of("outcome", "rejected", "rejectionCode", "device_review")));
        assertThat(get("equipment-events/" + checkout).get("rejectionCode").asString())
                .isEqualTo("device_review");
        assertThat(get("equipment-events/" + returned).get("rejectionCode").asString())
                .isEqualTo("wrong_holder");
        post(
                "admin/corrections",
                Map.of(
                        "targetUri",
                        effectiveDecision,
                        "targetVersion",
                        1,
                        "action",
                        "replace",
                        "reason",
                        "Review complete",
                        "replacement",
                        Map.of("outcome", "accepted")));
        assertThat(get("usage-intervals/" + checkout).get("returnEventId").asString())
                .isEqualTo(returned.toString());
        raw("PUT", "equipment-events/" + checkout, checkoutBody, "device", null, 200);
        raw("PUT", "equipment-events/" + checkout, returnBody, "device", null, 409);
        String measurePath = "/api/v1/equipment-events/" + telemetry + "/measurement";
        var change =
                post(
                        "admin/corrections",
                        Map.of(
                                "targetUri",
                                measurePath,
                                "targetVersion",
                                0,
                                "action",
                                "replace",
                                "reason",
                                "Transcription error",
                                "replacement",
                                Map.of("chargePercent", 44, "onBase", true)));
        assertThat(change.get("beforeValue").get("charge_percent").asInt()).isEqualTo(45);
        assertThat(get("equipment-events/" + checkout).get("rejectionCode").asString())
                .isEqualTo("charge_below_minimum");
        assertThat(get("equipment-events/" + returned).get("rejectionCode").asString())
                .isEqualTo("wrong_holder");
        raw("GET", "usage-intervals/" + checkout, null, bearer, null, 404);
        var event = get("equipment-events/" + telemetry);
        var audit =
                post(
                        "admin/corrections",
                        Map.of(
                                "targetUri",
                                "/api/v1/equipment-events/" + telemetry,
                                "targetVersion",
                                event.get("version").asLong(),
                                "action",
                                "delete",
                                "reason",
                                "Duplicate device observation"));
        assertThat(audit.get("beforeValue").get("decisions").size()).isPositive();
        raw(
                "PUT",
                "equipment-events/" + telemetry,
                Map.of("eventType", "telemetry", "occurredAt", start, "measurement", measurement),
                "device",
                null,
                410);
    }

    @Test
    void replayUsesHistoricalReservationsAndIgnoresDiagnosticCharge() throws Exception {
        var fleet = fleet();
        var at = fleet.start();
        var doctor = createDoctor();
        var reservation =
                raw(
                        "POST",
                        "reservations",
                        Map.of(
                                "equipmentItemId",
                                fleet.item(),
                                "startsAt",
                                at,
                                "endsAt",
                                at.plusSeconds(60)),
                        doctor,
                        null,
                        201);
        var reservationPath = "reservations/" + reservation.get("id").asLong();
        raw(
                "PUT",
                reservationPath,
                Map.of("startsAt", at.plusSeconds(90), "endsAt", at.plusSeconds(120)),
                doctor,
                "0",
                200);
        raw("DELETE", reservationPath, null, doctor, "1", 204);
        Instant bookedAt = Instant.parse(reservation.get("createdAt").asString());
        var checkout = uuid();
        raw(
                "PUT",
                "equipment-events/" + uuid(),
                Map.of(
                        "eventType",
                        "ble_diagnostic",
                        "occurredAt",
                        at,
                        "deviceIdentifier",
                        fleet.deviceIdentifier(),
                        "measurement",
                        Map.of("chargePercent", 99, "onBase", true)),
                bearer,
                null,
                201);
        assertThat(
                        get("equipment-items/" + fleet.item() + "/readiness?at=" + at)
                                .get("reasons")
                                .toString())
                .contains("telemetry_missing");
        raw(
                "PUT",
                "equipment-events/" + uuid(),
                Map.of(
                        "eventType",
                        "telemetry",
                        "occurredAt",
                        at,
                        "measurement",
                        Map.of("chargePercent", 90, "onBase", true)),
                "device",
                null,
                201);
        var observed =
                raw(
                        "PUT",
                        "equipment-events/" + checkout,
                        Map.of(
                                "eventType",
                                "checkout",
                                "occurredAt",
                                bookedAt,
                                "badgeUid",
                                fleet.badge()),
                        "device",
                        null,
                        201);
        assertThat(observed.get("rejectionCode").asString()).isEqualTo("reserved_for_other");
        var unknown =
                raw(
                        "PUT",
                        "equipment-events/" + uuid(),
                        Map.of(
                                "eventType",
                                "checkout",
                                "occurredAt",
                                at.plusSeconds(1),
                                "badgeUid",
                                "010099"),
                        "device",
                        null,
                        201);
        assertThat(unknown.get("rejectionCode").asString()).isEqualTo("unmatched_badge");
    }

    @Test
    void concurrentBookingsAndInspectionCompletion() throws Exception {
        String uid = uuid().toString().replace("-", "");
        long id =
                post(
                                "equipment-items",
                                Map.of(
                                        "inventoryNumber",
                                        uuid(),
                                        "name",
                                        "Chair",
                                        "nfcTagUid",
                                        uid,
                                        "inspectionIntervalDays",
                                        30))
                        .get("id")
                        .asLong();
        var at = Instant.now().plusSeconds(60);
        var booking = Map.of("equipmentItemId", id, "startsAt", at, "endsAt", at.plusSeconds(60));
        assertThat(raw("POST", "reservations", booking, bearer, null, 409).get("code").asString())
                .isEqualTo("inspection_required");
        var examination =
                get("inspections?equipmentItemId=" + id + "&completed=false")
                        .get("items")
                        .get(0)
                        .get("id")
                        .asLong();
        var results =
                concurrently(
                        () ->
                                perform(
                                        "PUT",
                                        "inspections/" + examination + "/completion",
                                        null,
                                        bearer,
                                        null));
        assertThat(results)
                .extracting(MockHttpServletResponse::getStatus)
                .containsExactly(200, 200);
        assertThat(json.readTree(results.get(0).getContentAsByteArray()))
                .isEqualTo(json.readTree(results.get(1).getContentAsByteArray()));
        assertThat(concurrently(() -> perform("POST", "reservations", booking, bearer, null)))
                .extracting(MockHttpServletResponse::getStatus)
                .containsExactlyInAnyOrder(201, 409);
        assertThat(
                        get("inspections?equipmentItemId=" + id + "&completed=false")
                                .get("total")
                                .asInt())
                .isOne();
    }

    @Test
    void rotatesAndRevokesDeviceCredentials() throws Exception {
        var fleet = fleet();
        String credentials = "iot-modules/" + fleet.module() + "/credentials";
        var active = get(credentials + "?active=true").get("items").get(0);
        long originalId = active.get("credentialId").asLong();
        raw("POST", credentials, Map.of(), bearer, null, 409);
        var replacement = post(credentials, Map.of("expectedActiveId", originalId));
        var path = "equipment-events/" + uuid();
        var observation = Map.of("eventType", "dock_arrival", "occurredAt", fleet.start());
        raw("PUT", path, observation, "device", null, 401);
        device = replacement.get("secret").asString();
        assertThat(
                        raw(
                                        "PUT",
                                        path,
                                        Map.of(
                                                "eventType",
                                                "dock_arrival",
                                                "occurredAt",
                                                Instant.now().plusSeconds(180)),
                                        "device",
                                        null,
                                        400)
                                .get("code")
                                .asString())
                .isEqualTo("invalid_request");
        raw("PUT", path, observation, "device", null, 201);
        long replacementId = replacement.get("credential").get("credentialId").asLong();
        raw("DELETE", credentials + "/" + replacementId, null, bearer, "0", 204);
        raw("PUT", path, observation, "device", null, 401);
        assertThat(get(credentials + "?active=true").get("total").asInt()).isZero();
    }

    private static <T> List<T> concurrently(Callable<T> request) throws Exception {
        var gate = new CountDownLatch(2);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<T> both =
                    () -> {
                        gate.countDown();
                        if (!gate.await(5, TimeUnit.SECONDS))
                            throw new TimeoutException("Requests did not reach the gate.");
                        return request.call();
                    };
            var first = workers.submit(both);
            var second = workers.submit(both);
            return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
    }

    @Test
    void bookingAndRepairLifecycle() throws Exception {
        var item =
                post(
                        "equipment-items",
                        Map.of(
                                "inventoryNumber",
                                uuid(),
                                "name",
                                "Chair",
                                "nfcTagUid",
                                "aa" + uuid().toString().replace("-", ""),
                                "inspectionIntervalDays",
                                30));
        long id = item.get("id").asLong();
        long inspection = get("inspections?equipmentItemId=" + id + "&completed=false")
                .get("items").get(0).get("id").asLong();
        raw("PUT", "inspections/" + inspection + "/completion", null, bearer, null, 200);
        Instant start = Instant.now().plusSeconds(3600);
        var period =
                Map.of("equipmentItemId", id, "startsAt", start, "endsAt", start.plusSeconds(3600));
        var reservation = post("reservations", period);
        assertThat(raw("POST", "reservations", period, bearer, null, 409).get("code").asString())
                .isEqualTo("reservation_overlap");
        post(
                "reservations",
                Map.of(
                        "equipmentItemId",
                        id,
                        "startsAt",
                        start.plusSeconds(3600),
                        "endsAt",
                        start.plusSeconds(7200)));
        String path = "reservations/" + reservation.get("id").asLong();
        raw("DELETE", path, null, bearer, null, 428);
        raw("DELETE", path, null, bearer, "99", 412);
        raw("DELETE", path, null, bearer, "0", 204);
        post("reservations", period);
        UUID report = uuid();
        var defect =
                Map.of("equipmentItemId", id, "reportedAt", start, "description", "Loose footrest");
        raw("PUT", "defect-reports/" + report, defect, bearer, null, 201);
        raw("PUT", "defect-reports/" + report, defect, bearer, null, 200);
        post("defect-reports/" + report + "/photos", Map.of("objectKey", "private/" + uuid()));
        var repair =
                post(
                        "repair-requests",
                        Map.of("defectReportId", report, "generatedText", "Inspect fastener"));
        String repairPath = "repair-requests/" + repair.get("id").asLong();
        raw(
                "POST",
                repairPath + "/changes",
                Map.of("newDraftText", "Replace fastener"),
                bearer,
                "0",
                201);
        raw("POST", repairPath + "/changes", Map.of("newStatus", "approved"), bearer, "1", 201);
        var view = get(repairPath);
        assertThat(view.get("status").asString()).isEqualTo("approved");
        assertThat(view.get("currentText").asString()).isEqualTo("Replace fastener");
        raw("POST", repairPath + "/changes", Map.of("newStatus", "closed"), bearer, "2", 409);
        var reportView = get("defect-reports/" + report);
        raw(
                "POST",
                "admin/corrections",
                Map.of(
                        "targetUri",
                        "/api/v1/defect-reports/" + report,
                        "targetVersion",
                        reportView.get("version").asLong(),
                        "action",
                        "delete",
                        "reason",
                        "Dependent repair"),
                bearer,
                null,
                409);
        assertThat(get("defect-reports/" + report).get("photoCount").asInt()).isOne();
    }

    @Test
    void securityRotationOwnershipAndUnknownFields() throws Exception {
        raw("GET", "staff-accounts", null, null, null, 401);
        var tokens = createDoctorTokens();
        String access = tokens.get("accessToken").asString();
        raw("GET", "equipment-items", null, access, null, 200);
        raw("GET", "staff-accounts", null, access, null, 403);
        var refresh = Map.of("refreshToken", tokens.get("refreshToken").asString());
        var next = raw("POST", "auth/refresh", refresh, null, null, 200);
        raw("GET", "equipment-items", null, access, null, 401);
        raw("POST", "auth/refresh", refresh, null, null, 401);
        raw("GET", "equipment-items", null, next.get("accessToken").asString(), null, 401);
        raw(
                "POST",
                "reservations",
                Map.of(
                        "equipmentItemId",
                        1,
                        "staffAccountId",
                        2,
                        "startsAt",
                        Instant.now(),
                        "endsAt",
                        Instant.now()),
                bearer,
                null,
                400);
    }

    private String createDoctor() throws Exception {
        return createDoctorTokens().get("accessToken").asString();
    }

    private JsonNode createDoctorTokens() throws Exception {
        String name = "doctor" + uuid();
        String pw = uuid().toString();
        long id =
                post(
                                "staff-accounts",
                                Map.of("username", name, "password", pw, "displayName", "Doctor"))
                        .get("id")
                        .asLong();
        long role = get("roles?code=doctor").get("items").get(0).get("id").asLong();
        raw("PUT", "staff-accounts/" + id + "/roles/" + role, null, bearer, null, 201);
        raw("PUT", "staff-accounts/" + id + "/roles/" + role, null, bearer, null, 204);
        return raw(
                "POST", "auth/tokens", Map.of("username", name, "password", pw), null, null, 200);
    }
}
