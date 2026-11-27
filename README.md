# CareCircle

A shared app that makes sure Mom never gets her medication twice, or not at all, when several people are caring for her.

> Portfolio project using fictional data only. It is not a medical device.

## Project layout

| Path | What it is |
| --- | --- |
| `backend/` | Spring Boot 3 API (Java 21, Maven). Code is organised by feature: `auth`, `circle`, `medication`, `dose`, `escalation`, `notification`, `audit`. |
| `backend/src/main/resources/db/migration/` | Flyway SQL migrations. These define the database schema. |
| `frontend/` | React + TypeScript app (Vite, React Router, TanStack Query). |
| `docker-compose.yml` | Local Postgres, Redis and RabbitMQ. |
| `.github/workflows/ci.yml` | CI: builds and tests the backend and frontend on every push. |

## Running locally

Prerequisites: Java 21, Node 24, and Docker Desktop (or another Docker runtime).

```bash
# 1. Start Postgres, Redis and RabbitMQ
docker compose up -d

# 2. Start the API on http://localhost:8080 (Flyway creates the tables on startup)
cd backend && ./mvnw spring-boot:run

# 3. In another terminal, start the frontend on http://localhost:5173
cd frontend && npm install && npm run dev
```

Health check: http://localhost:8080/actuator/health

## API so far

| Method | Path | Who |
| --- | --- | --- |
| POST | `/api/auth/register`, `/login`, `/refresh`, `/logout` | anyone |
| GET | `/api/me` | logged in |
| POST / GET | `/api/circles` | logged in (create / list mine) |
| GET | `/api/circles/{id}`, `/api/circles/{id}/members` | any member |
| PATCH / DELETE | `/api/circles/{id}/members/{userId}` | admin |
| PUT | `/api/circles/{id}/escalation-order` | admin |
| POST / GET | `/api/circles/{id}/invites` | admin |
| GET | `/api/invites/{token}` | anyone with the link |
| POST | `/api/invites/{token}/accept` | the invited email only |
| GET | `/api/circles/{id}/medications`, `/medications/{medId}` | any member |
| POST / PUT / DELETE | `/api/circles/{id}/medications[/{medId}]` | admin (DELETE stops the medication, history is kept) |
| GET | `/api/medications/{medId}/schedules` | any member |
| POST / PUT / DELETE | `/api/medications/{medId}/schedules[/{scheduleId}]` | admin |
| GET | `/api/circles/{id}/timeline?date=YYYY-MM-DD` | any member (no date = today in the recipient's time zone) |
| POST | `/api/doses/{id}/administer` (optional `Idempotency-Key` header) | admin, caregiver |
| POST | `/api/doses/{id}/skip` with `{ "reason": "Refused" }` | admin, caregiver |
| GET / PUT | `/api/circles/{id}/escalation-settings` | any member / admin |
| GET | `/api/circles/{id}/refills` | any member (predicted run-out dates) |
| POST | `/api/circles/{id}/notes` | admin, caregiver (notes are read on the timeline) |
| GET | `/api/circles/{id}/history?from=&to=&medicationId=&caregiverId=&status=&page=&size=` | any member |
| GET | `/api/circles/{id}/report?from=&to=` | any member (adherence per medication) |
| WS | `/ws` (STOMP) → subscribe to `/topic/circles/{id}` | members of that circle (JWT in the CONNECT frame) |

Access tokens are JWTs valid for 15 minutes. Refresh tokens are valid for 14 days, single use (rotated on every refresh), and stored only as SHA-256 hashes. Inside a circle, permissions come from the member's role (`circle/Role.java`), checked by `circle/CircleAccess.java`.

## How doses and time zones work

- A schedule says *"08:00 and 20:00, every day"* in the care recipient's **local** time.
- `DoseGenerator` turns schedules into concrete `scheduled_doses` rows for today plus the next 7 days: nightly at 03:00 UTC, at startup, and right after any schedule change. A unique constraint on `(schedule_id, due_at)` plus `INSERT ... ON CONFLICT DO NOTHING` means running it twice never creates duplicates.
- Each dose is stored as an exact UTC instant, computed date by date in the recipient's zone (`DoseCalendar`), so 8:00am stays 8:00am across daylight saving changes (13:00Z in winter, 12:00Z in summer in Toronto).
- The timeline is cached in Redis as one hash per circle (`timeline:circle:{id}`, one field per date). Any change deletes the hash after the transaction commits. Statuses such as *late* or *missed* depend on the current time, so they are computed on every read and never cached.

## Double-dose protection

A dose can be marked as given exactly once, even when several people tap at the same moment.

1. **Optimistic locking.** `scheduled_doses.version` is mapped with `@Version`, so saving sends `UPDATE … WHERE id = ? AND version = ?`. Of 100 simultaneous requests, Postgres lets one update the row; the others then find a newer version, update nothing, and get **409 Conflict** with who gave it and when (`"Already given by Sara at 8:04 AM"`).
2. **Database trigger.** Once a dose is GIVEN or SKIPPED, a trigger rejects any change to its outcome, and any delete, even from plain SQL.
3. **Idempotency-Key.** A retried request with the same key (double tap, flaky connection) returns the original result instead of a 409. The key is stored in the same transaction as the dose, so the two always agree.

Pills come off the count (`SET pills_remaining = pills_remaining - pills_per_dose`, one atomic statement) and an audit event is written, in that same transaction. `DoseConcurrencyIT` fires 100 real HTTP requests at one dose: exactly 1 succeeds, 99 get 409, and the count drops by exactly one dose.

The `audit_events` table records every change in a circle and is append-only, enforced by a trigger.

## Live updates

Every open timeline updates within a second of a change, over a WebSocket using STOMP.

- After a change commits, the server publishes a small event to `/topic/circles/{id}`, for example `{"type":"DOSE_GIVEN","medicationName":"Fictionalol","actor":{"name":"Sara"}}`. Browsers re-fetch the timeline through the REST API, so the API stays the single source of truth.
- The cache is cleared before the event is sent, so the re-fetch never gets stale data.
- Security: the access token is checked in the STOMP `CONNECT` frame. `SUBSCRIBE` is allowed only to circles you belong to. `SEND` is refused, so nobody can post fake events. The handshake only accepts the frontend's origin.

## Escalation chain and the outbox

If nobody marks a dose as given, people are texted in turn: the assigned caregiver at +15 minutes, the next person in the alert order at +30, and an admin at +60. Each circle can change the timing on the Settings page. The chain stops as soon as the dose is given or skipped.

```
DueDoseScanner ──(same transaction: mark dose + INSERT outbox row)──▶ outbox_messages
OutboxRelay ──(publish, wait for broker confirm, mark sent)──▶ RabbitMQ "dose.due"
EscalationListener ──▶ step 1 ──▶ escalation.steps ◀──(TTL expires, dead-letter)── escalation.wait
EscalationService: too early? park in escalation.wait · handled? record CANCELLED, stop
                   otherwise: claim step (unique dose+step) → SMS via Notifier → next step via outbox
```

- **Transactional outbox.** A database change and the message about it commit together, so a crash can't lose a message. Delivery is at-least-once, so every consumer ignores duplicates (`UNIQUE (dose_id, step)`).
- **Delayed messages without plugins.** A wait queue with per-message TTL dead-letters into the work queue. Waits are capped at 60 s per hop, and each arrival re-checks the app's `Clock`. That keeps one long wait from holding back shorter ones, and lets tests move a controllable clock instead of sleeping. Alerts may arrive up to one hop late.
- **SMS** goes through the `Notifier` interface: `FakeNotifier` (logs) by default, `TwilioNotifier` with `SMS_PROVIDER=twilio` plus `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` and `TWILIO_FROM_NUMBER`. A failed text is recorded and the chain continues.
- Failing messages are retried 3 times, then moved to the `carecircle.dead-letters` queue.

## Refills, notes, history and report

- **Refill prediction** (`RefillPredictor`): counts doses per weekday, skips whole weeks with one division, then walks at most 7 days. It does the same few steps whatever the pill count. A randomized test checks it against a dose-by-dose simulation 300 times. A daily job texts admins once per run-out date, 7 days ahead.
- **Handoff notes** appear on that day's timeline (cached with it) and arrive live in other windows. They can't be edited.
- **History**: optional filters build the SQL from fixed fragments with named parameters (no SQL injection). Results are paged with `LIMIT`/`OFFSET` plus a matching `COUNT`.
- **Report**: one `GROUP BY` query with `COUNT(*) FILTER (WHERE …)` per outcome. The page prints cleanly (print CSS hides the app around it).

## Tests

```bash
cd backend && ./mvnw verify               # unit + integration tests (needs Docker for Testcontainers)
cd frontend && npm run lint && npm test   # lint + component tests

# End-to-end (a real browser): start docker compose, the backend and `npm run dev`, then
cd frontend && npm run e2e                # log in, mark a dose as given, live update, print the report
```
