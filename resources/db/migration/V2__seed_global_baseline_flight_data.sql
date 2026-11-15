-- Global, fictional flight schedule for instructor evaluation.
-- Airport scope: ACI World 2025 total-passenger top 20, plus endpoints for
-- selected high-volume routes. Airport codes/time zones are curated from
-- OurAirports. Flight occurrences and fares are synthetic, not live schedules.
-- This versioned migration runs once. Do not edit it after it has been applied.

-- V1 identified aircraft only by a generated ID. Add a stable registration key
-- so representative out-and-back flights can reuse their assigned aircraft.
ALTER TABLE aircraft
ADD COLUMN registration_code TEXT
    CHECK (registration_code IS NULL OR length(trim(registration_code)) BETWEEN 1 AND 32);
CREATE UNIQUE INDEX uq_aircraft_registration_code ON aircraft (registration_code);

INSERT INTO airport (airport_code, display_name, time_zone_id)
VALUES
    ('ATL', 'Hartsfield-Jackson Atlanta International Airport', 'America/New_York'),
    ('DXB', 'Dubai International Airport', 'Asia/Dubai'),
    ('HND', 'Tokyo Haneda Airport', 'Asia/Tokyo'),
    ('DFW', 'Dallas/Fort Worth International Airport', 'America/Chicago'),
    ('PVG', 'Shanghai Pudong International Airport', 'Asia/Shanghai'),
    ('ORD', 'O''Hare International Airport', 'America/Chicago'),
    ('LHR', 'London Heathrow Airport', 'Europe/London'),
    ('IST', 'Istanbul Airport', 'Europe/Istanbul'),
    ('CAN', 'Guangzhou Baiyun International Airport', 'Asia/Shanghai'),
    ('DEN', 'Denver International Airport', 'America/Denver'),
    ('DEL', 'Indira Gandhi International Airport', 'Asia/Kolkata'),
    ('ICN', 'Incheon International Airport', 'Asia/Seoul'),
    ('LAX', 'Los Angeles International Airport', 'America/Los_Angeles'),
    ('CDG', 'Paris Charles de Gaulle Airport', 'Europe/Paris'),
    ('PEK', 'Beijing Capital International Airport', 'Asia/Shanghai'),
    ('SIN', 'Singapore Changi Airport', 'Asia/Singapore'),
    ('AMS', 'Amsterdam Airport Schiphol', 'Europe/Amsterdam'),
    ('MAD', 'Adolfo Suárez Madrid-Barajas Airport', 'Europe/Madrid'),
    ('SZX', 'Shenzhen Bao''an International Airport', 'Asia/Shanghai'),
    ('KUL', 'Kuala Lumpur International Airport', 'Asia/Kuala_Lumpur'),
    ('CJU', 'Jeju International Airport', 'Asia/Seoul'),
    ('GMP', 'Gimpo International Airport', 'Asia/Seoul'),
    ('CTS', 'New Chitose Airport', 'Asia/Tokyo'),
    ('FUK', 'Fukuoka Airport', 'Asia/Tokyo'),
    ('HAN', 'Noi Bai International Airport', 'Asia/Ho_Chi_Minh'),
    ('SGN', 'Tan Son Nhat International Airport', 'Asia/Ho_Chi_Minh'),
    ('JED', 'King Abdulaziz International Airport', 'Asia/Riyadh'),
    ('RUH', 'King Khalid International Airport', 'Asia/Riyadh'),
    ('BCN', 'Barcelona-El Prat Airport', 'Europe/Madrid'),
    ('PMI', 'Palma de Mallorca Airport', 'Europe/Madrid'),
    ('BOG', 'El Dorado International Airport', 'America/Bogota'),
    ('MDE', 'José María Córdova International Airport', 'America/Bogota'),
    ('YVR', 'Vancouver International Airport', 'America/Vancouver'),
    ('YYZ', 'Toronto Pearson International Airport', 'America/Toronto'),
    ('JFK', 'John F. Kennedy International Airport', 'America/New_York'),
    ('LGA', 'LaGuardia Airport', 'America/New_York'),
    ('SFO', 'San Francisco International Airport', 'America/Los_Angeles'),
    ('PHX', 'Phoenix Sky Harbor International Airport', 'America/Phoenix'),
    ('SHA', 'Shanghai Hongqiao International Airport', 'Asia/Shanghai'),
    ('TPE', 'Taiwan Taoyuan International Airport', 'Asia/Taipei'),
    ('HKG', 'Hong Kong International Airport', 'Asia/Hong_Kong')
ON CONFLICT (airport_code) DO NOTHING;

INSERT INTO airline (airline_code, name)
VALUES
    ('AA', 'American Airlines'), ('AC', 'Air Canada'), ('AF', 'Air France'),
    ('AI', 'Air India'), ('AV', 'Avianca'),
    ('CX', 'Cathay Pacific'), ('CZ', 'China Southern Airlines'),
    ('DL', 'Delta Air Lines'), ('EK', 'Emirates'), ('JL', 'Japan Airlines'),
    ('KE', 'Korean Air'), ('KL', 'KLM'), ('MU', 'China Eastern Airlines'),
    ('NH', 'All Nippon Airways'), ('SQ', 'Singapore Airlines'),
    ('SV', 'Saudia'), ('TK', 'Turkish Airlines'), ('UA', 'United Airlines'),
    ('VN', 'Vietnam Airlines'), ('VY', 'Vueling'), ('WN', 'Southwest Airlines')
ON CONFLICT (airline_code) DO NOTHING;

-- One fictional aircraft instance serves each representative out-and-back route.
WITH aircraft_seed(registration_code, model, capacity) AS (VALUES
    ('DEMO-ATL-DFW', 'Airbus A321neo', 220),
    ('DEMO-DXB-LHR', 'Boeing 777-300ER', 396),
    ('DEMO-HND-PVG', 'Airbus A330-300', 296),
    ('DEMO-CAN-PVG', 'COMAC C919', 168),
    ('DEMO-DEN-ORD', 'Boeing 737-800', 189),
    ('DEMO-CDG-LHR', 'Airbus A320-200', 180),
    ('DEMO-DXB-IST', 'Boeing 737-800', 189),
    ('DEMO-CAN-PEK', 'Airbus A321neo', 220),
    ('DEMO-DEL-DXB', 'Boeing 787-9', 296),
    ('DEMO-HND-ICN', 'Airbus A321neo', 220),
    ('DEMO-KUL-SIN', 'Airbus A320neo', 186),
    ('DEMO-AMS-MAD', 'Airbus A321neo', 220),
    ('DEMO-PVG-SZX', 'Airbus A320neo', 186),
    ('DEMO-CJU-GMP', 'Boeing 737-800', 189),
    ('DEMO-CTS-HND', 'Boeing 787-9', 296),
    ('DEMO-FUK-HND', 'Airbus A321neo', 220),
    ('DEMO-HAN-SGN', 'Airbus A321neo', 220),
    ('DEMO-JED-RUH', 'Airbus A320neo', 186),
    ('DEMO-BCN-PMI', 'Airbus A320-200', 180),
    ('DEMO-BOG-MDE', 'Airbus A320neo', 186),
    ('DEMO-YVR-YYZ', 'Boeing 787-9', 296),
    ('DEMO-HKG-TPE', 'Airbus A330-300', 296),
    ('DEMO-JFK-LAX', 'Boeing 787-9', 296),
    ('DEMO-LGA-ORD', 'Airbus A320-200', 180),
    ('DEMO-LAX-SFO', 'Airbus A320-200', 180),
    ('DEMO-DEN-PHX', 'Boeing 737 MAX 8', 178),
    ('DEMO-PEK-SHA', 'COMAC C919', 168)
)
INSERT INTO aircraft (registration_code, model, capacity)
SELECT seed.registration_code, seed.model, seed.capacity
FROM aircraft_seed seed
WHERE NOT EXISTS (
    SELECT 1 FROM aircraft existing
    WHERE existing.registration_code = seed.registration_code
)
ON CONFLICT (registration_code) DO NOTHING;

INSERT INTO route (origin_airport_code, destination_airport_code, distance_m)
VALUES
    ('ATL', 'DFW', 1172000), ('DFW', 'ATL', 1172000),
    ('DXB', 'LHR', 5507000), ('LHR', 'DXB', 5507000),
    ('HND', 'PVG', 1758000), ('PVG', 'HND', 1758000),
    ('PVG', 'CAN', 1197000), ('CAN', 'PVG', 1197000),
    ('ORD', 'DEN', 1478000), ('DEN', 'ORD', 1478000),
    ('LHR', 'CDG', 344000), ('CDG', 'LHR', 344000),
    ('IST', 'DXB', 3000000), ('DXB', 'IST', 3000000),
    ('CAN', 'PEK', 1890000), ('PEK', 'CAN', 1890000),
    ('DEL', 'DXB', 2190000), ('DXB', 'DEL', 2190000),
    ('ICN', 'HND', 1160000), ('HND', 'ICN', 1160000),
    ('SIN', 'KUL', 296000), ('KUL', 'SIN', 296000),
    ('AMS', 'MAD', 1480000), ('MAD', 'AMS', 1480000),
    ('SZX', 'PVG', 1220000), ('PVG', 'SZX', 1220000),
    ('CJU', 'GMP', 450000), ('GMP', 'CJU', 450000),
    ('CTS', 'HND', 820000), ('HND', 'CTS', 820000),
    ('FUK', 'HND', 885000), ('HND', 'FUK', 885000),
    ('HAN', 'SGN', 1160000), ('SGN', 'HAN', 1160000),
    ('JED', 'RUH', 843000), ('RUH', 'JED', 843000),
    ('BCN', 'PMI', 205000), ('PMI', 'BCN', 205000),
    ('BOG', 'MDE', 240000), ('MDE', 'BOG', 240000),
    ('YVR', 'YYZ', 3350000), ('YYZ', 'YVR', 3350000),
    ('HKG', 'TPE', 810000), ('TPE', 'HKG', 810000),
    ('JFK', 'LAX', 3980000), ('LAX', 'JFK', 3980000),
    ('LGA', 'ORD', 1180000), ('ORD', 'LGA', 1180000),
    ('LAX', 'SFO', 543000), ('SFO', 'LAX', 543000),
    ('DEN', 'PHX', 967000), ('PHX', 'DEN', 967000),
    ('PEK', 'SHA', 1077000), ('SHA', 'PEK', 1077000)
ON CONFLICT (origin_airport_code, destination_airport_code) DO NOTHING;

-- One representative departure per direction with fixed UTC schedule values.
-- Fares use the origin market's ISO currency and minor-unit convention.
WITH flight_seed (
    flight_number, airline_code, origin_code, destination_code,
    aircraft_model, aircraft_capacity, seat_capacity,
    departure_at_utc, arrival_at_utc, fare_minor, fare_currency
) AS (VALUES
    ('DL1021', 'DL', 'ATL', 'DFW', 'Airbus A321neo', 220, 181, '2026-12-15T13:00:00.000Z', '2026-12-15T15:15:00.000Z', 18900, 'USD'),
    ('DL1022', 'DL', 'DFW', 'ATL', 'Airbus A321neo', 220, 181, '2026-12-15T16:00:00.000Z', '2026-12-15T18:15:00.000Z', 17500, 'USD'),
    ('EK1', 'EK', 'DXB', 'LHR', 'Boeing 777-300ER', 396, 350, '2026-12-15T02:00:00.000Z', '2026-12-15T08:00:00.000Z', 285000, 'AED'),
    ('EK2', 'EK', 'LHR', 'DXB', 'Boeing 777-300ER', 396, 350, '2026-12-15T10:00:00.000Z', '2026-12-15T17:30:00.000Z', 62000, 'GBP'),
    ('MU576', 'MU', 'HND', 'PVG', 'Airbus A330-300', 296, 260, '2026-12-15T01:00:00.000Z', '2026-12-15T04:30:00.000Z', 42000, 'JPY'),
    ('MU575', 'MU', 'PVG', 'HND', 'Airbus A330-300', 296, 260, '2026-12-15T07:00:00.000Z', '2026-12-15T10:00:00.000Z', 198000, 'CNY'),
    ('CZ3520', 'CZ', 'PVG', 'CAN', 'COMAC C919', 168, 158, '2026-12-15T01:00:00.000Z', '2026-12-15T03:30:00.000Z', 96000, 'CNY'),
    ('CZ3519', 'CZ', 'CAN', 'PVG', 'COMAC C919', 168, 158, '2026-12-15T06:00:00.000Z', '2026-12-15T08:30:00.000Z', 88000, 'CNY'),
    ('UA2320', 'UA', 'ORD', 'DEN', 'Boeing 737-800', 189, 160, '2026-12-15T14:00:00.000Z', '2026-12-15T16:00:00.000Z', 22900, 'USD'),
    ('UA2321', 'UA', 'DEN', 'ORD', 'Boeing 737-800', 189, 160, '2026-12-15T19:00:00.000Z', '2026-12-15T21:00:00.000Z', 21500, 'USD'),
    ('AF1381', 'AF', 'LHR', 'CDG', 'Airbus A320-200', 180, 160, '2026-12-15T07:00:00.000Z', '2026-12-15T09:00:00.000Z', 12500, 'GBP'),
    ('AF1681', 'AF', 'CDG', 'LHR', 'Airbus A320-200', 180, 160, '2026-12-15T11:00:00.000Z', '2026-12-15T12:30:00.000Z', 14200, 'EUR'),
    ('TK764', 'TK', 'IST', 'DXB', 'Boeing 737-800', 189, 170, '2026-12-15T05:00:00.000Z', '2026-12-15T09:00:00.000Z', 685000, 'TRY'),
    ('TK765', 'TK', 'DXB', 'IST', 'Boeing 737-800', 189, 170, '2026-12-15T10:00:00.000Z', '2026-12-15T14:00:00.000Z', 92000, 'AED'),
    ('CZ3101', 'CZ', 'CAN', 'PEK', 'Airbus A321neo', 220, 200, '2026-12-15T01:00:00.000Z', '2026-12-15T03:30:00.000Z', 126000, 'CNY'),
    ('CZ3102', 'CZ', 'PEK', 'CAN', 'Airbus A321neo', 220, 200, '2026-12-15T07:00:00.000Z', '2026-12-15T09:30:00.000Z', 131000, 'CNY'),
    ('AI929', 'AI', 'DEL', 'DXB', 'Boeing 787-9', 296, 270, '2026-12-15T02:00:00.000Z', '2026-12-15T05:30:00.000Z', 2250000, 'INR'),
    ('AI930', 'AI', 'DXB', 'DEL', 'Boeing 787-9', 296, 270, '2026-12-15T11:00:00.000Z', '2026-12-15T16:00:00.000Z', 89000, 'AED'),
    ('KE705', 'KE', 'ICN', 'HND', 'Airbus A321neo', 220, 190, '2026-12-15T02:00:00.000Z', '2026-12-15T04:30:00.000Z', 245000, 'KRW'),
    ('KE706', 'KE', 'HND', 'ICN', 'Airbus A321neo', 220, 190, '2026-12-15T08:00:00.000Z', '2026-12-15T10:30:00.000Z', 32400, 'JPY'),
    ('SQ104', 'SQ', 'SIN', 'KUL', 'Airbus A320neo', 186, 160, '2026-12-15T01:00:00.000Z', '2026-12-15T02:10:00.000Z', 18500, 'SGD'),
    ('SQ105', 'SQ', 'KUL', 'SIN', 'Airbus A320neo', 186, 160, '2026-12-15T04:00:00.000Z', '2026-12-15T05:10:00.000Z', 31500, 'MYR'),
    ('KL1501', 'KL', 'AMS', 'MAD', 'Airbus A321neo', 220, 190, '2026-12-15T06:00:00.000Z', '2026-12-15T08:30:00.000Z', 15900, 'EUR'),
    ('KL1502', 'KL', 'MAD', 'AMS', 'Airbus A321neo', 220, 190, '2026-12-15T12:00:00.000Z', '2026-12-15T14:30:00.000Z', 16400, 'EUR'),
    ('CZ3588', 'CZ', 'SZX', 'PVG', 'Airbus A320neo', 186, 170, '2026-12-15T01:00:00.000Z', '2026-12-15T03:30:00.000Z', 106000, 'CNY'),
    ('CZ3587', 'CZ', 'PVG', 'SZX', 'Airbus A320neo', 186, 170, '2026-12-15T06:00:00.000Z', '2026-12-15T08:30:00.000Z', 99000, 'CNY'),
    ('KE1114', 'KE', 'CJU', 'GMP', 'Boeing 737-800', 189, 180, '2026-12-15T01:00:00.000Z', '2026-12-15T02:00:00.000Z', 56000, 'KRW'),
    ('KE1113', 'KE', 'GMP', 'CJU', 'Boeing 737-800', 189, 180, '2026-12-15T05:00:00.000Z', '2026-12-15T06:00:00.000Z', 53000, 'KRW'),
    ('NH52', 'NH', 'CTS', 'HND', 'Boeing 787-9', 296, 250, '2026-12-15T00:30:00.000Z', '2026-12-15T02:15:00.000Z', 19800, 'JPY'),
    ('NH59', 'NH', 'HND', 'CTS', 'Boeing 787-9', 296, 250, '2026-12-15T09:00:00.000Z', '2026-12-15T10:45:00.000Z', 21500, 'JPY'),
    ('JL302', 'JL', 'FUK', 'HND', 'Airbus A321neo', 220, 200, '2026-12-15T01:00:00.000Z', '2026-12-15T03:00:00.000Z', 24100, 'JPY'),
    ('JL317', 'JL', 'HND', 'FUK', 'Airbus A321neo', 220, 200, '2026-12-15T10:00:00.000Z', '2026-12-15T12:00:00.000Z', 23600, 'JPY'),
    ('VN211', 'VN', 'HAN', 'SGN', 'Airbus A321neo', 220, 195, '2026-12-15T02:00:00.000Z', '2026-12-15T04:00:00.000Z', 2350000, 'VND'),
    ('VN212', 'VN', 'SGN', 'HAN', 'Airbus A321neo', 220, 195, '2026-12-15T07:00:00.000Z', '2026-12-15T09:00:00.000Z', 2290000, 'VND'),
    ('SV1024', 'SV', 'JED', 'RUH', 'Airbus A320neo', 186, 165, '2026-12-15T03:00:00.000Z', '2026-12-15T05:00:00.000Z', 51000, 'SAR'),
    ('SV1025', 'SV', 'RUH', 'JED', 'Airbus A320neo', 186, 165, '2026-12-15T10:00:00.000Z', '2026-12-15T12:00:00.000Z', 49500, 'SAR'),
    ('VY3900', 'VY', 'BCN', 'PMI', 'Airbus A320-200', 180, 170, '2026-12-15T06:00:00.000Z', '2026-12-15T07:00:00.000Z', 4900, 'EUR'),
    ('VY3901', 'VY', 'PMI', 'BCN', 'Airbus A320-200', 180, 170, '2026-12-15T12:00:00.000Z', '2026-12-15T13:00:00.000Z', 5200, 'EUR'),
    ('AV9328', 'AV', 'BOG', 'MDE', 'Airbus A320neo', 186, 170, '2026-12-15T13:00:00.000Z', '2026-12-15T14:10:00.000Z', 184000, 'COP'),
    ('AV9329', 'AV', 'MDE', 'BOG', 'Airbus A320neo', 186, 170, '2026-12-15T17:00:00.000Z', '2026-12-15T18:10:00.000Z', 179000, 'COP'),
    ('AC112', 'AC', 'YVR', 'YYZ', 'Boeing 787-9', 296, 270, '2026-12-15T16:00:00.000Z', '2026-12-15T22:00:00.000Z', 49800, 'CAD'),
    ('AC113', 'AC', 'YYZ', 'YVR', 'Boeing 787-9', 296, 270, '2026-12-15T23:00:00.000Z', '2026-12-16T04:30:00.000Z', 52500, 'CAD'),
    ('CX450', 'CX', 'HKG', 'TPE', 'Airbus A330-300', 296, 260, '2026-12-15T01:00:00.000Z', '2026-12-15T03:00:00.000Z', 186000, 'HKD'),
    ('CX451', 'CX', 'TPE', 'HKG', 'Airbus A330-300', 296, 260, '2026-12-15T07:00:00.000Z', '2026-12-15T09:00:00.000Z', 465000, 'TWD'),
    ('AA1', 'AA', 'JFK', 'LAX', 'Boeing 787-9', 296, 270, '2026-12-15T13:00:00.000Z', '2026-12-15T17:30:00.000Z', 32900, 'USD'),
    ('AA2', 'AA', 'LAX', 'JFK', 'Boeing 787-9', 296, 270, '2026-12-15T19:00:00.000Z', '2026-12-16T03:30:00.000Z', 31500, 'USD'),
    ('UA329', 'UA', 'LGA', 'ORD', 'Airbus A320-200', 180, 165, '2026-12-15T12:00:00.000Z', '2026-12-15T14:30:00.000Z', 21500, 'USD'),
    ('UA330', 'UA', 'ORD', 'LGA', 'Airbus A320-200', 180, 165, '2026-12-15T17:00:00.000Z', '2026-12-15T19:30:00.000Z', 20300, 'USD'),
    ('UA623', 'UA', 'LAX', 'SFO', 'Airbus A320-200', 180, 160, '2026-12-15T16:00:00.000Z', '2026-12-15T17:30:00.000Z', 13900, 'USD'),
    ('UA624', 'UA', 'SFO', 'LAX', 'Airbus A320-200', 180, 160, '2026-12-15T20:00:00.000Z', '2026-12-15T21:30:00.000Z', 14500, 'USD'),
    ('WN2201', 'WN', 'DEN', 'PHX', 'Boeing 737 MAX 8', 178, 168, '2026-12-15T16:00:00.000Z', '2026-12-15T18:00:00.000Z', 17900, 'USD'),
    ('WN2202', 'WN', 'PHX', 'DEN', 'Boeing 737 MAX 8', 178, 168, '2026-12-15T20:00:00.000Z', '2026-12-15T22:00:00.000Z', 16900, 'USD'),
    ('MU5101', 'MU', 'PEK', 'SHA', 'COMAC C919', 168, 158, '2026-12-15T02:00:00.000Z', '2026-12-15T04:30:00.000Z', 108000, 'CNY'),
    ('MU5102', 'MU', 'SHA', 'PEK', 'COMAC C919', 168, 158, '2026-12-15T08:00:00.000Z', '2026-12-15T10:30:00.000Z', 112000, 'CNY')
)
INSERT INTO flight (
    flight_number, airline_id, route_id, aircraft_id, seat_capacity,
    departure_at_utc, arrival_at_utc, fare_minor, fare_currency
)
SELECT seed.flight_number,
       (SELECT airline_id FROM airline WHERE airline_code = seed.airline_code),
       (SELECT route_id FROM route
        WHERE origin_airport_code = seed.origin_code
          AND destination_airport_code = seed.destination_code),
       (SELECT aircraft_id FROM aircraft
        WHERE registration_code = 'DEMO-' ||
              MIN(seed.origin_code, seed.destination_code) || '-' ||
              MAX(seed.origin_code, seed.destination_code)
          AND model = seed.aircraft_model AND capacity = seed.aircraft_capacity),
       seed.seat_capacity, seed.departure_at_utc, seed.arrival_at_utc,
       seed.fare_minor, seed.fare_currency
FROM flight_seed seed
WHERE EXISTS (SELECT 1 FROM airline WHERE airline_code = seed.airline_code AND active = 1)
  AND EXISTS (SELECT 1 FROM route
              WHERE origin_airport_code = seed.origin_code
                AND destination_airport_code = seed.destination_code
                AND route_status = 'ACTIVE')
  AND EXISTS (SELECT 1 FROM aircraft
              WHERE registration_code = 'DEMO-' ||
                    MIN(seed.origin_code, seed.destination_code) || '-' ||
                    MAX(seed.origin_code, seed.destination_code)
                AND model = seed.aircraft_model AND capacity = seed.aircraft_capacity)
ON CONFLICT (airline_id, flight_number, departure_at_utc) DO NOTHING;

-- Public classroom identities. Verifiers use the documented
-- pbkdf2-sha256$iterations$salt-base64url$hash-base64url format.
INSERT INTO user_account (email_normalized, password_verifier, role, created_at_utc)
VALUES
    ('demo.customer01@flight-resv.test', 'pbkdf2-sha256$600000$7E6x0n_bMqAY_E1PRAJpTw$boM_mQ_u9oZYZ81ky2cZ-CBDRCG-aFwK2W5pq97CFAw', 'CUSTOMER', '2026-11-01T09:00:00.000Z'),
    ('demo.customer02@flight-resv.test', 'pbkdf2-sha256$600000$NQFt-uc3nwwFFygh_dVDnA$4hv42xR-5iGu1OiAMad-zrC6qa0Swxtk0BixRS_ihGk', 'CUSTOMER', '2026-11-01T09:01:00.000Z'),
    ('demo.customer03@flight-resv.test', 'pbkdf2-sha256$600000$h_yIgPa5eJ9i8r0diqwO_g$QsfH10bbzz6dn7-62dMVegrvMIpvSFvT7T_em9BVH9I', 'CUSTOMER', '2026-11-01T09:02:00.000Z'),
    ('demo.agent@flight-resv.test', 'pbkdf2-sha256$600000$SODtewgvYQhz7ve24UpAyg$A3ek6cBaywcDMJ7VvuZcvkXaT6N2LqWp8bjMvzd0ScE', 'FLIGHT_AGENT', '2026-11-01T09:03:00.000Z'),
    ('demo.admin@flight-resv.test', 'pbkdf2-sha256$600000$1jaGSt-i6wYs0BMRqQ6ung$Uzz93lDjd3q4AXgzMlAstIMKkT9WVsG7iDi-GUt1vXo', 'SYSTEM_ADMINISTRATOR', '2026-11-01T09:04:00.000Z')
ON CONFLICT (email_normalized) DO NOTHING;

WITH customer_seed (
    email_normalized, first_name, last_name, contact_email, created_at_utc
) AS (VALUES
    ('demo.customer01@flight-resv.test', 'Avery', 'Morgan', 'demo.customer01@flight-resv.test', '2026-11-01T09:05:00.000Z'),
    ('demo.customer02@flight-resv.test', 'Sam', 'Rivera', 'demo.customer02@flight-resv.test', '2026-11-01T09:06:00.000Z'),
    ('demo.customer03@flight-resv.test', 'Jordan', 'Kim', 'demo.customer03@flight-resv.test', '2026-11-01T09:07:00.000Z')
)
INSERT INTO customer_profile (account_id, first_name, last_name, contact_email, created_at_utc)
SELECT account.account_id, seed.first_name, seed.last_name,
       seed.contact_email, seed.created_at_utc
FROM customer_seed seed
JOIN user_account account
  ON account.email_normalized = seed.email_normalized
 AND account.role = 'CUSTOMER'
WHERE NOT EXISTS (
    SELECT 1 FROM customer_profile profile WHERE profile.account_id = account.account_id
)
ON CONFLICT (account_id) DO NOTHING;

WITH reservation_seed (
    booking_request_key, confirmation_code, customer_email, airline_code,
    origin_code, destination_code, flight_number, departure_at_utc,
    status, passenger_count, total_minor, currency, booked_at_utc,
    cancelled_at_utc, current_revision_no
) AS (VALUES
    ('DEMO-REQUEST-001', 'DEMO-CONFIRM-001', 'demo.customer01@flight-resv.test', 'DL', 'ATL', 'DFW', 'DL1021', '2026-12-15T13:00:00.000Z', 'CONFIRMED', 2, 37800, 'USD', '2026-11-10T14:00:00.000Z', NULL, 2),
    ('DEMO-REQUEST-002', 'DEMO-CONFIRM-002', 'demo.customer02@flight-resv.test', 'AC', 'YVR', 'YYZ', 'AC112', '2026-12-15T16:00:00.000Z', 'PENDING_PAYMENT', 1, 49800, 'CAD', '2026-11-11T15:00:00.000Z', NULL, 1),
    ('DEMO-REQUEST-003', 'DEMO-CONFIRM-003', 'demo.customer03@flight-resv.test', 'CX', 'HKG', 'TPE', 'CX450', '2026-12-15T01:00:00.000Z', 'CANCELLED', 1, 186000, 'HKD', '2026-11-12T09:00:00.000Z', '2026-11-12T09:10:00.000Z', 2)
)
INSERT INTO reservation (
    customer_id, flight_id, confirmation_code, booking_request_key, status,
    passenger_count, total_minor, currency, booked_at_utc, cancelled_at_utc,
    current_revision_no
)
SELECT profile.customer_id, flight.flight_id,
       seed.confirmation_code, seed.booking_request_key, seed.status,
       seed.passenger_count, seed.total_minor, seed.currency,
       seed.booked_at_utc, seed.cancelled_at_utc, seed.current_revision_no
FROM reservation_seed seed
JOIN user_account account
  ON account.email_normalized = seed.customer_email
 AND account.role = 'CUSTOMER'
JOIN customer_profile profile
  ON profile.account_id = account.account_id
JOIN airline
  ON airline.airline_code = seed.airline_code
JOIN route
  ON route.origin_airport_code = seed.origin_code
 AND route.destination_airport_code = seed.destination_code
JOIN flight
  ON flight.airline_id = airline.airline_id
 AND flight.route_id = route.route_id
 AND flight.flight_number = seed.flight_number
 AND flight.departure_at_utc = seed.departure_at_utc
WHERE NOT EXISTS (
    SELECT 1 FROM reservation existing
    WHERE existing.booking_request_key = seed.booking_request_key
)
ON CONFLICT (booking_request_key) DO NOTHING;

WITH revision_seed (
    booking_request_key, revision_no, actor_email, action, status, changed_at_utc
) AS (VALUES
    ('DEMO-REQUEST-001', 1, 'demo.customer01@flight-resv.test', 'CREATED', 'PENDING_PAYMENT', '2026-11-10T14:00:00.000Z'),
    ('DEMO-REQUEST-001', 2, 'demo.customer01@flight-resv.test', 'CONFIRMED', 'CONFIRMED', '2026-11-10T14:02:00.000Z'),
    ('DEMO-REQUEST-002', 1, 'demo.customer02@flight-resv.test', 'CREATED', 'PENDING_PAYMENT', '2026-11-11T15:00:00.000Z'),
    ('DEMO-REQUEST-003', 1, 'demo.customer03@flight-resv.test', 'CREATED', 'PENDING_PAYMENT', '2026-11-12T09:00:00.000Z'),
    ('DEMO-REQUEST-003', 2, 'demo.agent@flight-resv.test', 'CANCELLED', 'CANCELLED', '2026-11-12T09:10:00.000Z')
)
INSERT INTO reservation_revision (
    reservation_id, revision_no, flight_id, changed_by_account_id, action,
    status, passenger_count, total_minor, currency, airline_code_snapshot,
    flight_number_snapshot, origin_airport_code_snapshot,
    destination_airport_code_snapshot, origin_time_zone_id_snapshot,
    destination_time_zone_id_snapshot, departure_at_utc_snapshot,
    arrival_at_utc_snapshot, changed_at_utc
)
SELECT reservation.reservation_id, seed.revision_no, reservation.flight_id,
       actor.account_id, seed.action, seed.status, reservation.passenger_count,
       reservation.total_minor, reservation.currency, airline.airline_code,
       flight.flight_number, origin.airport_code, destination.airport_code,
       origin.time_zone_id, destination.time_zone_id,
       flight.departure_at_utc, flight.arrival_at_utc, seed.changed_at_utc
FROM revision_seed seed
JOIN reservation
  ON reservation.booking_request_key = seed.booking_request_key
JOIN user_account actor
  ON actor.email_normalized = seed.actor_email
JOIN flight
  ON flight.flight_id = reservation.flight_id
JOIN airline
  ON airline.airline_id = flight.airline_id
JOIN route
  ON route.route_id = flight.route_id
JOIN airport origin
  ON origin.airport_code = route.origin_airport_code
JOIN airport destination
  ON destination.airport_code = route.destination_airport_code
WHERE NOT EXISTS (
    SELECT 1 FROM reservation_revision existing
    WHERE existing.reservation_id = reservation.reservation_id
      AND existing.revision_no = seed.revision_no
)
ON CONFLICT (reservation_id, revision_no) DO NOTHING;

WITH payment_seed (
    booking_request_key, priced_revision_no, attempt_key, amount_minor,
    currency, method, status, attempted_at_utc, completed_at_utc
) AS (VALUES
    ('DEMO-REQUEST-001', 1, 'DEMO-PAYMENT-001', 37800, 'USD', 'SIMULATED_CARD', 'SUCCEEDED', '2026-11-10T14:01:00.000Z', '2026-11-10T14:02:00.000Z'),
    ('DEMO-REQUEST-002', 1, 'DEMO-PAYMENT-002', 49800, 'CAD', 'SIMULATED_CARD', 'PENDING', '2026-11-11T15:01:00.000Z', NULL),
    ('DEMO-REQUEST-003', 1, 'DEMO-PAYMENT-003', 186000, 'HKD', 'SIMULATED_CARD', 'FAILED', '2026-11-12T09:05:00.000Z', '2026-11-12T09:06:00.000Z')
)
INSERT INTO payment_record (
    reservation_id, priced_revision_no, attempt_key, amount_minor, currency,
    method, status, attempted_at_utc, completed_at_utc
)
SELECT reservation.reservation_id, seed.priced_revision_no, seed.attempt_key,
       seed.amount_minor, seed.currency, seed.method, seed.status,
       seed.attempted_at_utc, seed.completed_at_utc
FROM payment_seed seed
JOIN reservation
  ON reservation.booking_request_key = seed.booking_request_key
JOIN reservation_revision revision
  ON revision.reservation_id = reservation.reservation_id
 AND revision.revision_no = seed.priced_revision_no
WHERE NOT EXISTS (
    SELECT 1 FROM payment_record existing WHERE existing.attempt_key = seed.attempt_key
)
ON CONFLICT (attempt_key) DO NOTHING;
