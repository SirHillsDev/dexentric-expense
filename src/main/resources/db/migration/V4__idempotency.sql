-- V4: idempotent expense creation.
-- V3 is already applied to existing databases, so this change lives in its own migration.

ALTER TABLE expense_requests
    ADD COLUMN idempotency_key VARCHAR(100),
    ADD COLUMN request_hash    CHAR(64);

-- One key per employee. Rows without a key (the normal case) are not constrained.
CREATE UNIQUE INDEX uq_expense_requests_employee_key
    ON expense_requests (employee_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
