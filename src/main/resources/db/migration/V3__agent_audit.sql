-- V3: let the audit trail record agent activity.
-- 1. Tool calls that are not about one expense (e.g. route_for_approval) need an audit row without expense_id.
ALTER TABLE audit_log ALTER COLUMN expense_id DROP NOT NULL;

-- 2. New actions: RECOMMENDED (an agent suggested a decision) and TOOL_INVOKED (any agent tool call).
ALTER TABLE audit_log DROP CONSTRAINT audit_log_action_check;
ALTER TABLE audit_log ADD CONSTRAINT audit_log_action_check
    CHECK (action IN ('SUBMITTED', 'ROUTED', 'APPROVED', 'REJECTED', 'APPROVAL_DENIED',
                      'RECOMMENDED', 'TOOL_INVOKED'));
