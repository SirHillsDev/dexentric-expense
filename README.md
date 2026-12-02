# Employee Expense Approval Automation

A Spring Boot 4 / Java 25 API. Employees submit expenses. Approvers approve or reject them. Amounts above a
threshold need a senior approver. Every action goes to an audit trail. A deterministic agent tool layer lets an
AI orchestrator submit, look up, and recommend on expenses, but it never decides. See
[`AGENT_DESIGN.md`](AGENT_DESIGN.md) for the reasoning.

This is a prototype. Read the [Implemented / Mocked / Incomplete](#implemented--mocked--incomplete) table before
relying on it.

---

## Setup and run

### Prerequisites

- JDK 25 (`java -version` must report 25)
- Docker (for the PostgreSQL 16 database, and for the integration test)

### Option A: database in Docker, app on your machine (recommended for development)

1. Start PostgreSQL. `docker-compose.yml` defines only the database:

   ```bash
   docker compose up -d
   ```

   PostgreSQL listens on host port **5433** (container port 5432). Credentials: database `expense`, user
   `expense`, password `expense`. These are local development values only.

2. Run the app. On macOS or Linux:

   ```bash
   SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run
   ```

   On Windows PowerShell:

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = "local"; .\mvnw.cmd spring-boot:run
   ```

   Flyway applies the migrations on first start. Watch for `Successfully applied`. The API listens on
   `http://localhost:8080`.

3. Check it:

   ```bash
   curl -s http://localhost:8080/actuator/health        # {"status":"UP"}
   # Swagger UI: http://localhost:8080/swagger-ui.html
   ```

### Option B: the whole app in Docker

The `Dockerfile` builds the app image. `docker-compose.yml` does not run it, so start the database with
compose and the app separately:

```bash
docker compose up -d
docker build -t expense-req .
docker run --rm -p 8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5433/expense \
  -e SPRING_DATASOURCE_USERNAME=expense \
  -e SPRING_DATASOURCE_PASSWORD=expense \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  expense-req
```

Pass `JWT_SECRET` explicitly here. See [Security notes](#security-notes) for why.

### Configuration

Every setting is an environment variable. `.env.example` lists them with placeholder values. Do not commit a
real `.env`.

| Variable | Default | Purpose |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5433/expense` | JDBC URL |
| `SPRING_DATASOURCE_USERNAME` / `_PASSWORD` | `expense` / `expense` | Database credentials |
| `JWT_SECRET` | committed dev value (see [Security notes](#security-notes)) | HMAC key, at least 32 bytes |
| `JWT_EXPIRY_MINUTES` | `60` | Token lifetime |
| `EXPENSE_APPROVAL_THRESHOLD` | `500` | Amounts above this go to a senior approver |
| `ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated browser origins (CORS) |
| `PORT` | `8080` | HTTP port |
| `SPRING_PROFILES_ACTIVE` | unset | `local` for the dev profile (see Security notes) |

### Run the tests

The integration test starts PostgreSQL in Docker, so Docker must be running.

```bash
./mvnw test            # Windows: .\mvnw.cmd test
```

42 tests across six classes: the approval rules, the service state machine, the argument validator, JWT, login,
and an end-to-end workflow test.

---

## Demo credentials

All three accounts share the password **`Password123!`**. They are seeded by migration `V2__seed_users.sql`.
They are for demos only.

| Email | Role | Can do |
|---|---|---|
| `employee@example.com` | `EMPLOYEE` | Submit expenses, see their own |
| `team.approver@example.com` | `TEAM_APPROVER` | Decide requests up to the threshold |
| `senior.approver@example.com` | `SENIOR_APPROVER` | Decide any request, including team-level ones |

---

## Minimum demo: curl walkthrough

The commands assume the app runs on `http://localhost:8080`. The shell variables below use bash syntax.
Replace the IDs with the values your own responses return.

### 0. Log in as each role

```bash
BASE=http://localhost:8080
login() {
  curl -s -X POST $BASE/api/auth/login -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1\",\"password\":\"Password123!\"}" | sed -E 's/.*"token":"([^"]+)".*/\1/'
}
EMP=$(login employee@example.com)
TEAM=$(login team.approver@example.com)
SEN=$(login senior.approver@example.com)
```

A failed login returns `401` with `Invalid email or password`. The response does not say whether the email exists.

### 1. Valid submit: routes to a team approver

```bash
curl -s -w '\nHTTP %{http_code}\n' -X POST $BASE/api/expenses \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' \
  -d '{"description":"Taxi to client site","amount":250,"currency":"USD","category":"TRAVEL"}'
```

Expect `201`, `"status":"PENDING_REVIEW"`, `"requiredApproverRole":"TEAM_APPROVER"`. Save the `id` as
`SMALL_ID`.

Submit a second one above the threshold:

```bash
curl -s -X POST $BASE/api/expenses \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' \
  -d '{"description":"Conference registration","amount":800,"currency":"USD","category":"OTHER"}'
```

Expect `"requiredApproverRole":"SENIOR_APPROVER"`. Save its `id` as `BIG_ID`.

### 2. Invalid submit: all problems come back at once

```bash
curl -s -w '\nHTTP %{http_code}\n' -X POST $BASE/api/expenses \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' \
  -d '{"description":"","amount":-5,"currency":"XYZ","category":"FOOD"}'
```

Expect `400` with `fieldErrors` for `description`, `amount`, `currency`, and `category`, each listing the
allowed values. No token gives `401`. An approver calling the submit endpoint gets `403`.

### 3. Routing

```bash
curl -s -X POST $BASE/api/agent/tools/route_for_approval/invoke \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' -d '{"arguments":{"amount":500}}'
# {"tool":"route_for_approval","result":{"amount":500,"requiredApproverRole":"TEAM_APPROVER"}}

curl -s -X POST $BASE/api/agent/tools/route_for_approval/invoke \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' -d '{"arguments":{"amount":501}}'
# ... "requiredApproverRole":"SENIOR_APPROVER"
```

### 4. Approve and reject

Approve the small expense as the team approver:

```bash
curl -s -w '\nHTTP %{http_code}\n' -X POST $BASE/api/expenses/$SMALL_ID/approve \
  -H "Authorization: Bearer $TEAM" -H 'Content-Type: application/json' -d '{"comment":"Receipt checked"}'
```

Expect `200` and `"status":"APPROVED"`.

Try to approve the big one as the team approver. It needs a senior:

```bash
curl -s -w '\nHTTP %{http_code}\n' -X POST $BASE/api/expenses/$BIG_ID/approve -H "Authorization: Bearer $TEAM"
```

Expect `403`: `Role TEAM_APPROVER cannot decide a request that requires SENIOR_APPROVER`. The attempt is recorded as
an `APPROVAL_DENIED` audit row.

Reject the big one as the senior. A rejection needs a comment:

```bash
curl -s -w '\nHTTP %{http_code}\n' -X POST $BASE/api/expenses/$BIG_ID/reject \
  -H "Authorization: Bearer $SEN" -H 'Content-Type: application/json' \
  -d '{"comment":"Over policy; resubmit with agenda"}'
```

Expect `200` and `"status":"REJECTED"`. Repeat the call and expect `409` (`Expense is already REJECTED`). A blank
comment gets `400`.

### 5. Audit trail

```bash
curl -s $BASE/api/expenses/$BIG_ID/audit -H "Authorization: Bearer $SEN"
```

Expect oldest first: `SUBMITTED`, `ROUTED` (to `SENIOR_APPROVER`), `APPROVAL_DENIED` (the team approver's
attempt, with its reason), then `REJECTED` (with the comment). Each row has `actorType`, `actorId`, and
`fromStatus`/`toStatus`. The employee can read the same trail for their own expense. Other users get `404`.

### 6. Agent tool call

The agent uses the same JWT as the user it acts for, and the server marks its calls `AGENT`. Here the team
approver's agent recommends approving a new expense:

```bash
# Discover the tools (name, description, JSON Schema for arguments)
curl -s $BASE/api/agent/tools -H "Authorization: Bearer $EMP"

# The employee's agent submits an expense
curl -s -X POST $BASE/api/agent/tools/create_expense_request/invoke \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' \
  -d '{"arguments":{"description":"Printer paper","amount":40,"currency":"GBP","category":"OFFICE_SUPPLIES"}}'
# Save result.id as AGENT_ID

# Malformed arguments: unknown field 'approved' is rejected with 400
curl -s -X POST $BASE/api/agent/tools/create_expense_request/invoke \
  -H "Authorization: Bearer $EMP" -H 'Content-Type: application/json' \
  -d '{"arguments":{"description":"x","amount":1,"currency":"USD","category":"OTHER","approved":true}}'

# The approver's agent recommends approval
curl -s -X POST $BASE/api/agent/tools/approve_expense/invoke \
  -H "Authorization: Bearer $TEAM" -H 'Content-Type: application/json' \
  -d "{\"arguments\":{\"expense_id\":\"$AGENT_ID\",\"comment\":\"Matches receipt\"}}"
# message: "Recommendation recorded. The expense stays PENDING_REVIEW until a human approver decides."

curl -s $BASE/api/expenses/$AGENT_ID -H "Authorization: Bearer $TEAM" | grep -o '"status":"[A-Z_]*"'
# "status":"PENDING_REVIEW"

# Only a human decision changes the status
curl -s -X POST $BASE/api/expenses/$AGENT_ID/approve \
  -H "Authorization: Bearer $TEAM" -H 'Content-Type: application/json' -d '{"comment":"Approved by human"}'

curl -s $BASE/api/expenses/$AGENT_ID/audit -H "Authorization: Bearer $TEAM"
```

The audit shows `TOOL_INVOKED` rows with `actorType: AGENT` (the tool name, outcome, and arguments), a
`RECOMMENDED` row for the agent's suggestion, and then `APPROVED` with `actorType: USER`.

---

## The approval rule

Decided in `ApprovalRoutingServiceImpl`, with no database or clock, so it is unit tested directly.

1. **Routing.** Compare the expense amount with `EXPENSE_APPROVAL_THRESHOLD` (default **500**).
   - `amount <= threshold` → `TEAM_APPROVER`
   - `amount > threshold` → `SENIOR_APPROVER`
2. **Who may decide.** Levels are ordered `EMPLOYEE < TEAM_APPROVER < SENIOR_APPROVER`. An approver may decide a
   request when their level is at or above the level it requires. Senior approvers can decide team requests. Team
   approvers cannot decide senior requests. Employees never decide.
3. **Self-approval is blocked.** Deciding your own expense gives `403` and an `APPROVAL_DENIED` row.
4. **Only pending requests change.** A decided request returns `409`.
5. **A rejection needs a comment.** A blank comment gives `400`.
6. **Visibility.** The employee sees their own requests. Approvers see pending requests they could decide, and
   requests they decided. Anything else returns `404`, so callers cannot tell that it exists.

**Limitation:** the threshold compares the raw amount, whatever its currency. `500 USD` and `500 NGN` route the
same way. There is no currency conversion.

---

## Architecture and lifecycle

### Packages

| Package | Responsibility |
|---|---|
| `security` | Login, JWT issue and verification (HS256, stateless), the filter, CORS, BCrypt |
| `expense` | REST controller, `ExpenseServiceImpl` (all business rules), routing, entities, DTOs |
| `agent` | Tool catalogue (`ToolRegistry`), strict argument validation, dispatch, `TOOL_INVOKED` audit |
| `audit` | `audit_log` entity and repository |
| `common` | Error handling (`ErrorResponse`), `NotificationService` (mock) |
| `config` | Typed properties (`expense.*`, `jwt.*`) |

Migrations in `src/main/resources/db/migration`: `V1` schema, `V2` demo users, `V3` agent audit actions.

### Endpoints

| Method and path | Who | Notes |
|---|---|---|
| `POST /api/auth/login` | public | Returns a JWT, role, and expiry |
| `POST /api/expenses` | `EMPLOYEE` | Returns 201 with routing decided |
| `GET /api/expenses[?status=]` | any authenticated | Filtered to what the caller can see |
| `GET /api/expenses/{id}` | visible to caller | 404 if not visible |
| `POST /api/expenses/{id}/approve` | approvers | Optional `comment` |
| `POST /api/expenses/{id}/reject` | approvers | `comment` required |
| `GET /api/expenses/{id}/audit` | visible to caller | Oldest first |
| `GET /api/agent/tools` | any authenticated | Catalogue with JSON Schema |
| `POST /api/agent/tools/{name}/invoke` | any authenticated, per tool | `{"arguments": {...}}` |
| `GET /actuator/health` | public | Health check |
| `GET /swagger-ui.html`, `/v3/api-docs` | public | OpenAPI |

### Lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING_REVIEW: POST /api/expenses (SUBMITTED, ROUTED)
    PENDING_REVIEW --> PENDING_REVIEW: agent recommendation (RECOMMENDED, TOOL_INVOKED)
    PENDING_REVIEW --> PENDING_REVIEW: denied attempt (APPROVAL_DENIED)
    PENDING_REVIEW --> APPROVED: human approve (APPROVED)
    PENDING_REVIEW --> REJECTED: human reject (REJECTED)
    APPROVED --> [*]
    REJECTED --> [*]
```

Only a human `USER` call changes the status. `APPROVED` and `REJECTED` are final. Every transition writes an audit
row in the same transaction. A `TOOL_INVOKED` row is written in its own transaction, so it survives a failed call.

### Agent path

```
AI agent ──JWT (user's own token)──► /api/agent/tools/{name}/invoke
                                         │
                       AgentToolController marks the caller as AGENT
                                         │
          AgentToolServiceImpl: role check ─► ArgumentValidator (strict) ─► handler
                                         │                                  │
                                   ToolAuditRecorder               ExpenseService (same rules as REST)
                              TOOL_INVOKED (own transaction)     AGENT decide ⇒ RECOMMENDED, status unchanged
```

---

## Implemented / Mocked / Incomplete

| Area | Status | Detail |
|---|---|---|
| Login and JWT (HS256, stateless, role claim) | **Implemented** | BCrypt passwords; same error for unknown email and wrong password |
| Role-based endpoint access | **Implemented** | `@PreAuthorize` on coarse roles; service enforces fine-grained rules |
| Submit, list, get expenses | **Implemented** | Bean validation with allowed values listed in the error |
| Threshold routing | **Implemented** | `EXPENSE_APPROVAL_THRESHOLD`, default 500 |
| Approve, reject, decision rules | **Implemented** | Level check, self-approval block, pending-only, comment on reject |
| Visibility (404 for hidden requests) | **Implemented** | |
| Audit trail | **Implemented** | `SUBMITTED`, `ROUTED`, `APPROVED`, `REJECTED`, `APPROVAL_DENIED`, `RECOMMENDED`, `TOOL_INVOKED` |
| Optimistic locking | **Implemented** | `version` column |
| Agent tool layer (6 tools, strict args, catalogue) | **Implemented** | Deterministic; no model runs on the server |
| Agent may only recommend | **Implemented** | Enforced in `ExpenseServiceImpl.decide` |
| Flyway migrations, PostgreSQL 16 | **Implemented** | `ddl-auto: validate` |
| Swagger / OpenAPI, health endpoint, CORS | **Implemented** | |
| Automated tests | **Implemented** | 42 tests, all passing at time of writing |
| Notifications to approvers | **Mocked** | `LoggingNotificationService` writes a log line; no email |
| Demo users and password | **Mocked** | Seeded by `V2`. Known password. Demo only |
| Agent identity | **Mocked** | Uses the user's own token. No separate agent credential |
| Currency | **Incomplete** | Amounts are stored as submitted. No conversion; threshold ignores currency |
| Per-category limits | **Incomplete** | Categories exist, but they affect nothing |
| Payment | **Incomplete** | No payment integration |
| Refresh tokens, logout, token revocation | **Incomplete** | Access token only, expires after 60 minutes |
| User management | **Incomplete** | Users come from migrations only. No create, deactivate, or password change |
| Idempotency keys on submit | **Implemented** | `Idempotency-Key` header and agent argument; same key and body replays the original; see "Retries and idempotency" |
| Reliable notifications (outbox) | **Incomplete** | Notification is a direct call, not durable |
| Create response timestamps | **Incomplete** | `POST` responses return `createdAt`/`updatedAt` as `null`. Later reads are correct |
| Pagination on list | **Incomplete** | `GET /api/expenses` returns everything visible |
| Login rate limiting | **Incomplete** | Not implemented |
| `docker compose` runs the app | **Incomplete** | Compose starts PostgreSQL only. The `Dockerfile` is separate and not exercised by the tests |
| Agent action de-duplication | **Incomplete** | Each recommendation adds a row |

---

## Security notes

- **The JWT key has a committed fallback.** `application.yml` sets
  `jwt.secret: ${JWT_SECRET:<committed value>}`. If `JWT_SECRET` is unset, the app starts in any profile and signs
  tokens with a key that is in this repository. Anyone who knows it can forge a token for any user, including a
  senior approver. **Always set `JWT_SECRET` in any shared environment.** Removing the fallback is the first
  improvement below.
- **Demo accounts run everywhere.** Flyway applies `V2__seed_users.sql` to every database, including a deployed
  one. Those three accounts with a known password exist in production unless the migration is changed.
- The `local` profile only supplies the same development secret. It is not a safety switch.
- Tool arguments, including free-text descriptions, are stored in the audit row as sent. Treat the audit table as
  sensitive.

---

## First three improvements before production

1. **Close the security gaps, then add refresh tokens and user management.** Remove the JWT secret fallback so the
   app fails without `JWT_SECRET`. Move the demo seed behind a non-production profile or out of the production
   migrations. Add refresh tokens with revocation, logout, password change, and user create/deactivate. Add login
   rate limiting.
2. **Currency conversion and per-category limits.** Store a rate and its date with each expense, convert before
   routing, and apply the threshold to the converted amount. Move category limits into configuration, so policy
   changes need no code change, and cover them with tests.
3. **A real notification outbox with idempotency keys.** Write notifications in the same transaction as the state
   change (transactional outbox), send them from a worker with retries, and replace the mock with a real email or
   chat provider. Accept an `Idempotency-Key` header on submit and on agent calls, so retries do not create
   duplicate expenses or recommendations.

---

## Deploying to Render

The app is built from the `Dockerfile` in the project root. Render runs it as a Docker web service, and the
database is a Render PostgreSQL instance.

### 1. Create the database

Create a PostgreSQL instance on Render. Copy its **Internal Database URL**. It looks like this:

```
postgres://user:pass@host:5432/db
```

### 2. Create the web service

Create a **Web Service** from this repository, using the **Docker** runtime. Health check path:
`/actuator/health`.

### 3. Set these environment variables

| Variable | Value |
|---|---|
| `SPRING_DATASOURCE_URL` | The Internal Database URL converted to JDBC form: `jdbc:postgresql://host:5432/db` (see below) |
| `SPRING_DATASOURCE_USERNAME` | The database user from the URL |
| `SPRING_DATASOURCE_PASSWORD` | The database password from the URL |
| `JWT_SECRET` | A random string of at least 32 bytes. **Required.** Do not rely on the default. |
| `JWT_EXPIRY_MINUTES` | Optional. Default `60`. |
| `EXPENSE_APPROVAL_THRESHOLD` | Optional. Default `500`. |
| `ALLOWED_ORIGINS` | Comma-separated origins of the frontend, e.g. `https://expense-frontend.onrender.com`. Default `http://localhost:5173`. |

Do **not** set `SPRING_PROFILES_ACTIVE` on Render.

Render sets `PORT` itself, and the app reads it. You do not need to set it.

### Converting the Render URL

Render gives you a `postgres://` URL. Spring needs the JDBC form, and the username and password go in their own
variables. For example, if the Internal Database URL is:

```
postgres://expense_user:s3cret@dpg-abc123-a:5432/expense_db
```

then set:

```
SPRING_DATASOURCE_URL=jdbc:postgresql://dpg-abc123-a:5432/expense_db
SPRING_DATASOURCE_USERNAME=expense_user
SPRING_DATASOURCE_PASSWORD=s3cret
```

Do not put the username or password into the JDBC URL. If your Render URL has no port, leave it out of the JDBC
URL too (the driver defaults to 5432).

### 4. Verify

- `GET https://<your-service>.onrender.com/actuator/health` returns `{"status":"UP"}`.
- Flyway runs the migrations on first start. Watch the logs for `Successfully applied`.
- Remember the demo accounts are created by `V2` on this database too. See [Security notes](#security-notes).

---

## Retries and idempotency

Network retries can send the same submit twice. To make that safe, send an `Idempotency-Key` header
with `POST /api/expenses`:

```bash
curl -s -X POST $BASE/api/expenses -H "Authorization: Bearer $EMP" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: 6f1c2a9e-retry-demo-1' \
  -d '{"description":"Taxi","amount":250,"currency":"USD","category":"TRAVEL"}'
```

- **Same key and same body:** the retry gets `200` and the original expense. No new row, audit row, or notification.
- **Same key and a different body:** `409` with `Idempotency-Key was already used with a different request`.
- **No key:** every call creates a new expense, as before.
- **Scope:** keys are per employee. Two employees can use the same key without clashing.
- **Matching:** the body is compared by a SHA-256 hash of the normalised fields (trimmed description, amount
  without trailing zeros, currency, category). A key is 1 to 100 characters.
- **Race:** two simultaneous requests with the same key can both try to insert. A unique index lets one win,
  and the loser re-reads and returns the winner's row.

The agent tool `create_expense_request` accepts an optional `idempotency_key` argument and follows the same rules.

Approve and reject need no key. A second approve or reject on a processed request returns `409`, so a retry
after a timeout cannot apply the decision twice.

## Configuration reference

All settings come from environment variables. `.env.example` lists every one with placeholder values.
Do not commit a real `.env`.
