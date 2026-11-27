DO $$
BEGIN
    -- On an empty database Hibernate creates the initial schema after Flyway.
    -- Existing installations receive the backfill and constraints here.
    IF to_regclass('public.orders') IS NOT NULL THEN
        ALTER TABLE orders ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;
        UPDATE orders
        SET status = CASE WHEN delivered = TRUE THEN 'DELIVERED' ELSE 'RECEIVED' END
        WHERE status IS NULL
           OR status NOT IN ('RECEIVED', 'IN_PREPARATION', 'READY', 'DELIVERED', 'CANCELLED');

        UPDATE orders SET status = 'DELIVERED'
        WHERE delivered = TRUE AND status NOT IN ('DELIVERED', 'CANCELLED');
        UPDATE orders SET delivered = TRUE
        WHERE status = 'DELIVERED' AND delivered IS DISTINCT FROM TRUE;
        UPDATE orders SET delivered_at = COALESCE(delivered_at, status_updated_at, created_at, CURRENT_TIMESTAMP)
        WHERE status = 'DELIVERED' AND delivered_at IS NULL;
        UPDATE orders SET cancelled_at = COALESCE(cancelled_at, status_updated_at, created_at, CURRENT_TIMESTAMP)
        WHERE status = 'CANCELLED' AND cancelled_at IS NULL;

        UPDATE orders
        SET status_updated_at = COALESCE(status_updated_at, created_at, CURRENT_TIMESTAMP)
        WHERE status_updated_at IS NULL;

        ALTER TABLE orders ALTER COLUMN status SET DEFAULT 'RECEIVED';
        ALTER TABLE orders ALTER COLUMN status SET NOT NULL;
    END IF;

    IF to_regclass('public.order_item') IS NOT NULL AND to_regclass('public.orders') IS NOT NULL THEN
        UPDATE order_item oi SET status = o.status
        FROM orders o
        WHERE oi.order_id = o.id AND oi.status IS DISTINCT FROM o.status;
    END IF;

    IF to_regclass('public.item_extra') IS NOT NULL THEN
        -- Existing rows represent one unit and retain their price snapshots.
        ALTER TABLE item_extra ADD COLUMN IF NOT EXISTS quantity SMALLINT NOT NULL DEFAULT 1;
        ALTER TABLE item_extra DROP CONSTRAINT IF EXISTS ck_item_extra_quantity;
        ALTER TABLE item_extra ADD CONSTRAINT ck_item_extra_quantity CHECK (quantity BETWEEN 1 AND 3);
    END IF;
END $$;
