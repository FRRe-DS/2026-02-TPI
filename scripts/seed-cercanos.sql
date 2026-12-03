-- Sólo datos ficticios para la demostración local. No modifica conductores existentes.
BEGIN;
CREATE TEMP TABLE cercanos_demo (id UUID, subject TEXT, name TEXT, vehicle_type TEXT, plate TEXT) ON COMMIT DROP;
INSERT INTO cercanos_demo VALUES
('d3000000-0000-4000-8000-000000000001', 'cercanos-demo-1', 'Ana · Ejemplo', 'AUTO', 'DS101AA'),
('d3000000-0000-4000-8000-000000000002', 'cercanos-demo-2', 'Bruno · Ejemplo', 'AUTO', 'DS102AA'),
('d3000000-0000-4000-8000-000000000003', 'cercanos-demo-3', 'Camila · Ejemplo', 'AUTO', 'DS103AA'),
('d3000000-0000-4000-8000-000000000004', 'cercanos-demo-4', 'Diego · Ejemplo', 'AUTO', 'DS104AA'),
('d3000000-0000-4000-8000-000000000005', 'cercanos-demo-5', 'Elena · Ejemplo', 'MOTO', 'DS105AA'),
('d3000000-0000-4000-8000-000000000006', 'cercanos-demo-6', 'Fabio · Ejemplo', 'MOTO', 'DS106AA');

INSERT INTO drivers(id, identity_subject, display_name, qualification_status, qualification_reason, version)
SELECT id, subject, name, 'APPROVED', 'Datos ficticios de demostración', 1 FROM cercanos_demo
ON CONFLICT DO NOTHING;

-- Si un UUID ya pertenecía a otro perfil, se cancela toda la preparación.
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM cercanos_demo s WHERE NOT EXISTS (
        SELECT 1 FROM drivers d WHERE d.id=s.id AND d.identity_subject=s.subject
    )) THEN
        RAISE EXCEPTION 'Un identificador de demostración pertenece a otro perfil';
    END IF;
END $$;

INSERT INTO vehicles(id, driver_id, vehicle_type, service_types, plate, make, model, model_year,
                     qualification_status, color, capacity, service_categories)
SELECT md5(id::text || ':vehicle')::uuid, id, vehicle_type, vehicle_type, plate,
       'Ejemplo', 'Demo', 2024, 'APPROVED', 'Gris', CASE WHEN vehicle_type='MOTO' THEN 1 ELSE 4 END,
       CASE WHEN vehicle_type='MOTO' THEN 'DELIVERY' ELSE 'STANDARD' END
FROM cercanos_demo ON CONFLICT DO NOTHING;

INSERT INTO vehicle_services(vehicle_id, service_type)
SELECT md5(id::text || ':vehicle')::uuid, vehicle_type FROM cercanos_demo ON CONFLICT DO NOTHING;

INSERT INTO documents(id, driver_id, vehicle_id, document_type, document_number, issuing_entity,
                      issued_at, valid_until, revision, status, is_current, service_types, driver_version)
SELECT md5(s.id::text || ':' || t.kind)::uuid, s.id,
       CASE WHEN t.kind='LICENSE' THEN NULL ELSE md5(s.id::text || ':vehicle')::uuid END,
       t.kind, 'DEMO-' || right(s.id::text,4) || '-' || t.kind, 'Documento de prueba',
       CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '365 days',
       1, 'APPROVED', TRUE, s.vehicle_type, 1
FROM cercanos_demo s CROSS JOIN (VALUES ('LICENSE'), ('INSURANCE'), ('VEHICLE_REGISTRATION')) t(kind)
ON CONFLICT DO NOTHING;

INSERT INTO document_service_types(document_id, service_type)
SELECT md5(id::text || ':LICENSE')::uuid, vehicle_type FROM cercanos_demo ON CONFLICT DO NOTHING;
COMMIT;
