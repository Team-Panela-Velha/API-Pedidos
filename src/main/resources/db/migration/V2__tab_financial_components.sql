DO $$
BEGIN
    -- On an empty database, Hibernate creates these columns from the entity.
    IF to_regclass('public.tab') IS NOT NULL THEN
        ALTER TABLE tab ALTER COLUMN total_value TYPE NUMERIC(12, 2);
        ALTER TABLE tab ADD COLUMN IF NOT EXISTS subtotal NUMERIC(12, 2);
        ALTER TABLE tab ADD COLUMN IF NOT EXISTS service_fee_rate NUMERIC(5, 4);
        ALTER TABLE tab ADD COLUMN IF NOT EXISTS service_fee_amount NUMERIC(12, 2);
        ALTER TABLE tab ADD COLUMN IF NOT EXISTS discount_base NUMERIC(12, 2);
        ALTER TABLE tab ADD COLUMN IF NOT EXISTS discount_rate NUMERIC(5, 4);
        ALTER TABLE tab ADD COLUMN IF NOT EXISTS discount_amount NUMERIC(12, 2);

        -- Preserve historical totals; new calculations use the approved pricing policy.
        UPDATE tab
        SET subtotal = total_value,
            service_fee_rate = 0,
            service_fee_amount = 0,
            discount_base = total_value,
            discount_rate = 0,
            discount_amount = 0
        WHERE subtotal IS NULL OR service_fee_rate IS NULL OR service_fee_amount IS NULL
           OR discount_base IS NULL OR discount_rate IS NULL OR discount_amount IS NULL;

        ALTER TABLE tab ALTER COLUMN subtotal SET NOT NULL;
        ALTER TABLE tab ALTER COLUMN service_fee_rate SET NOT NULL;
        ALTER TABLE tab ALTER COLUMN service_fee_rate SET DEFAULT 0.0500;
        ALTER TABLE tab ALTER COLUMN service_fee_amount SET NOT NULL;
        ALTER TABLE tab ALTER COLUMN discount_base SET NOT NULL;
        ALTER TABLE tab ALTER COLUMN discount_rate SET NOT NULL;
        ALTER TABLE tab ALTER COLUMN discount_amount SET NOT NULL;
    END IF;
END $$;
