-- Customer-specific visible-delivery receipts for the shared monthly selection.
CREATE TABLE customer_promotion_display_receipt (
    month_start TEXT COLLATE BINARY NOT NULL
        CHECK (length(month_start) = 10
            AND month_start GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-01'),
    customer_id INTEGER NOT NULL CHECK (customer_id > 0),
    displayed_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(displayed_at_utc) = 24
            AND displayed_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    CONSTRAINT pk_customer_promotion_display_receipt
        PRIMARY KEY (month_start, customer_id),
    CONSTRAINT fk_customer_promotion_receipt_month
        FOREIGN KEY (month_start)
        REFERENCES monthly_promotion_selection (month_start)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_customer_promotion_receipt_customer
        FOREIGN KEY (customer_id)
        REFERENCES customer_profile (customer_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_customer_promotion_receipt_customer
    ON customer_promotion_display_receipt (customer_id);

-- Structured metadata is available for future checkout integration;
ALTER TABLE promotion ADD COLUMN coupon_code TEXT
    CHECK (coupon_code IS NULL OR
        (length(coupon_code) BETWEEN 3 AND 24 AND coupon_code NOT GLOB '*[^A-Z0-9]*'));
ALTER TABLE promotion ADD COLUMN discount_percent INTEGER
    CHECK (discount_percent IS NULL OR
        (typeof(discount_percent) = 'integer' AND discount_percent BETWEEN 1 AND 100));
ALTER TABLE promotion ADD COLUMN destination_airport_code TEXT
    REFERENCES airport (airport_code) ON UPDATE RESTRICT ON DELETE RESTRICT;
CREATE INDEX ix_promotion_destination_airport
    ON promotion (destination_airport_code);
CREATE UNIQUE INDEX uq_promotion_coupon_code
    ON promotion (coupon_code COLLATE NOCASE)
    WHERE coupon_code IS NOT NULL;

CREATE TRIGGER ck_promotion_coupon_metadata_insert
BEFORE INSERT ON promotion
WHEN NOT (
    (NEW.coupon_code IS NULL AND NEW.discount_percent IS NULL AND NEW.destination_airport_code IS NULL)
    OR
    (NEW.coupon_code IS NOT NULL AND NEW.discount_percent IS NOT NULL AND NEW.destination_airport_code IS NOT NULL)
)
BEGIN
    SELECT RAISE(ABORT, 'promotion coupon code, percentage, and destination must be set together');
END;

CREATE TRIGGER ck_promotion_coupon_metadata_update
BEFORE UPDATE OF coupon_code, discount_percent, destination_airport_code ON promotion
WHEN NOT (
    (NEW.coupon_code IS NULL AND NEW.discount_percent IS NULL AND NEW.destination_airport_code IS NULL)
    OR
    (NEW.coupon_code IS NOT NULL AND NEW.discount_percent IS NOT NULL AND NEW.destination_airport_code IS NOT NULL)
)
BEGIN
    SELECT RAISE(ABORT, 'promotion coupon code, percentage, and destination must be set together');
END;

-- Fictional demonstration campaigns;
WITH campaigns(title, message, coupon_code, discount_percent, destination_airport_code) AS (VALUES
    ('London Calling', 'Make London your next city escape, from riverside walks to West End evenings. Save 10% on eligible flights arriving at London Heathrow (LHR). Enter LONDON10 at checkout.', 'LONDON10', 10, 'LHR'),
    ('Paris for Less', 'Trade your usual weekend for Parisian cafes, galleries, and walks along the Seine. Save 15% on eligible flights arriving at Paris Charles de Gaulle (CDG). Enter PARIS15 at checkout.', 'PARIS15', 15, 'CDG'),
    ('Discover Tokyo', 'Discover Tokyo, from neighbourhood ramen shops to the lights of Shibuya. Save 12% on eligible flights arriving at Tokyo Haneda (HND). Enter TOKYO12 at checkout.', 'TOKYO12', 12, 'HND'),
    ('Dubai City Escape', 'Plan a Dubai getaway with waterfront dining, desert landscapes, and skyline views. Save 15% on eligible flights arriving at Dubai (DXB). Enter DUBAI15 at checkout.', 'DUBAI15', 15, 'DXB'),
    ('Singapore Awaits', 'Explore Singapore through its hawker centres, gardens, and waterfront neighbourhoods. Save 10% on eligible flights arriving at Singapore Changi (SIN). Enter SINGAPORE10 at checkout.', 'SINGAPORE10', 10, 'SIN'),
    ('Seoul Starts Here', 'Discover Seoul through its palace courtyards, street markets, and late-night food scene. Save 15% on eligible flights arriving at Seoul Incheon (ICN). Enter SEOUL15 at checkout.', 'SEOUL15', 15, 'ICN'),
    ('Istanbul Awaits', 'Discover Istanbul, from Bosphorus views to the lanes of the Grand Bazaar. Save 12% on eligible flights arriving at Istanbul (IST). Enter ISTANBUL12 at checkout.', 'ISTANBUL12', 12, 'IST'),
    ('Madrid Made Possible', 'Make time for Madrid: art-filled afternoons, neighbourhood tapas, and lively plazas. Save 12% on eligible flights arriving at Madrid (MAD). Enter MADRID12 at checkout.', 'MADRID12', 12, 'MAD'),
    ('Your Delhi Connection', 'Reconnect with family or discover Delhi through its historic streets and food markets. Save 10% on eligible flights arriving at Delhi (DEL). Enter DELHI10 at checkout.', 'DELHI10', 10, 'DEL'),
    ('Discover Bogota', 'Discover Bogota through its mountain views, museums, and Colombian coffee culture. Save 15% on eligible flights arriving at Bogota (BOG). Enter BOGOTA15 at checkout.', 'BOGOTA15', 15, 'BOG'),
    ('New York, Next Stop', 'Build your next city break around New York: neighbourhood discoveries, Broadway, and Central Park. Save 10% on eligible flights arriving at New York JFK (JFK). Enter NEWYORK10 at checkout.', 'NEWYORK10', 10, 'JFK'),
    ('Vancouver Weekend Escape', 'Take a Vancouver break with waterfront walks, great food, and mountain views. Save 12% on eligible flights arriving at Vancouver (YVR). Enter VANCOUVER12 at checkout.', 'VANCOUVER12', 12, 'YVR')
)
INSERT INTO promotion (title, message, coupon_code, discount_percent, destination_airport_code, active_from, active_until, active)
SELECT campaigns.title, campaigns.message, campaigns.coupon_code, campaigns.discount_percent,
       campaigns.destination_airport_code, NULL, NULL, 1
FROM campaigns
WHERE NOT EXISTS (
    SELECT 1 FROM promotion existing
    WHERE existing.title = campaigns.title AND existing.message = campaigns.message
);
