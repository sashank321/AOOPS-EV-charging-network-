BEGIN;

INSERT INTO stations (id, name)
VALUES ('CAMPUS', 'Campus Charging Station')
ON CONFLICT (id) DO NOTHING;

INSERT INTO chargers (id, station_id, charger_type, online)
VALUES ('AC-01', 'CAMPUS', 'AC', true),
       ('DC-01', 'CAMPUS', 'DC_FAST', true),
       ('DC-02', 'CAMPUS', 'DC_FAST', false)
ON CONFLICT (id) DO NOTHING;

COMMIT;
