-- When an order joined its date: placed on it, rescheduled to it, or put back to it from another
-- date (BR-71). A publication compares it with the solve's request, so an order that joined after
-- the solve began is reported as new. No order is stored before placing one is built (#202), so
-- the table is empty everywhere and the column needs no default. Like the cancellation's time, it
-- is never after the last change, which the load check enforces (ADR-127 decision 1). V11's grants
-- on the table cover the new column.
ALTER TABLE orders.customer_order ADD COLUMN placed_at timestamptz NOT NULL;
