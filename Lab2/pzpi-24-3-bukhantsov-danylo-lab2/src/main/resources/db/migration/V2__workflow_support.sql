-- Each independently editable representation has a monotonic ETag.
ALTER TABLE staff_accounts ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE roles ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE permissions ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE staff_roles ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE role_permissions ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE nfc_badges ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE badge_assignments ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE equipment_items ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE charge_thresholds ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE iot_modules ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE iot_module_assignments ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE iot_module_credentials ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE reservations ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE inspections ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE equipment_events ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE event_decisions ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE event_measurements ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE defect_reports ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE defect_photos ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE repair_requests ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE repair_changes ADD COLUMN version bigint NOT NULL DEFAULT 0;

ALTER TABLE equipment_events ADD COLUMN source_module_id bigint REFERENCES iot_modules ON DELETE RESTRICT,
    ADD COLUMN scanned_badge_uid bytea, ADD COLUMN decision_sequence integer NOT NULL DEFAULT 0;
UPDATE equipment_events e SET
    source_module_id = coalesce(e.iot_module_id, (SELECT a.iot_module_id FROM iot_module_assignments a WHERE a.id=e.iot_module_assignment_id)),
    scanned_badge_uid = coalesce(e.unmatched_badge_uid, (SELECT b.badge_uid FROM badge_assignments b WHERE b.id=e.badge_assignment_id)),
    decision_sequence = coalesce((SELECT max(d.decision_no) FROM event_decisions d WHERE d.event_id=e.id), 0);
ALTER TABLE equipment_events ALTER COLUMN source_module_id SET NOT NULL;
CREATE INDEX equipment_events_original_source ON equipment_events(source_module_id,occurred_at);
CREATE INDEX equipment_events_scanned_badge ON equipment_events(scanned_badge_uid,occurred_at) WHERE scanned_badge_uid IS NOT NULL;
CREATE INDEX iot_module_assignments_equipment ON iot_module_assignments(equipment_item_id,id);
CREATE INDEX equipment_events_custody_order ON equipment_events(iot_module_assignment_id,occurred_at,received_at,id)
    WHERE event_type IN ('checkout','return_to_stock','telemetry');
ALTER TABLE event_decisions ADD COLUMN override_policy boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX event_decisions_one_override ON event_decisions(event_id) WHERE override_policy;
ALTER TABLE repair_requests ADD COLUMN revision_sequence integer NOT NULL DEFAULT 0;
UPDATE repair_requests r SET revision_sequence=coalesce((SELECT max(c.revision_no) FROM repair_changes c WHERE c.repair_request_id=r.id),0);

CREATE TABLE auth_sessions (
    id uuid PRIMARY KEY, staff_id bigint NOT NULL REFERENCES staff_accounts,
    revoked_at timestamptz
);
CREATE INDEX auth_sessions_staff ON auth_sessions(staff_id);
CREATE TABLE auth_tokens (
    access_digest bytea PRIMARY KEY, refresh_digest bytea NOT NULL UNIQUE,
    session_id uuid NOT NULL REFERENCES auth_sessions, access_until timestamptz NOT NULL,
    refresh_until timestamptz NOT NULL, used_at timestamptz
);
CREATE INDEX auth_tokens_session ON auth_tokens(session_id);
CREATE TABLE auth_rate_limits (bucket text PRIMARY KEY, starts_at timestamptz NOT NULL, attempts integer NOT NULL);

CREATE TABLE ingestion_receipts (
    kind text NOT NULL, id uuid NOT NULL, source text NOT NULL,
    digest bytea, deleted boolean NOT NULL DEFAULT false, PRIMARY KEY(kind,id)
);
-- Older rows have no original wire fingerprint. The service compares their reconstructed input.
INSERT INTO ingestion_receipts(kind,id,source)
SELECT 'event',id,CASE WHEN event_type='ble_diagnostic' THEN 'staff:' || reported_by_staff_id ELSE 'module:' || source_module_id END FROM equipment_events
UNION ALL SELECT 'defect',id,'staff:' || reported_by_staff_id FROM defect_reports;

CREATE TABLE history_corrections (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, target_type text NOT NULL, target_uri text NOT NULL,
    actor_id bigint NOT NULL REFERENCES staff_accounts, action text NOT NULL CHECK(action IN ('replace','delete')),
    reason text NOT NULL CHECK(btrim(reason) <> ''), before_value jsonb NOT NULL, after_value jsonb,
    corrected_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX history_corrections_target ON history_corrections(target_type,corrected_at);
CREATE FUNCTION protect_correction_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Correction history is append-only' USING ERRCODE = '55000';
END $$;
CREATE TRIGGER correction_history_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON history_corrections
    FOR EACH STATEMENT EXECUTE FUNCTION protect_correction_history();

-- Snapshots preserve the booking/inspection facts that applied before a later reschedule.
CREATE TABLE scheduling_history (
    kind text NOT NULL, record_id bigint NOT NULL, version bigint NOT NULL,
    equipment_item_id bigint NOT NULL, effective_at timestamptz NOT NULL, facts jsonb NOT NULL,
    PRIMARY KEY(kind,record_id,version)
);
CREATE INDEX scheduling_history_asof ON scheduling_history(equipment_item_id,kind,record_id,effective_at DESC,version DESC);
INSERT INTO scheduling_history SELECT 'reservations',id,version,equipment_item_id,created_at,to_jsonb(r) FROM reservations r;
INSERT INTO scheduling_history SELECT 'inspections',id,version,equipment_item_id,created_at,to_jsonb(i) FROM inspections i;

CREATE FUNCTION record_schedule_history() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE effective timestamptz;
BEGIN
    IF TG_OP = 'DELETE' THEN
        DELETE FROM scheduling_history WHERE kind=TG_TABLE_NAME AND record_id=OLD.id;
        RETURN OLD;
    END IF;
    effective := coalesce(nullif(current_setting('rehab.schedule_effective_at',true),'')::timestamptz, NEW.updated_at);
    IF current_setting('rehab.correction',true) = 'on' AND TG_OP='UPDATE' THEN
        SELECT effective_at INTO effective FROM scheduling_history
            WHERE kind=TG_TABLE_NAME AND record_id=OLD.id AND version=OLD.version;
        effective := coalesce(effective, OLD.created_at);
    END IF;
    INSERT INTO scheduling_history VALUES (TG_TABLE_NAME,NEW.id,NEW.version,NEW.equipment_item_id,effective,to_jsonb(NEW));
    RETURN NEW;
END $$;
CREATE TRIGGER reservation_history AFTER INSERT OR UPDATE OR DELETE ON reservations
    FOR EACH ROW EXECUTE FUNCTION record_schedule_history();
CREATE TRIGGER inspection_history AFTER INSERT OR UPDATE OR DELETE ON inspections
    FOR EACH ROW EXECUTE FUNCTION record_schedule_history();

CREATE TABLE checkout_policies (effective_from timestamptz PRIMARY KEY, telemetry_max_age interval NOT NULL CHECK(telemetry_max_age > interval '0'));
INSERT INTO checkout_policies VALUES ('-infinity',interval '24 hours');

INSERT INTO roles(code,name_uk) VALUES ('doctor','Лікар'),('technician','Майстер'),('facility_admin','Адміністратор закладу')
ON CONFLICT (code) DO NOTHING;
INSERT INTO permissions(code,name_uk) VALUES
    ('inventory.read','Перегляд обладнання'),('inventory.manage','Облік обладнання'),
    ('booking.manage','Власні бронювання'),('maintenance.report','Повідомлення про дефекти'),
    ('maintenance.manage','Інспекції та ремонт'),('repair.approve','Погодження ремонту'),
    ('access.manage','Керування доступом'),('history.correct','Коригування історії'),
    ('history.read','Перегляд історії обладнання'),('records.all','Доступ до записів усіх працівників')
ON CONFLICT (code) DO NOTHING;
INSERT INTO role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
WHERE r.code='facility_admin' OR
    (r.code IN ('doctor','technician') AND p.code IN ('inventory.read','booking.manage','maintenance.report')) OR
    (r.code='technician' AND p.code IN ('maintenance.manage','history.read','records.all'))
ON CONFLICT DO NOTHING;
