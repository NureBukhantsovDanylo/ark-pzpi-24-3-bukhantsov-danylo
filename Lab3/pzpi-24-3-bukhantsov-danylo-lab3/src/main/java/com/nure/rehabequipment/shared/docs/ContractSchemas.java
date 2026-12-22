package com.nure.rehabequipment.shared.docs;

import com.nure.rehabequipment.maintenance.entity.RepairStatus;
import com.nure.rehabequipment.maintenance.service.CorrectionTarget;

import io.swagger.v3.core.converter.*;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.*;

import java.math.BigDecimal;
import java.util.*;

final class ContractSchemas {
    private ContractSchemas() {}

    static void apply(Components components) {
        components.addSchemas("Problem", problem());
        repair(components);
        corrections(components);
        events(components);
        responseFields(components);
    }

    static Schema<?> ref(String name) {
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    static ObjectSchema page(String view) {
        var page = new ObjectSchema();
        page.addProperty("items", new ArraySchema().items(ref(view)));
        page.addProperty("page", new IntegerSchema().minimum(BigDecimal.ZERO));
        page.addProperty(
                "size",
                new IntegerSchema().minimum(BigDecimal.ONE).maximum(BigDecimal.valueOf(100)));
        page.addProperty("total", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO));
        page.setRequired(List.of("items", "page", "size", "total"));
        return page;
    }

    private static Schema<?> problem() {
        var error = new ObjectSchema();
        error.addProperty("field", new StringSchema());
        error.addProperty("message", new StringSchema());
        error.setRequired(List.of("field", "message"));
        var schema = new ObjectSchema();
        schema.addProperty("type", new StringSchema().format("uri"));
        schema.addProperty("title", new StringSchema());
        schema.addProperty("status", new IntegerSchema());
        schema.addProperty("detail", new StringSchema());
        schema.addProperty("instance", new StringSchema().format("uri-reference"));
        schema.addProperty("code", new StringSchema());
        schema.addProperty("errors", new ArraySchema().items(error));
        schema.setRequired(List.of("type", "title", "status", "detail", "instance", "code"));
        return schema;
    }

    private static void events(Components components) {
        var variants = new LinkedHashMap<String, List<String>>();
        variants.put("Handover", List.of("checkout", "return_to_stock"));
        variants.put(
                "Observation",
                List.of(
                        "dock_arrival",
                        "dock_departure",
                        "charging_started",
                        "unauthorized_movement"));
        variants.put("Telemetry", List.of("telemetry"));
        variants.put("Diagnostic", List.of("ble_diagnostic"));
        var discriminator = new Discriminator().propertyName("eventType");
        var mapping = new LinkedHashMap<String, String>();
        var union = new ComposedSchema();
        for (var variant : variants.entrySet()) {
            String name = variant.getKey();
            var shape = new ObjectSchema();
            var labels = new StringSchema();
            labels.setEnum(variant.getValue());
            shape.addProperty("eventType", labels);
            shape.addProperty("occurredAt", new DateTimeSchema());
            if (name.equals("Handover"))
                shape.addProperty("badgeUid", new StringSchema().pattern("^(?:[0-9a-f]{2})+$"));
            if (Set.of("Telemetry", "Diagnostic").contains(name))
                shape.addProperty("measurement", ref("Measurement"));
            if (name.equals("Diagnostic")) shape.addProperty("deviceIdentifier", new UUIDSchema());
            requiredClosed(shape);
            components.addSchemas(name, shape);
            union.addOneOfItem(ref(name));
            for (String label : variant.getValue())
                mapping.put(label, "#/components/schemas/" + name);
        }
        discriminator.setMapping(mapping);
        union.setDiscriminator(discriminator);
        components.addSchemas("EventSubmit", union);
    }

    private static void repair(Components components) {
        var status = new ObjectSchema();
        status.addProperty(
                "newStatus",
                OpenApiConfig.enumSchema(
                        RepairStatus.approved,
                        RepairStatus.rejected,
                        RepairStatus.in_repair,
                        RepairStatus.closed));
        status.addProperty("newDraftText", nullValue());
        status.setRequired(List.of("newStatus"));
        status.setAdditionalProperties(false);
        var draft = new ObjectSchema();
        var input = new StringSchema().pattern(".*\\S.*");
        input.setMaxLength(65535);
        draft.addProperty("newDraftText", input);
        draft.addProperty("newStatus", nullValue());
        draft.setRequired(List.of("newDraftText"));
        draft.setAdditionalProperties(false);
        components.addSchemas("RepairStatusChange", status);
        components.addSchemas("RepairDraftEdit", draft);
        components.addSchemas(
                "RepairChangeCreate",
                new ComposedSchema()
                        .addOneOfItem(ref("RepairStatusChange"))
                        .addOneOfItem(ref("RepairDraftEdit")));
    }

    private static void corrections(Components components) {
        var union = new ComposedSchema();
        var delete = correction("delete");
        var targets = new ComposedSchema();
        for (var target : CorrectionTarget.values()) {
            targets.addAnyOfItem(new StringSchema().pattern(target.uriPattern()));
            String replacement = register(components, target.body);
            var replace = correction("replace");
            replace.addProperty("targetUri", new StringSchema().pattern(target.uriPattern()));
            replace.addProperty("replacement", ref(replacement));
            requiredClosed(replace);
            String name = "Replace" + target.name() + "Correction";
            components.addSchemas(name, replace);
            union.addOneOfItem(ref(name));
        }
        delete.addProperty("targetUri", targets);
        requiredClosed(delete);
        delete.addProperty("replacement", nullValue());
        components.addSchemas("DeleteCorrection", delete);
        union.addOneOfItem(ref("DeleteCorrection"));
        components.addSchemas("CorrectionCreate", union);
    }

    private static String register(Components components, Class<?> type) {
        String name = type.getSimpleName();
        if (type.getName().endsWith(".EventSubmit")) return name;
        var resolved =
                ModelConverters.getInstance()
                        .resolveAsResolvedSchema(new AnnotatedType(type).resolveAsRef(true));
        resolved.referencedSchemas.forEach(components::addSchemas);
        components.getSchemas().get(name).setAdditionalProperties(false);
        return name;
    }

    private static ObjectSchema correction(String action) {
        var shape = new ObjectSchema();
        var value = new StringSchema();
        value.setEnum(List.of(action));
        shape.addProperty("action", value);
        shape.addProperty(
                "targetVersion", new IntegerSchema().format("int64").minimum(BigDecimal.ZERO));
        var reason = new StringSchema().pattern(".*\\S.*");
        reason.setMaxLength(2048);
        shape.addProperty("reason", reason);
        return shape;
    }

    private static Schema<?> nullValue() {
        var schema = new StringSchema();
        schema.setNullable(true);
        schema.setEnum(Collections.singletonList(null));
        return schema;
    }

    private static void requiredClosed(ObjectSchema shape) {
        shape.setRequired(List.copyOf(shape.getProperties().keySet()));
        shape.setAdditionalProperties(false);
    }

    private static void responseFields(Components components) {
        var optional =
                Map.ofEntries(
                        Map.entry("StaffView", Set.of("deactivatedAt")),
                        Map.entry("BadgeView", Set.of("retiredAt")),
                        Map.entry("BadgeAssignmentView", Set.of("unassignedAt")),
                        Map.entry("EquipmentView", Set.of("retiredAt")),
                        Map.entry("ModuleView", Set.of("retiredAt")),
                        Map.entry("ModuleAssignmentView", Set.of("unassignedAt")),
                        Map.entry("CredentialView", Set.of("revokedAt")),
                        Map.entry("ReservationView", Set.of("cancelledAt")),
                        Map.entry("InspectionView", Set.of("completedAt", "completedByStaffId")),
                        Map.entry("DefectView", Set.of("resolvedAt")),
                        Map.entry("PhotoView", Set.of("contentType")),
                        Map.entry("UsageView", Set.of("returnedAt")),
                        Map.entry(
                                "EventView",
                                Set.of(
                                        "equipmentItemId",
                                        "moduleId",
                                        "reportedByStaffId",
                                        "badgeAssignmentId",
                                        "unmatchedBadgeUid",
                                        "outcome",
                                        "rejectionCode",
                                        "bootId",
                                        "bootSequence",
                                        "uptimeMs",
                                        "ntpSynced",
                                        "suppliedTimestamp")),
                        Map.entry("DecisionView", Set.of("rejectionCode")),
                        Map.entry(
                                "MeasurementView",
                                Set.of(
                                        "chargingDetected",
                                        "batteryVoltageMv",
                                        "chargingCurrentMa",
                                        "bufferedEventCount")),
                        Map.entry("UsageIntervalView", Set.of("returnEventId", "returnedAt")),
                        Map.entry(
                                "ReadinessView",
                                Set.of(
                                        "minimumPercent",
                                        "chargePercent",
                                        "telemetryAt",
                                        "inspectionDueAt",
                                        "holderStaffId",
                                        "observedAt",
                                        "onBase",
                                        "status")),
                        Map.entry("RepairChangeView", Set.of("newStatus", "newDraftText")),
                        Map.entry("CorrectionView", Set.of("afterValue")),
                        Map.entry("SystemSettingsView", Set.of("updatedByStaffId")),
                        Map.entry("CheckoutPolicyView", Set.of("effectiveFrom", "createdByStaffId")),
                        Map.entry("AuditLogView", Set.of("actorStaffId", "requestId")),
                        Map.entry("RejectedEventView", Set.of("decisionNo")),
                        Map.entry("ServerLogEntryView", Set.of("requestId")));
        components
                .getSchemas()
                .forEach(
                        (name, schema) -> {
                            if (schema.getProperties() == null) return;
                            if (name.endsWith("View")
                                    || Set.of("IssuedCredential", "TokenPair").contains(name)) {
                                schema.setRequired(
                                        schema.getProperties().keySet().stream().sorted().toList());
                                for (String field : optional.getOrDefault(name, Set.of())) {
                                    Schema<?> property =
                                            (Schema<?>) schema.getProperties().get(field);
                                    if (property != null) property.setNullable(true);
                                }
                            } else if (schema.getType() != null
                                    && schema.getType().equals("object")
                                    && !name.equals("Problem")) {
                                schema.setAdditionalProperties(false);
                            }
                        });
    }
}
