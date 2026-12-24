-- These credentials are for the local demo profile.
INSERT INTO staff_accounts(username,display_name,password_hash)
SELECT username,display_name,
    '{pbkdf2}441e543e90ca73229ab6db60ca010e526f93e8f3b907f73a7c20d56389cad83c5cf98f5638d45a870c48d2aef6a82ac1'
FROM (VALUES ('admin','Demo Administrator'),('doctor','Demo Doctor'),('technician','Demo Technician'))
    AS staff(username,display_name);

INSERT INTO staff_roles(staff_account_id,role_id)
SELECT s.id,r.id FROM staff_accounts s JOIN roles r ON r.code =
    CASE s.username WHEN 'admin' THEN 'facility_admin' ELSE s.username END
WHERE s.username IN ('admin','doctor','technician');

INSERT INTO nfc_badges(uid) VALUES ('\x04b10000000001'),('\x04b10000000002'),('\x04b10000000003');
INSERT INTO badge_assignments(badge_uid,staff_account_id,assigned_at)
SELECT decode(badge,'hex'),s.id,now()
FROM (VALUES ('admin','04b10000000001'),('doctor','04b10000000002'),('technician','04b10000000003'))
    AS b(username,badge) JOIN staff_accounts s USING(username);

INSERT INTO equipment_items(inventory_number,name,nfc_tag_uid,inspection_interval_days)
SELECT 'DEMO-0'||n, name, decode('04a1000000000'||n,'hex'),90
FROM (VALUES (1,'Powered Wheelchair'),(2,'Patient Lift'),(3,'Gait Trainer'),
             (4,'Portable Electrotherapy Unit'),(5,'Standing Frame')) AS items(n,name);

INSERT INTO iot_modules(device_identifier)
SELECT ('00000000-0000-4000-8000-00000000000'||n)::uuid FROM generate_series(1,5) n;
INSERT INTO iot_module_assignments(iot_module_id,equipment_item_id,assigned_at)
SELECT m.id,e.id,now() FROM generate_series(1,5) n
JOIN equipment_items e ON e.inventory_number='DEMO-0'||n
JOIN iot_modules m ON m.device_identifier=('00000000-0000-4000-8000-00000000000'||n)::uuid;
INSERT INTO iot_module_credentials(iot_module_id,key_digest)
SELECT m.id, sha256(convert_to('rehab-demo-module-0'||n,'UTF8')) FROM generate_series(1,5) n
JOIN iot_modules m ON m.device_identifier=('00000000-0000-4000-8000-00000000000'||n)::uuid;

INSERT INTO charge_thresholds(equipment_item_id,effective_from,minimum_percent)
SELECT id,now(),60 FROM equipment_items WHERE inventory_number LIKE 'DEMO-0_';
INSERT INTO inspections(equipment_item_id,due_at,completed_at,completed_by_staff_id)
SELECT e.id,now(),now(),s.id FROM equipment_items e CROSS JOIN staff_accounts s
WHERE e.inventory_number LIKE 'DEMO-0_' AND s.username='technician';
INSERT INTO inspections(equipment_item_id,due_at)
SELECT id, CASE inventory_number WHEN 'DEMO-05' THEN now()-interval '1 day' ELSE now()+interval '90 days' END
FROM equipment_items WHERE inventory_number LIKE 'DEMO-0_';

INSERT INTO equipment_events(id,event_type,iot_module_assignment_id,occurred_at,source_module_id,decision_sequence)
SELECT ('00000000-0000-4000-a000-00000000000'||n)::uuid,'telemetry',a.id,now(),a.iot_module_id,1
FROM generate_series(1,5) n
JOIN iot_modules m ON m.device_identifier=('00000000-0000-4000-8000-00000000000'||n)::uuid
JOIN iot_module_assignments a ON a.iot_module_id=m.id;
INSERT INTO event_decisions(event_id,decision_no,outcome)
SELECT ('00000000-0000-4000-a000-00000000000'||n)::uuid,1,'accepted' FROM generate_series(1,5) n;
INSERT INTO event_measurements(event_id,charge_percent,on_base,charging_detected,battery_voltage_mv)
SELECT ('00000000-0000-4000-a000-00000000000'||n)::uuid,percent,on_base,charging,millivolts
FROM (VALUES (1,85,true,false,4025),(2,45,true,true,3660),(3,25,true,false,3420),
             (4,80,false,false,3960),(5,70,true,false,3840)) AS measurements(n,percent,on_base,charging,millivolts);
INSERT INTO ingestion_receipts(kind,id,source)
SELECT 'event',id,'module:'||source_module_id FROM equipment_events WHERE id::text LIKE '00000000-0000-4000-a000-%';
