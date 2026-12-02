-- V1: initial schema for users, expense requests and the audit trail.

CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name     VARCHAR(255) NOT NULL,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(30)  NOT NULL
                  CHECK (role IN ('EMPLOYEE', 'TEAM_APPROVER', 'SENIOR_APPROVER')),
    created_at    TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE TABLE expense_requests (
    id                      UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    employee_id             UUID          NOT NULL REFERENCES users (id),
    description             TEXT          NOT NULL,
    amount                  NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    currency                CHAR(3)       NOT NULL,
    category                VARCHAR(50)   NOT NULL,
    status                  VARCHAR(20)   NOT NULL
                            CHECK (status IN ('PENDING_REVIEW', 'APPROVED', 'REJECTED')),
    required_approver_role  VARCHAR(30)   NOT NULL
                            CHECK (required_approver_role IN ('EMPLOYEE', 'TEAM_APPROVER', 'SENIOR_APPROVER')),
    decided_by              UUID          REFERENCES users (id),
    decision_comment        TEXT,
    decided_at              TIMESTAMP,
    created_at              TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP     NOT NULL DEFAULT now(),
    -- Optimistic locking: JPA increments this on every update, so two
    -- approvers saving the same expense at once cannot silently overwrite each other.
    version                 BIGINT        NOT NULL DEFAULT 0
);

CREATE TABLE audit_log (
    id           UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    expense_id   UUID        NOT NULL REFERENCES expense_requests (id),
    actor_id     UUID        REFERENCES users (id),
    actor_type   VARCHAR(20) NOT NULL
                 CHECK (actor_type IN ('USER', 'AGENT', 'SYSTEM')),
    action       VARCHAR(30) NOT NULL
                 CHECK (action IN ('SUBMITTED', 'ROUTED', 'APPROVED', 'REJECTED', 'APPROVAL_DENIED')),
    from_status  VARCHAR(20),
    to_status    VARCHAR(20),
    comment      TEXT,
    created_at   TIMESTAMP   NOT NULL DEFAULT now()
);

CREATE INDEX idx_expense_requests_employee_id ON expense_requests (employee_id);
CREATE INDEX idx_expense_requests_status_role ON expense_requests (status, required_approver_role);
CREATE INDEX idx_audit_log_expense_id         ON audit_log (expense_id);
