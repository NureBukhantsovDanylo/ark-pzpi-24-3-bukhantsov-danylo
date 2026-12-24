package com.nure.rehabequipment.maintenance.service;

import com.nure.rehabequipment.events.dto.EventSubmit;
import com.nure.rehabequipment.maintenance.dto.CorrectionBodies.*;
import com.nure.rehabequipment.shared.*;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

public enum CorrectionTarget {
    BadgeAssignment(
            "badge-assignments/{id}",
            "badge_assignments",
            "id",
            "id",
            BadgeAssignmentReplacement.class),
    ModuleAssignment(
            "iot-module-assignments/{id}",
            "iot_module_assignments",
            "id",
            "id",
            ModuleAssignmentReplacement.class),
    Threshold(
            "equipment-items/{equipmentId}/charge-thresholds/{effectiveFrom}",
            "charge_thresholds",
            "equipment_item_id effective_from",
            "id time",
            ThresholdReplacement.class),
    Credential(
            "iot-modules/{moduleId}/credentials/{id}",
            "iot_module_credentials",
            "iot_module_id id",
            "id id",
            CredentialReplacement.class),
    Reservation("reservations/{id}", "reservations", "id", "id", ReservationReplacement.class),
    Inspection("inspections/{id}", "inspections", "id", "id", InspectionReplacement.class),
    Event("equipment-events/{eventId}", "equipment_events", "id", "uuid", EventSubmit.class),
    Decision(
            "equipment-events/{eventId}/decisions/{decisionNo}",
            "event_decisions",
            "event_id decision_no",
            "uuid number",
            DecisionReplacement.class),
    Measurement(
            "equipment-events/{eventId}/measurement",
            "event_measurements",
            "event_id",
            "uuid",
            MeasurementReplacement.class),
    Defect("defect-reports/{reportId}", "defect_reports", "id", "uuid", DefectReplacement.class),
    Photo(
            "defect-reports/{reportId}/photos/{id}",
            "defect_photos",
            "defect_report_id id",
            "uuid id",
            PhotoReplacement.class),
    Repair("repair-requests/{id}", "repair_requests", "id", "id", RepairReplacement.class),
    RepairChange(
            "repair-requests/{repairId}/changes/{revisionNo}",
            "repair_changes",
            "repair_request_id revision_no",
            "id number",
            RepairChangeReplacement.class);
    public final String template, table;
    public final Class<?> body;
    private final String[] keys, types;
    private final Pattern pattern;

    CorrectionTarget(String path, String table, String keys, String types, Class<?> body) {
        this.template = "/api/v1/" + path;
        this.table = table;
        this.body = body;
        this.keys = keys.split(" ");
        this.types = types.split(" ");
        pattern = Pattern.compile(template.replaceAll("\\{\\w+\\}", "([^/]+)"));
    }

    record Match(CorrectionTarget target, Map<String, Object> keys, String predicate) {}

    public String uriPattern() {
        return "^" + pattern.pattern() + "$";
    }

    static Match resolve(String uri) {
        for (var target : values()) {
            var match = target.pattern.matcher(uri);
            if (!match.matches()) continue;
            var keyValues = new LinkedHashMap<String, Object>();
            var conditions = new ArrayList<String>();
            try {
                for (int i = 0; i < target.keys.length; i++) {
                    String value = match.group(i + 1);
                    Object parsed =
                            switch (target.types[i]) {
                                case "uuid" -> UUID.fromString(value);
                                case "time" -> Times.sql(Times.micro(Instant.parse(value)));
                                case "number" -> ReadService.integer(value, 1, Integer.MAX_VALUE);
                                default -> {
                                    long key = Long.parseLong(value);
                                    if (key <= 0) throw new IllegalArgumentException();
                                    yield key;
                                }
                            };
                    keyValues.put("key" + i, parsed);
                    conditions.add("x." + target.keys[i] + "=:key" + i);
                }
            } catch (RuntimeException e) {
                throw ApiException.bad("Invalid correction target key.");
            }
            return new Match(target, keyValues, String.join(" and ", conditions));
        }
        throw ApiException.bad("Unsupported historical resource URI.");
    }
}
