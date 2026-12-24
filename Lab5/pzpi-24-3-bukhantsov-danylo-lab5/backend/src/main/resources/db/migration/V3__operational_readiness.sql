ALTER TABLE equipment_events ADD COLUMN staff_equipment_id bigint REFERENCES equipment_items ON DELETE RESTRICT;
ALTER TABLE equipment_events ALTER COLUMN source_module_id DROP NOT NULL;
ALTER TABLE equipment_events DROP CONSTRAINT event_source_matches_type, DROP CONSTRAINT event_badge_matches_type;
ALTER TABLE equipment_events
    ADD CONSTRAINT event_source_matches_type CHECK (
        (event_type = 'ble_diagnostic' AND iot_module_id IS NOT NULL AND reported_by_staff_id IS NOT NULL
            AND iot_module_assignment_id IS NULL AND staff_equipment_id IS NULL AND source_module_id IS NOT NULL)
        OR (event_type <> 'ble_diagnostic' AND iot_module_id IS NULL AND (
            (iot_module_assignment_id IS NOT NULL AND source_module_id IS NOT NULL
                AND staff_equipment_id IS NULL AND reported_by_staff_id IS NULL)
            OR (iot_module_assignment_id IS NULL AND source_module_id IS NULL
                AND staff_equipment_id IS NOT NULL AND reported_by_staff_id IS NOT NULL)))),
    ADD CONSTRAINT event_badge_matches_type CHECK (
        (event_type IN ('checkout','return_to_stock') AND staff_equipment_id IS NULL
            AND ((badge_assignment_id IS NULL) <> (unmatched_badge_uid IS NULL)))
        OR ((event_type NOT IN ('checkout','return_to_stock') OR staff_equipment_id IS NOT NULL)
            AND badge_assignment_id IS NULL AND unmatched_badge_uid IS NULL)),
    ADD COLUMN boot_id uuid,
    ADD COLUMN boot_sequence bigint,
    ADD COLUMN uptime_ms bigint,
    ADD COLUMN ntp_synced boolean,
    ADD COLUMN supplied_timestamp timestamptz,
    ADD COLUMN time_quality text NOT NULL DEFAULT 'CLIENT'
        CHECK (time_quality IN ('CLIENT','BOOT_ANCHORED','ESTIMATED'));

CREATE INDEX equipment_events_staff_stream
    ON equipment_events(staff_equipment_id,occurred_at,received_at,id) WHERE staff_equipment_id IS NOT NULL;

CREATE TABLE device_clock_anchors (
    module_id bigint NOT NULL REFERENCES iot_modules ON DELETE RESTRICT,
    boot_id uuid NOT NULL,
    epoch_at_zero timestamptz NOT NULL,
    estimated boolean NOT NULL,
    PRIMARY KEY (module_id, boot_id)
);

ALTER TABLE ingestion_receipts ADD COLUMN rejection_code varchar(64);

CREATE TABLE rejected_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id uuid NOT NULL,
    source text NOT NULL,
    reason varchar(64) NOT NULL,
    decision_no integer,
    payload_digest bytea,
    rejected_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE UNIQUE INDEX rejected_event_decision ON rejected_events(event_id, decision_no) WHERE decision_no IS NOT NULL;
CREATE UNIQUE INDEX rejected_submission ON rejected_events(event_id, source, reason, payload_digest)
    WHERE decision_no IS NULL;
INSERT INTO rejected_events(event_id,source,reason,decision_no,rejected_at)
SELECT e.id, i.source, d.rejection_code, d.decision_no, d.decided_at
FROM event_decisions d JOIN equipment_events e ON e.id=d.event_id
JOIN ingestion_receipts i ON i.kind='event' AND i.id=e.id WHERE d.outcome='rejected';

CREATE OR REPLACE VIEW equipment_usage_intervals AS
WITH accepted_handovers AS (
    SELECT coalesce(a.equipment_item_id,e.staff_equipment_id) equipment_item_id,
           coalesce(b.staff_account_id,e.reported_by_staff_id) staff_account_id,
           e.id, e.event_type, e.occurred_at, e.received_at
    FROM equipment_events e
    LEFT JOIN iot_module_assignments a ON a.id=e.iot_module_assignment_id
    LEFT JOIN badge_assignments b ON b.id=e.badge_assignment_id
    JOIN LATERAL (SELECT outcome FROM event_decisions d WHERE d.event_id=e.id
        ORDER BY decision_no DESC LIMIT 1) d ON d.outcome='accepted'
    WHERE e.event_type IN ('checkout','return_to_stock')
), ordered_handovers AS (
    SELECT *, lead(id) OVER stream AS next_id, lead(event_type) OVER stream AS next_type,
        lead(occurred_at) OVER stream AS next_occurred_at, lead(staff_account_id) OVER stream AS next_staff_id
    FROM accepted_handovers
    WINDOW stream AS (PARTITION BY equipment_item_id ORDER BY occurred_at,received_at,id)
)
SELECT equipment_item_id, staff_account_id, id AS checkout_event_id, occurred_at AS checked_out_at,
    CASE WHEN next_type='return_to_stock' AND next_staff_id=staff_account_id THEN next_id END AS return_event_id,
    CASE WHEN next_type='return_to_stock' AND next_staff_id=staff_account_id THEN next_occurred_at END AS returned_at
FROM ordered_handovers WHERE event_type='checkout';

CREATE VIEW defect_readiness_periods AS
SELECT d.id, d.equipment_item_id, d.reported_at,
    CASE WHEN repair.closed_at IS NOT NULL THEN greatest(d.reported_at,repair.closed_at) END AS closed_at
FROM defect_reports d LEFT JOIN LATERAL (
    SELECT min(c.changed_at) closed_at FROM repair_requests r JOIN repair_changes c ON c.repair_request_id=r.id
    WHERE r.defect_report_id=d.id AND c.new_status='closed'
) repair ON true;

ALTER TABLE defect_photos ADD COLUMN content_type text;
ALTER TABLE event_measurements ADD COLUMN charging_current_ma integer
    CHECK (charging_current_ma >= 0 AND (charging_current_ma = 0 OR on_base));

INSERT INTO role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
WHERE r.code='technician' AND p.code='repair.approve' ON CONFLICT DO NOTHING;
