package com.nure.rehabequipment.shared;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.admin.dto.AdminDtos.*;
import com.nure.rehabequipment.events.dto.EventsDtos.*;
import com.nure.rehabequipment.events.repository.UsageIntervalQueryRepository;
import com.nure.rehabequipment.inventory.dto.InventoryDtos.*;
import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.scheduling.dto.SchedulingDtos.*;

import java.util.*;
import java.util.stream.*;

public enum Resource {
    Staff(
            "staff-accounts",
            "id",
            "access.manage",
            StaffView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.username as "username",
        x.display_name as "displayName",
        x.deactivated_at as "deactivatedAt",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from staff_accounts x
        """,
            filter("username", "s", "r.\"username\" = :username"),
            filter("active", "b", "(r.\"deactivatedAt\" is null) = :active"),
            filter(
                    "roleId",
                    "L",
                    "exists (select 1 from staff_roles g where g.staff_account_id=r.\"id\" and g.role_id=:roleId)")),
    Role(
            "roles",
            "id",
            "access.manage",
            RoleView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.code as "code",
        x.name_uk as "nameUk",
        x.version as "version"
        from roles x
        """,
            filter("code", "s", "r.\"code\" = :code")),
    Permission(
            "permissions",
            "id",
            "access.manage",
            PermissionView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.code as "code",
        x.name_uk as "nameUk",
        x.version as "version"
        from permissions x
        """,
            filter("code", "s", "r.\"code\" = :code")),
    StaffRole(
            "staff-accounts/{staffId}/roles",
            "roleId",
            "access.manage",
            StaffRoleView.class,
            "staffAccountId",
            "staff_accounts",
            """
        select
        x.staff_account_id as "staffAccountId",
        x.role_id as "roleId",
        r.code as "code",
        x.granted_at as "grantedAt",
        x.version as "version"
        from staff_roles x join roles r on r.id=x.role_id
        """,
            filter("code", "s", "r.\"code\" = :code")),
    RolePermission(
            "roles/{roleId}/permissions",
            "permissionId",
            "access.manage",
            RolePermissionView.class,
            "roleId",
            "roles",
            """
        select
        x.role_id as "roleId",
        x.permission_id as "permissionId",
        p.code as "code",
        x.version as "version"
        from role_permissions x join permissions p on p.id=x.permission_id
        """,
            filter("code", "s", "r.\"code\" = :code")),
    Badge(
            "badges",
            "uid",
            "inventory.manage",
            BadgeView.class,
            "",
            "",
            """
        select
        encode(x.uid,'hex') as "uid",
        x.retired_at as "retiredAt",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from nfc_badges x
        """,
            filter("retired", "b", "(r.\"retiredAt\" is not null) = :retired")),
    BadgeAssignment(
            "badge-assignments",
            "id",
            "inventory.manage",
            BadgeAssignmentView.class,
            "",
            "",
            """
        select
        x.id as "id",
        encode(x.badge_uid,'hex') as "badgeUid",
        x.staff_account_id as "staffAccountId",
        x.assigned_at as "assignedAt",
        x.unassigned_at as "unassignedAt",
        x.version as "version"
        from badge_assignments x
        """,
            filter("badgeUid", "h", "r.\"badgeUid\" = :badgeUid"),
            filter("staffAccountId", "L", "r.\"staffAccountId\" = :staffAccountId"),
            filter("at", "t", "tstzrange(r.\"assignedAt\",r.\"unassignedAt\",'[)') @> :at")),
    Equipment(
            "equipment-items",
            "id",
            "inventory.read",
            EquipmentView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.inventory_number as "inventoryNumber",
        x.name as "name",
        encode(x.nfc_tag_uid,'hex') as "nfcTagUid",
        x.inspection_interval_days as "inspectionIntervalDays",
        x.retired_at as "retiredAt",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from equipment_items x
        """,
            filter("inventoryNumber", "s", "r.\"inventoryNumber\" = :inventoryNumber"),
            filter("nfcTagUid", "h", "r.\"nfcTagUid\" = :nfcTagUid"),
            filter("retired", "b", "(r.\"retiredAt\" is not null) = :retired")),
    Threshold(
            "equipment-items/{equipmentId}/charge-thresholds",
            "effectiveFrom",
            "inventory.read",
            ThresholdView.class,
            "equipmentItemId",
            "equipment_items",
            """
        select
        x.equipment_item_id as "equipmentItemId",
        x.effective_from as "effectiveFrom",
        x.minimum_percent as "minimumPercent",
        x.created_at as "createdAt",
        x.version as "version"
        from charge_thresholds x
        """,
            filter("from", "t", "r.\"effectiveFrom\" >= :from"),
            filter("to", "t", "r.\"effectiveFrom\" < :to")),
    Module(
            "iot-modules",
            "id",
            "inventory.manage",
            ModuleView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.device_identifier as "deviceIdentifier",
        x.retired_at as "retiredAt",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from iot_modules x
        """,
            filter("deviceIdentifier", "u", "r.\"deviceIdentifier\" = :deviceIdentifier"),
            filter("retired", "b", "(r.\"retiredAt\" is not null) = :retired")),
    ModuleAssignment(
            "iot-module-assignments",
            "id",
            "inventory.manage",
            ModuleAssignmentView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.iot_module_id as "moduleId",
        x.equipment_item_id as "equipmentItemId",
        x.assigned_at as "assignedAt",
        x.unassigned_at as "unassignedAt",
        x.version as "version"
        from iot_module_assignments x
        """,
            filter("moduleId", "L", "r.\"moduleId\" = :moduleId"),
            filter("equipmentItemId", "L", "r.\"equipmentItemId\" = :equipmentItemId"),
            filter("at", "t", "tstzrange(r.\"assignedAt\",r.\"unassignedAt\",'[)') @> :at")),
    Credential(
            "iot-modules/{moduleId}/credentials",
            "credentialId",
            "inventory.manage",
            CredentialView.class,
            "moduleId",
            "iot_modules",
            """
        select
        x.id as "credentialId",
        x.iot_module_id as "moduleId",
        x.created_at as "createdAt",
        x.revoked_at as "revokedAt",
        x.version as "version"
        from iot_module_credentials x
        """,
            filter("active", "b", "(r.\"revokedAt\" is null) = :active")),
    Reservation(
            "reservations",
            "id",
            "booking.manage",
            ReservationView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.equipment_item_id as "equipmentItemId",
        x.staff_account_id as "staffAccountId",
        x.starts_at as "startsAt",
        x.ends_at as "endsAt",
        x.cancelled_at as "cancelledAt",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from reservations x
        """,
            filter("equipmentItemId", "L", "r.\"equipmentItemId\" = :equipmentItemId"),
            filter("staffAccountId", "L", "r.\"staffAccountId\" = :staffAccountId"),
            filter("cancelled", "b", "(r.\"cancelledAt\" is not null) = :cancelled"),
            filter("from", "t", "r.\"endsAt\" > :from"),
            filter("to", "t", "r.\"startsAt\" < :to")),
    Inspection(
            "inspections",
            "id",
            "inventory.read",
            InspectionView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.equipment_item_id as "equipmentItemId",
        x.due_at as "dueAt",
        x.completed_at as "completedAt",
        x.completed_by_staff_id as "completedByStaffId",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from inspections x
        """,
            filter("equipmentItemId", "L", "r.\"equipmentItemId\" = :equipmentItemId"),
            filter("completed", "b", "(r.\"completedAt\" is not null) = :completed"),
            filter("dueFrom", "t", "r.\"dueAt\" >= :dueFrom"),
            filter("dueTo", "t", "r.\"dueAt\" < :dueTo")),
    Event(
            "equipment-events",
            "eventId",
            "history.read",
            EventView.class,
            "",
            "",
            """
        select
        x.id as "eventId",
        coalesce(a.equipment_item_id,x.staff_equipment_id,ble.equipment_item_id) as "equipmentItemId",
        x.event_type as "eventType",
        x.occurred_at as "occurredAt",
        x.received_at as "receivedAt",
        x.updated_at as "updatedAt",
        x.source_module_id as "moduleId",
        x.reported_by_staff_id as "reportedByStaffId",
        x.badge_assignment_id as "badgeAssignmentId",
        encode(x.unmatched_badge_uid,'hex') as "unmatchedBadgeUid",
        d.outcome as "outcome",
        d.rejection_code as "rejectionCode",
        x.boot_id as "bootId",
        x.boot_sequence as "bootSequence",
        x.uptime_ms as "uptimeMs",
        x.ntp_synced as "ntpSynced",
        x.supplied_timestamp as "suppliedTimestamp",
        x.time_quality as "timeQuality",
        x.version as "version"
        from equipment_events x left join iot_module_assignments a on a.id=x.iot_module_assignment_id left join lateral (select equipment_item_id from iot_module_assignments m where m.iot_module_id=x.iot_module_id and tstzrange(m.assigned_at,m.unassigned_at,'[)') @> x.occurred_at) ble on true left join lateral (select outcome,rejection_code from event_decisions d where d.event_id=x.id order by decision_no desc limit 1) d on true
        """,
            filter("equipmentItemId", "L", "r.\"equipmentItemId\" = :equipmentItemId"),
            filter("moduleId", "L", "r.\"moduleId\" = :moduleId"),
            filter("eventType", "EquipmentEventType", "r.\"eventType\"::text = :eventType"),
            filter("outcome", "EventOutcome", "r.\"outcome\"::text = :outcome"),
            filter("from", "t", "r.\"occurredAt\" >= :from"),
            filter("to", "t", "r.\"occurredAt\" < :to")),
    Decision(
            "equipment-events/{eventId}/decisions",
            "decisionNo",
            "history.read",
            DecisionView.class,
            "eventId",
            "equipment_events",
            """
        select
        x.event_id as "eventId",
        x.decision_no as "decisionNo",
        x.outcome as "outcome",
        x.rejection_code as "rejectionCode",
        x.decided_at as "decidedAt",
        x.version as "version"
        from event_decisions x
        """,
            filter("outcome", "EventOutcome", "r.\"outcome\"::text = :outcome")),
    UsageInterval(
            "usage-intervals",
            "checkoutEventId",
            "booking.manage",
            UsageIntervalView.class,
            "",
            "",
            UsageIntervalQueryRepository.PROJECTION,
            filter("equipmentItemId", "L", "r.\"equipmentItemId\" = :equipmentItemId"),
            filter("staffAccountId", "L", "r.\"staffAccountId\" = :staffAccountId"),
            filter("open", "b", "(r.\"returnedAt\" is null) = :open"),
            filter("from", "t", "(r.\"returnedAt\" is null or r.\"returnedAt\" > :from)"),
            filter("to", "t", "r.\"checkedOutAt\" < :to")),
    Defect(
            "defect-reports",
            "reportId",
            "maintenance.report",
            DefectView.class,
            "",
            "",
            """
        select
        x.id as "reportId",
        x.equipment_item_id as "equipmentItemId",
        x.reported_by_staff_id as "reportedByStaffId",
        x.reported_at as "reportedAt",
        x.description as "description",
        (select count(*) from defect_photos p where p.defect_report_id=x.id) as "photoCount",
        p.closed_at as "resolvedAt",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from defect_reports x join defect_readiness_periods p on p.id=x.id
        """,
            filter("equipmentItemId", "L", "r.\"equipmentItemId\" = :equipmentItemId"),
            filter("reportedByStaffId", "L", "r.\"reportedByStaffId\" = :reportedByStaffId"),
            filter("from", "t", "r.\"reportedAt\" >= :from"),
            filter("to", "t", "r.\"reportedAt\" < :to")),
    Photo(
            "defect-reports/{reportId}/photos",
            "photoId",
            "maintenance.report",
            PhotoView.class,
            "reportId",
            "defect_reports",
            """
        select
        x.id as "photoId",
        x.defect_report_id as "reportId",
        x.object_key as "objectKey",
        x.content_type as "contentType",
        x.created_at as "createdAt",
        x.version as "version"
        from defect_photos x
        """),
    Repair(
            "repair-requests",
            "id",
            "maintenance.manage",
            RepairView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.defect_report_id as "defectReportId",
        x.generated_text as "generatedText",
        coalesce((select c.new_draft_text from repair_changes c where c.repair_request_id=x.id and c.new_draft_text is not null order by c.revision_no desc limit 1),x.generated_text) as "currentText",
        coalesce((select c.new_status from repair_changes c where c.repair_request_id=x.id and c.new_status is not null order by c.revision_no desc limit 1),'draft'::repair_status) as "status",
        x.created_at as "createdAt",
        x.updated_at as "updatedAt",
        x.version as "version"
        from repair_requests x
        """,
            filter("defectReportId", "u", "r.\"defectReportId\" = :defectReportId"),
            filter("status", "RepairStatus", "r.\"status\"::text = :status")),
    RepairChange(
            "repair-requests/{repairId}/changes",
            "revisionNo",
            "maintenance.manage",
            RepairChangeView.class,
            "repairRequestId",
            "repair_requests",
            """
        select
        x.repair_request_id as "repairRequestId",
        x.revision_no as "revisionNo",
        x.changed_by_staff_id as "changedByStaffId",
        x.new_status as "newStatus",
        x.new_draft_text as "newDraftText",
        x.changed_at as "changedAt",
        x.version as "version"
        from repair_changes x
        """),
    Correction(
            "admin/corrections",
            "correctionId",
            "history.correct",
            CorrectionView.class,
            "",
            "",
            """
        select
        x.id as "correctionId",
        x.target_type as "targetType",
        x.target_uri as "targetUri",
        x.actor_id as "actorId",
        x.action as "action",
        x.reason as "reason",
        x.before_value as "beforeValue",
        x.after_value as "afterValue",
        x.corrected_at as "correctedAt"
        from history_corrections x
        """,
            filter("targetType", "s", "r.\"targetType\" = :targetType"),
            filter("actorId", "L", "r.\"actorId\" = :actorId"),
            filter("from", "t", "r.\"correctedAt\" >= :from"),
            filter("to", "t", "r.\"correctedAt\" < :to")),
    CheckoutPolicy(
            "admin/checkout-policies",
            "id",
            "access.manage",
            CheckoutPolicyView.class,
            "",
            "",
            """
        select
        x.id as "id",
        case when isfinite(x.effective_from) then x.effective_from end as "effectiveFrom",
        extract(epoch from x.telemetry_max_age)::bigint as "telemetryMaxAgeSeconds",
        x.created_by_staff_id as "createdByStaffId",
        x.created_at as "createdAt",
        x.version as "version"
        from checkout_policies x
        """,
            filter("createdByStaffId", "L", "r.\"createdByStaffId\" = :createdByStaffId"),
            filter("from", "t", "r.\"effectiveFrom\" >= :from"),
            filter("to", "t", "r.\"effectiveFrom\" < :to")),
    AuditLog(
            "admin/audit-logs",
            "id",
            "access.manage",
            AuditLogView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.occurred_at as "occurredAt",
        x.actor_staff_id as "actorStaffId",
        x.actor_source as "actorSource",
        x.action as "action",
        x.target_uri as "targetUri",
        x.request_id as "requestId",
        x.details as "details"
        from audit_logs x
        """,
            filter("actorStaffId", "L", "r.\"actorStaffId\" = :actorStaffId"),
            filter("action", "s", "r.\"action\" = :action"),
            filter("requestId", "s", "r.\"requestId\" = :requestId"),
            filter("from", "t", "r.\"occurredAt\" >= :from"),
            filter("to", "t", "r.\"occurredAt\" < :to")),
    RejectedEvent(
            "admin/rejected-events",
            "id",
            "access.manage",
            RejectedEventView.class,
            "",
            "",
            """
        select
        x.id as "id",
        x.event_id as "eventId",
        x.source as "source",
        x.reason as "reason",
        x.decision_no as "decisionNo",
        x.rejected_at as "rejectedAt"
        from rejected_events x
        """,
            filter("eventId", "u", "r.\"eventId\" = :eventId"),
            filter("source", "s", "r.\"source\" = :source"),
            filter("reason", "s", "r.\"reason\" = :reason"),
            filter("from", "t", "r.\"rejectedAt\" >= :from"),
            filter("to", "t", "r.\"rejectedAt\" < :to"));

    public record Filter(String name, String type, String predicate) {}

    private static Filter filter(String name, String type, String predicate) {
        return new Filter(name, type, predicate);
    }

    public final String path, key, permission, parentKey, parentTable, query;
    public final Class<?> view;
    public final Map<String, Filter> filters;

    Resource(
            String path,
            String key,
            String permission,
            Class<?> view,
            String parentKey,
            String parentTable,
            String query,
            Filter... filters) {
        this.path = path;
        this.key = key;
        this.permission = permission;
        this.view = view;
        this.parentKey = parentKey;
        this.parentTable = parentTable;
        this.query = query;
        this.filters =
                Arrays.stream(filters).collect(Collectors.toUnmodifiableMap(Filter::name, f -> f));
    }
}
