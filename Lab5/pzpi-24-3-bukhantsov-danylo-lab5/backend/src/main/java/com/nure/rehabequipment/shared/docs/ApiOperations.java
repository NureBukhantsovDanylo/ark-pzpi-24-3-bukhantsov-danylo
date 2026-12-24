package com.nure.rehabequipment.shared.docs;

import java.util.Map;

final class ApiOperations {
    private static final String AT = "2027-01-12T09:00:00Z";
    private static final String END = "2027-01-12T10:00:00Z";
    private static final String ID = "51cbb939-6f05-467b-8685-7884e4646df4";

    record Notes(
            String permission,
            String description,
            int success,
            String request,
            int... otherStatuses) {}

    private static Notes notes(
            String permission, String description, int success, String request, int... other) {
        return new Notes(permission, description, success, request, other);
    }

    static Notes get(String id) {
        return NOTES.get(id);
    }

    private static final Map<String, Notes> NOTES =
            Map.ofEntries(
                    Map.entry("ingestEvent", notes("booking.manage or device key",
                            "Submit a staff or device event and return its durable disposition.", 200,
                            "{\"eventId\":\"" + ID + "\",\"type\":\"ISSUE\",\"equipmentItemId\":42,\"occurredAt\":\"" + AT + "\"}")),
                    Map.entry("ingestBatch", notes("booking.manage or device key",
                            "Replay timestamp-ordered events with an acknowledgement for each original ID.", 200,
                            "{\"events\":[{\"eventId\":\"" + ID + "\",\"type\":\"TELEMETRY\",\"equipmentItemId\":42,\"occurredAt\":\""
                                + AT + "\",\"measurement\":{\"chargePercent\":85,\"onBase\":true}}]}")),
                    Map.entry("synchronizeDevice", notes("device key",
                            "Refresh the device clock anchor, equipment assignment, badge whitelist and custody.", 200,
                            "{\"bootId\":\"" + ID + "\",\"uptimeMs\":1800}")),
                    Map.entry("uploadDefect", notes("maintenance.report",
                            "File a multipart defect report with private photos and generate a repair draft.", 201, null, 200, 409, 413)),
                    Map.entry("downloadPhoto", notes("maintenance.report",
                            "Download a private local photo attached to a visible defect report.", 200, null)),
                    Map.entry("generateRepairDraft", notes("maintenance.manage",
                            "Generate or retrieve the active repair draft for a report.", 200, null, 409)),
                    Map.entry("dueInspections", notes("maintenance.manage",
                            "List overdue and upcoming inspections for active equipment.", 200, null)),
                    Map.entry("reportDowntime", notes("history.read",
                            "Report the union of defect and overdue inspection periods within the requested window.", 200, null)),
                    Map.entry("reportUsage", notes("history.read",
                            "List usage intervals intersecting the requested window and their usage within it.", 200, null)),
                    Map.entry(
                            "login",
                            notes(
                                    "",
                                    "Issue a staff access token and a refresh token using local credentials.",
                                    200,
                                    "{\"username\":\"facility-admin\",\"password\":\"replace-with-your-password\"}",
                                    429)),
                    Map.entry(
                            "refresh",
                            notes(
                                    "",
                                    "Rotate a refresh token. Reuse revokes its session.",
                                    200,
                                    "{\"refreshToken\":\"replace-with-your-refresh-token\"}",
                                    429)),
                    Map.entry(
                            "logout",
                            notes(
                                    "staff",
                                    "Revoke the current staff session and its tokens.",
                                    204,
                                    null)),
                    Map.entry(
                            "password",
                            notes(
                                    "staff",
                                    "Change the caller's password and revoke all of their sessions.",
                                    204,
                                    "{\"currentPassword\":\"replace-with-your-password\",\"newPassword\":\"replace-with-a-new-password\"}")),
                    Map.entry(
                            "createStaff",
                            notes(
                                    "access.manage",
                                    "Create a staff account with a canonical username.",
                                    201,
                                    "{\"username\":\"technician\",\"displayName\":\"Duty technician\",\"password\":\"replace-with-initial-password\"}",
                                    409)),
                    Map.entry(
                            "editStaff",
                            notes(
                                    "access.manage",
                                    "Update the staff display name.",
                                    200,
                                    "{\"displayName\":\"Duty technician\"}",
                                    409)),
                    Map.entry(
                            "deactivateStaff",
                            notes(
                                    "access.manage",
                                    "Deactivate a staff account and revoke its sessions.",
                                    204,
                                    null,
                                    409)),
                    Map.entry(
                            "createRole",
                            notes(
                                    "access.manage",
                                    "Create a role with a stable code.",
                                    201,
                                    "{\"code\":\"coordinator\",\"nameUk\":\"Координатор\"}",
                                    409)),
                    Map.entry(
                            "renameRole",
                            notes(
                                    "access.manage",
                                    "Rename a role while retaining its code and grants.",
                                    200,
                                    "{\"nameUk\":\"Координатор\"}")),
                    Map.entry(
                            "deleteRole",
                            notes("access.manage", "Delete an unused role.", 204, null, 409)),
                    Map.entry(
                            "createPermission",
                            notes(
                                    "access.manage",
                                    "Register a permission code.",
                                    201,
                                    "{\"code\":\"fleet.read\",\"nameUk\":\"Перегляд обладнання\"}",
                                    409)),
                    Map.entry(
                            "renamePermission",
                            notes(
                                    "access.manage",
                                    "Update the label of a permission.",
                                    200,
                                    "{\"nameUk\":\"Перегляд обладнання\"}")),
                    Map.entry(
                            "deletePermission",
                            notes("access.manage", "Delete an unused permission.", 204, null, 409)),
                    Map.entry(
                            "grantStaffRole",
                            notes(
                                    "access.manage",
                                    "Grant a role. An existing grant returns 204.",
                                    201,
                                    null,
                                    204)),
                    Map.entry(
                            "revokeStaffRole",
                            notes("access.manage", "Revoke a staff role grant.", 204, null)),
                    Map.entry(
                            "grantRolePermission",
                            notes(
                                    "access.manage",
                                    "Grant a permission. An existing grant returns 204.",
                                    201,
                                    null,
                                    204)),
                    Map.entry(
                            "revokeRolePermission",
                            notes("access.manage", "Revoke a permission grant.", 204, null)),
                    Map.entry(
                            "registerBadge",
                            notes(
                                    "inventory.manage",
                                    "Register an NFC badge by UID.",
                                    201,
                                    "{\"uid\":\"0001\"}",
                                    409)),
                    Map.entry(
                            "retireBadge",
                            notes(
                                    "inventory.manage",
                                    "Retire a badge for future checkout.",
                                    204,
                                    null,
                                    409)),
                    Map.entry(
                            "assignBadge",
                            notes(
                                    "inventory.manage",
                                    "Assign a badge from the supplied instant and reconcile affected handovers.",
                                    201,
                                    "{\"badgeUid\":\"0001\",\"staffAccountId\":1,\"assignedAt\":\""
                                            + AT
                                            + "\"}",
                                    409)),
                    Map.entry(
                            "endBadgeAssignment",
                            notes(
                                    "inventory.manage",
                                    "Close the half-open badge assignment.",
                                    200,
                                    "{\"unassignedAt\":\"" + END + "\"}",
                                    409)),
                    Map.entry(
                            "registerEquipment",
                            notes(
                                    "inventory.manage",
                                    "Register equipment and schedule its first inspection.",
                                    201,
                                    "{\"inventoryNumber\":\"INV-42\",\"name\":\"Gait trainer\",\"nfcTagUid\":\"0010\",\"inspectionIntervalDays\":30}",
                                    409)),
                    Map.entry(
                            "editEquipment",
                            notes(
                                    "inventory.manage",
                                    "Edit the name, equipment tag or interval used for subsequent inspections.",
                                    200,
                                    "{\"name\":\"Gait trainer 42\",\"inspectionIntervalDays\":30}",
                                    409)),
                    Map.entry(
                            "retireEquipment",
                            notes(
                                    "inventory.manage",
                                    "Retire an item for future checkout and retain its history.",
                                    204,
                                    null,
                                    409)),
                    Map.entry(
                            "registerModule",
                            notes(
                                    "inventory.manage",
                                    "Register a module with a stable device UUID.",
                                    201,
                                    "{\"deviceIdentifier\":\"" + ID + "\"}",
                                    409)),
                    Map.entry(
                            "retireModule",
                            notes(
                                    "inventory.manage",
                                    "Retire a module and revoke its active device key.",
                                    204,
                                    null,
                                    409)),
                    Map.entry(
                            "assignModule",
                            notes(
                                    "inventory.manage",
                                    "Assign a module to equipment for an open-ended period.",
                                    201,
                                    "{\"moduleId\":1,\"equipmentItemId\":42,\"assignedAt\":\""
                                            + AT
                                            + "\"}",
                                    409)),
                    Map.entry(
                            "endModuleAssignment",
                            notes(
                                    "inventory.manage",
                                    "Close a module assignment while preserving resolvable historical events.",
                                    200,
                                    "{\"unassignedAt\":\"" + END + "\"}",
                                    409)),
                    Map.entry(
                            "issueCredential",
                            notes(
                                    "inventory.manage",
                                    "Issue or rotate a device key and return the secret once. Supply the current active credential ID when rotating.",
                                    201,
                                    "{}",
                                    409)),
                    Map.entry(
                            "revokeCredential",
                            notes("inventory.manage", "Revoke a module key.", 204, null, 409)),
                    Map.entry(
                            "setThreshold",
                            notes(
                                    "inventory.manage",
                                    "Set the effective charge threshold and evaluate affected history.",
                                    201,
                                    "{\"effectiveFrom\":\"" + AT + "\",\"minimumPercent\":45}",
                                    409)),
                    Map.entry(
                            "createReservation",
                            notes(
                                    "booking.manage",
                                    "Book equipment for the authenticated staff member. The end must follow the start, and active bookings for an item cannot overlap.",
                                    201,
                                    "{\"equipmentItemId\":42,\"startsAt\":\""
                                            + AT
                                            + "\",\"endsAt\":\""
                                            + END
                                            + "\"}",
                                    409)),
                    Map.entry(
                            "rescheduleReservation",
                            notes(
                                    "booking.manage",
                                    "Replace the reservation period and retain previous effective facts.",
                                    200,
                                    "{\"startsAt\":\"" + AT + "\",\"endsAt\":\"" + END + "\"}",
                                    409)),
                    Map.entry(
                            "cancelReservation",
                            notes(
                                    "booking.manage",
                                    "Cancel a reservation and release its slot.",
                                    204,
                                    null,
                                    409)),
                    Map.entry(
                            "scheduleInspection",
                            notes(
                                    "maintenance.manage",
                                    "Schedule a missing pending inspection.",
                                    201,
                                    "{\"equipmentItemId\":42,\"dueAt\":\"" + END + "\"}",
                                    409)),
                    Map.entry(
                            "rescheduleInspection",
                            notes(
                                    "maintenance.manage",
                                    "Change a pending inspection's due date.",
                                    200,
                                    "{\"dueAt\":\"" + END + "\"}",
                                    409)),
                    Map.entry(
                            "completeInspection",
                            notes(
                                    "maintenance.manage",
                                    "Complete an inspection once and schedule its successor from completion.",
                                    200,
                                    null,
                                    409)),
                    Map.entry(
                            "submitEvent",
                            notes(
                                    "maintenance.report",
                                    "Submit hardware events with a module key or a BLE diagnostic as staff. Identical delivery returns 200. A recorded rejected handover still returns 201.",
                                    201,
                                    "{\"eventType\":\"telemetry\",\"occurredAt\":\""
                                            + AT
                                            + "\",\"measurement\":{\"chargePercent\":75,\"onBase\":true}}",
                                    200,
                                    409,
                                    410)),
                    Map.entry(
                            "measurement",
                            notes(
                                    "history.read",
                                    "Read the telemetry or diagnostic measurement for an event.",
                                    200,
                                    null)),
                    Map.entry(
                            "readiness",
                            notes(
                                    "inventory.read",
                                    "Evaluate custody, reservations, inspection and charge for the caller at the supplied instant.",
                                    200,
                                    null)),
                    Map.entry(
                            "submitDefect",
                            notes(
                                    "maintenance.report",
                                    "Submit an offline-capable defect report under a stable UUID. Identical delivery returns 200.",
                                    201,
                                    "{\"equipmentItemId\":42,\"reportedAt\":\""
                                            + AT
                                            + "\",\"description\":\"Loose footrest\"}",
                                    200,
                                    409,
                                    410)),
                    Map.entry(
                            "editDefect",
                            notes(
                                    "maintenance.report",
                                    "Edit the description of an existing defect report.",
                                    200,
                                    "{\"description\":\"Loose left footrest\"}",
                                    409)),
                    Map.entry(
                            "registerPhoto",
                            notes(
                                    "maintenance.report",
                                    "Associate an existing private object key with the defect.",
                                    201,
                                    "{\"objectKey\":\"private/defects/footrest.jpg\"}",
                                    409)),
                    Map.entry(
                            "createRepair",
                            notes(
                                    "maintenance.manage",
                                    "Create a repair draft from supplied text. A new attempt can follow a rejection.",
                                    201,
                                    "{\"defectReportId\":\""
                                            + ID
                                            + "\",\"generatedText\":\"Inspect the footrest fastener.\"}",
                                    409)),
                    Map.entry(
                            "reviseRepair",
                            notes(
                                    "maintenance.manage",
                                    "Append a draft edit or a status transition. Approval and rejection also require repair.approve. If-Match applies to the repair request.",
                                    201,
                                    "{\"newDraftText\":\"Replace the loose fastener.\"}",
                                    409)),
                    Map.entry(
                            "correctHistory",
                            notes(
                                    "history.correct",
                                    "Replace or physically delete historical data with an explanation, audit evidence and replay in one transaction.",
                                    201,
                                    "{\"targetUri\":\"/api/v1/equipment-events/"
                                            + ID
                                            + "/measurement\",\"targetVersion\":0,\"action\":\"replace\",\"reason\":\"Corrected reading\",\"replacement\":{\"chargePercent\":75,\"onBase\":true}}",
                                    409)),
                    Map.entry(
                            "getSettings",
                            notes(
                                    "access.manage",
                                    "Read the current runtime system parameters and their optimistic lock version.",
                                    200,
                                    null)),
                    Map.entry(
                            "updateSettings",
                            notes(
                                    "access.manage",
                                    "Update runtime operational parameters with optimistic concurrency control and audit logging.",
                                    200,
                                    "{\"inspectionUpcomingDays\":7,\"maxFutureSkewSeconds\":120,\"readinessCacheEnabled\":true,\"authRateLimitPerMinute\":30}")),
                    Map.entry(
                            "createCheckoutPolicy",
                            notes(
                                    "access.manage",
                                    "Register a new telemetry max-age policy from the supplied instant and replay affected equipment history.",
                                    201,
                                    "{\"effectiveFrom\":\""
                                            + AT
                                            + "\",\"telemetryMaxAgeSeconds\":43200}",
                                    409)),
                    Map.entry(
                            "getServerLogs",
                            notes(
                                    "access.manage",
                                    "Inspect recent server application logs from the in-memory ring buffer filtered by level, request ID or logger.",
                                    200,
                                    null)),
                    Map.entry(
                            "getActivitySummary",
                            notes(
                                    "access.manage",
                                    "Retrieve system-wide activity and health counters for the requested time window.",
                                    200,
                                    null)));
}
