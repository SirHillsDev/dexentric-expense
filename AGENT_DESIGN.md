# Agent design: what is deterministic, what AI could assist

The agent layer is a set of **deterministic tools**. The server runs no model and makes no LLM calls.
An external AI agent or orchestrator calls the tools over HTTP:

- `GET /api/agent/tools` returns the catalogue (name, description, JSON Schema for arguments).
- `POST /api/agent/tools/{name}/invoke` with `{"arguments": {...}}` runs one tool.

**Principle:** permissions, limits, and state changes are enforced by code. The model can suggest,
but it never decides and it never has write access beyond what a deterministic tool exposes.

## Deterministic (code decides, always)

| Decision | Where it is enforced |
|---|---|
| Argument shape: unknown fields, missing fields, types, ranges, enum values | `ArgumentValidator`. Unknown or missing fields return 400 with all problems listed. |
| Expense field rules (description length, positive amount, supported currency and category) | Bean validation on `CreateExpenseRequest`, run by the same validator the REST API uses. |
| Which tool a role may call | `ToolRegistry`, coarse check in `AgentToolServiceImpl` (e.g. only employees create). |
| Approver routing by amount (threshold) | `ApprovalRoutingServiceImpl`. Documented limit: no currency conversion. |
| Who may decide which request | `ApprovalRoutingServiceImpl.canDecide` plus `ExpenseServiceImpl` checks. |
| Self-approval block, pending-only state, reject needs a comment | `ExpenseServiceImpl.decide`. |
| Visibility (who may read which request) | `ExpenseServiceImpl.canView`. |
| **Agent may only recommend** | `ExpenseServiceImpl.decide`: when the actor type is AGENT, the request stays `PENDING_REVIEW` and a `RECOMMENDED` audit row is written. |
| Final approval or rejection | Only a human `USER` call to `POST /api/expenses/{id}/approve` or `/reject`. |
| Every tool call is logged | `ToolAuditRecorder` writes `TOOL_INVOKED` in its own transaction, so the log survives failures. |

## Where AI could assist (never decide)

| Idea | Why it is a good fit for AI | Guardrail |
|---|---|---|
| Summarise receipt text into a description | Turns messy OCR text into a readable line | The summary is a draft the employee confirms. Its input is validated like any other description. |
| Suggest a category | Free-text to one of five fixed categories | The output must be one of the enum values, checked by the same validator. A human can change it. |
| Flag anomalies or likely duplicates | Pattern spotting over history | The flag is a comment or an extra audit row, not a block. Rules still decide routing and state. |
| Draft approver notification text | Wording only | The mock notifier sends a fixed message. A drafted text would be shown to a human before sending. |
| Explain a rejection to the employee | Clearer wording of the approver's comment | The approver's comment stays the record. The explanation is extra text. |

## Why approval and payment stay human

- **Accountability.** Approval is a legal and financial commitment. A named person must own it, and an audit
  trail must show who. A model cannot be held accountable.
- **Prompt injection.** Receipt text and comments are untrusted. An attacker could hide instructions in them.
  If the model could approve, a crafted receipt could approve itself. Keeping approval in deterministic code
  with a human call closes that path.
- **Errors are costly and hard to reverse.** Payments cannot be recalled easily. Human review is a control.
- **Audit and policy.** Policy wording may change. A deterministic rule can be reviewed and tested. A model's
  behaviour cannot be proven the same way.
- **Scope of this prototype.** There is no payment integration. The mock notifier only logs.

## What the audit trail shows for an agent

For each agent action the trail records:

- `actor_type = AGENT`, with the user id from the caller's JWT.
- `TOOL_INVOKED` rows: tool name, outcome (`SUCCESS` or `FAILED: reason`), and the arguments as sent.
- Domain rows: `SUBMITTED`, `ROUTED`, `RECOMMENDED`, and `APPROVAL_DENIED` as applicable.

## Known limits (prototype)

- The agent acts with the caller's own token, so it has the same reach as that user. A separate agent
  credential with narrower scopes is the next step.
- Tool arguments are stored in the audit row as sent, including free-text descriptions. Treat the audit
  table as sensitive.
- Repeated agent recommendations each add a row. There is no de-duplication.
