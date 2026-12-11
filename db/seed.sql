BEGIN;

INSERT INTO stations (id, name)
VALUES ('CAMPUS', 'Campus Charging Station')
ON CONFLICT (id) DO NOTHING;

INSERT INTO chargers (id, station_id, charger_type, online)
VALUES ('AC-01', 'CAMPUS', 'AC', true),
       ('DC-01', 'CAMPUS', 'DC_FAST', true),
       ('DC-02', 'CAMPUS', 'DC_FAST', false),
       ('DC-03', 'CAMPUS', 'DC_FAST', true)
ON CONFLICT (id) DO NOTHING;

UPDATE chargers SET effective_power_w = COALESCE(effective_power_w, 14000),
                    rate_paise_per_kwh = COALESCE(rate_paise_per_kwh, 1800)
WHERE id IN ('DC-01', 'DC-02', 'DC-03')
  AND (effective_power_w IS NULL OR rate_paise_per_kwh IS NULL);

COMMIT;
