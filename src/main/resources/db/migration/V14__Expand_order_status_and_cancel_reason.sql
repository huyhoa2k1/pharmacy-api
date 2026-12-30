ALTER TABLE public.orders DROP CONSTRAINT IF EXISTS orders_status_check;

UPDATE public.orders SET status = 'PENDING_CONFIRM', slug_status = 'pending_confirm' WHERE status = 'CONFIRM';

ALTER TABLE public.orders
    ADD CONSTRAINT orders_status_check CHECK (status IN (
        'PENDING_CONFIRM', 'CONFIRMED', 'PACKING', 'DELIVERY', 'DELIVERED', 'COMPLETE', 'CANCEL'));

ALTER TABLE public.orders
    ADD COLUMN IF NOT EXISTS cancel_reason varchar(50),
    ADD COLUMN IF NOT EXISTS cancel_note varchar(500),
    ADD COLUMN IF NOT EXISTS cancelled_by varchar(20),
    ADD COLUMN IF NOT EXISTS cancelled_at timestamp,
    ADD COLUMN IF NOT EXISTS status_changed_at timestamp;

UPDATE public.orders SET status_changed_at = updated_at WHERE status_changed_at IS NULL;
