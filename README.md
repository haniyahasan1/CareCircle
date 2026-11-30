# CareCircle

[![CI](https://github.com/YOUR-GITHUB-NAME/carecircle/actions/workflows/ci.yml/badge.svg)](https://github.com/YOUR-GITHUB-NAME/carecircle/actions/workflows/ci.yml)

**A shared app that makes sure Mom never gets her medication twice, or not at all, when several people are caring for her.**

**Live demo:** _coming soon_ (see [DEPLOYMENT.md](DEPLOYMENT.md)) · Demo login: `demo@carecircle.example` / `demo-password-2026`, or the **Log in to the demo** button.

> Portfolio project using fictional data only. It is not a medical device.

| Today (phone) | Medications | Report |
| --- | --- | --- |
| ![Today on a phone](docs/screenshots/today-phone.png) | ![Medications with refill prediction](docs/screenshots/medications.png) | ![Printable adherence report](docs/screenshots/report.png) |

More: [Today on desktop](docs/screenshots/today-desktop.png) · [History](docs/screenshots/history.png) · [Caregivers](docs/screenshots/caregivers.png)

## The problem

When several people share care for an elderly parent (adult children, a home care worker, a neighbour), coordination usually happens in a group chat. That's exactly where it breaks:

- **Doubled doses:** two people each give the pill, because neither saw the other's message.
- **Missed doses:** everyone assumes someone else did it.
- **Empty bottles:** nobody tracks the count until the last pill is gone.

## How CareCircle solves it

- **One live schedule for everyone.** A dose marked as given shows up on every caregiver's screen within a second.
- **Double-dose protection.** A dose can be marked as given exactly once. A second person sees *"Already given by Sara at 8:04 AM"*, even if they tapped at the same moment.
- **An escalation chain.** If nobody logs a dose, the assigned caregiver is texted at +15 minutes, the next person at +30, and an admin at +60. It stops the moment someone logs the dose.
- **Refill prediction.** Pill counts go down with each dose. The app predicts the run-out date and texts the admins a week ahead.
- **Handoff notes, history, and a printable adherence report** for doctor's appointments.
- **Roles per circle:** admins manage everything, caregivers log doses and write notes, viewers can only look. Every action goes into an audit log that can't be edited.

## Architecture

```mermaid
flowchart LR
    browser["React app<br/>(Vite, TanStack Query)"]
    caddy["Caddy<br/>HTTPS, static files"]
    api["Spring Boot API<br/>(Java 21)"]
    pg[("PostgreSQL<br/>Flyway migrations")]
    redis[("Redis<br/>timeline cache,<br/>login rate limit")]
    mq[["RabbitMQ<br/>escalation steps,<br/>delayed messages"]]
    twilio["Twilio SMS<br/>(fake in dev/tests)"]

    browser -- "HTTPS: REST /api" --> caddy
    browser <-. "WebSocket (STOMP) /ws<br/>live timeline events" .-> caddy
    caddy --> api
    api --> pg
    api --> redis
    api -- "outbox relay" --> mq
    mq -- "listeners" --> api
    api -- "Notifier" --> twilio
```

In production everything runs on one EC2 server with Docker Compose ([docker-compose.prod.yml](docker-compose.prod.yml)). GitHub Actions tests every push. On a merge to `main` it builds multi-architecture images, pushes them to the GitHub Container Registry, and redeploys over SSH.

| Path | What it is |
| --- | --- |
| `backend/` | Spring Boot API, organised by feature: `auth`, `circle`, `medication`, `dose`, `escalation`, `notification`, `note`, `audit`, `demo` |
| `backend/src/main/resources/db/migration/` | Flyway SQL migrations (the schema, constraints and triggers) |
| `frontend/` | React + TypeScript app, Playwright end-to-end tests in `frontend/e2e/` |
| `k6/` | Load test |
| `docker-compose.yml` | Local Postgres, Redis and RabbitMQ for development |
| `docker-compose.prod.yml` | Everything, for the server |

## Deep dives

### Double-dose protection

A dose can be marked as given exactly once, even when several people tap at the same moment.

1. **Optimistic locking.** `scheduled_doses.version` is mapped with `@Version`, so saving sends `UPDATE … WHERE id = ? AND version = ?`. Of 100 simultaneous requests, Postgres lets one update the row. The others then find a newer version, update nothing, and get **409 Conflict** with who gave it and when.
2. **Database trigger.** Once a dose is GIVEN or SKIPPED, a trigger rejects any change to its outcome, and any delete, even from plain SQL.
3. **Idempotency-Key.** A retried request with the same key (a double tap, or a flaky connection) returns the original result instead of a 409. The key is stored in the same transaction as the dose, so the two always agree.

Pills come off the count with one atomic statement (`SET pills_remaining = pills_remaining - pills_per_dose`), and an audit event is written, all in the same transaction.

**Concurrency test result** (`DoseConcurrencyIT`): 100 caregivers send real HTTP requests at one dose at the same instant. **Exactly 1 succeeds and 99 get 409**, every 409 names the winner, and the pill count drops by exactly one dose. A second test retries one tap 20 times in parallel with the same Idempotency-Key: all 20 get the identical success, and the dose is recorded once.

### The escalation chain and the outbox pattern

```
DueDoseScanner ──(one transaction: mark dose + INSERT outbox row)──▶ outbox_messages
OutboxRelay ──(publish, wait for broker confirm, mark sent)──▶ RabbitMQ "dose.due"
EscalationListener ──▶ step 1 ──▶ escalation.steps ◀──(TTL expires, dead-letter)── escalation.wait
EscalationService: too early? park in escalation.wait · handled? record CANCELLED, stop
                   otherwise: claim step (unique dose+step) → SMS via Notifier → next step via outbox
```

- **Transactional outbox.** "Save to the database, then publish to RabbitMQ" can't be atomic: a crash in between loses the message. So services only INSERT the message into `outbox_messages`, in the same transaction as the change, and a relay publishes it afterwards using publisher confirms and `FOR UPDATE SKIP LOCKED`. Delivery is at-least-once, so consumers ignore duplicates (`UNIQUE (dose_id, step)`).
- **Delayed messages without plugins.** A wait queue with per-message TTL dead-letters into the work queue. Waits are capped at 60 s per hop, and each arrival re-checks the app's injectable `Clock`. That way a long wait never holds back a shorter one, and tests move a controllable clock instead of sleeping. The trade-off: alerts can be up to one hop late.
- **Each step checks first.** If the dose was given or skipped, the step records CANCELLED and the chain stops. A failed text is recorded and the chain continues, so an admin is always reached. Messages that keep failing go to a dead-letter queue.
- **Acceptance test** (`EscalationIT`, controllable clock, real RabbitMQ): nothing at +14 minutes, then Omar at +15, Priya at +30 and the admin at +60, in that order. Logging the dose at +20 cancels step 2, and step 3 never runs.

### Time zones and daylight saving

- A schedule says *"08:00 every day"* in the care recipient's **local** time. Doses are stored as exact UTC instants.
- `DoseCalendar` combines each local *date* with the local *time* and only then converts to UTC. So 8:00am is 13:00Z in winter and 12:00Z in summer in Toronto, and stays 8:00am on the kitchen clock across the change. Repeating a fixed UTC time would drift to 9:00am.
- The awkward hours: a 2:30am dose on spring-forward night (2:30 doesn't exist) moves to 3:30. A 1:30am dose on fall-back night (it happens twice) is given once, at the first one.
- A nightly `@Scheduled` job creates dose rows 7 days ahead. A unique constraint plus `INSERT … ON CONFLICT DO NOTHING` makes it safe to run twice, or from two servers at once.
- "Today" means today where the recipient lives, and timeline days are local midnight to midnight (23 or 25 hours on DST days).

### Also worth a look

- **Live updates:** STOMP over WebSocket, one topic per circle. The JWT is checked on CONNECT, SUBSCRIBE requires membership, and SEND is refused (so clients can't post fake events). Events are sent only after commit, and only after the Redis cache has been cleared.
- **Redis timeline cache:** one hash per circle, so clearing it is a single `DEL`. Only facts are cached; statuses like "late" are computed on each read. If Redis is down, reads fall back to Postgres.
- **Refill prediction in O(schedules + 7):** count doses per weekday, skip whole weeks with one division. It's checked against a dose-by-dose simulation for 300 random schedules.
- **Login rate limiting:** Redis counters (5 wrong passwords per email per 15 minutes, 30 attempts per IP per minute). The increment and its expiry happen in one atomic Lua script, and an over-limit attempt gets 429 with `Retry-After`.
- **Authorization:** checked in the service layer per circle (`CircleAccess`). Matrix tests cover every endpoint for every role, plus non-members and anonymous callers.

## Load test

[k6](https://k6.io) script: [k6/load-test.js](k6/load-test.js). For 60 seconds, 40 virtual caregivers load the timeline nonstop while 20 others race to mark the same 10 doses as given, each with its own Idempotency-Key.

| Metric | Result |
| --- | --- |
| Requests | **129,422** in 60 s (**~2,070 / s**) |
| Response time | median **21 ms**, p95 **71 ms**, max 571 ms |
| Errors (5xx or unexpected) | **0** |
| "Mark as given" attempts | **44,684**: exactly **10** succeeded (one per dose), 44,674 got 409 |
| Pill counts after | all 10 medications 30 → **29** (exactly one dose each) |

Setup: the production Docker images (`docker-compose.prod.yml`, behind Caddy) on an Apple M1 laptop (8 GB, Docker Desktop with 8 CPUs / 4 GB). k6 ran on the same machine. A small cloud server will be slower; the point is that correctness held under heavy contention.

```bash
docker run --rm -i -v "$PWD/k6:/scripts" -e BASE_URL=http://host.docker.internal:8088 grafana/k6 run /scripts/load-test.js
```

## Running locally

Prerequisites: Java 21, Node 24, Docker Desktop.

```bash
docker compose up -d                                # Postgres, Redis, RabbitMQ
cd backend && ./mvnw spring-boot:run                # API on http://localhost:8080
cd frontend && npm install && npm run dev           # app on http://localhost:5173 (second terminal)
```

- API docs (Swagger UI): http://localhost:8080/swagger-ui.html. Use **Authorize** with an access token from `POST /api/auth/login`.
- Demo data locally: start the API with `DEMO_ENABLED=true ./mvnw spring-boot:run`.
- Fake text messages are printed in the API's log.

To run the whole production stack locally, copy `.env.example` to `.env`, set `SITE_ADDRESS=:80`, and run `docker compose -f docker-compose.prod.yml up -d --build`. Then open http://localhost.

## Tests

| Suite | Count | Covers |
| --- | --- | --- |
| Backend unit (`*Test`) | 373 | DST maths, refill prediction (incl. 300 random cases), statuses, recipient picking, Twilio request, rate limiter, error handling |
| Backend integration (`*IT`) | 263 | Real Postgres, Redis and RabbitMQ (Testcontainers): every endpoint and role, the 100-request concurrency test, escalation with a controllable clock, WebSockets |
| Frontend (Vitest) | 54 | Every page, with a fake API and a fake WebSocket client |
| End-to-end (Playwright) | 3 | Log in, view timeline, mark as given; live update across two windows; report prints cleanly (to PDF) |

```bash
cd backend && ./mvnw verify                 # unit + integration (needs Docker)
cd frontend && npm run lint && npm test     # lint + component tests
cd frontend && npm run e2e                  # needs the app running (E2E_BASE_URL, default :5173)
```

## API

Interactive docs at `/swagger-ui.html`. All errors are JSON "problem details" (`{"status", "title", "detail", "errors"?}`).

| Method | Path | Who |
| --- | --- | --- |
| POST | `/api/auth/register`, `/login`, `/refresh`, `/logout` | anyone (login is rate limited) |
| GET | `/api/me` | logged in |
| POST / GET | `/api/circles` | logged in |
| GET | `/api/circles/{id}`, `/members` | any member |
| PATCH / DELETE | `/api/circles/{id}/members/{userId}` | admin |
| PUT | `/api/circles/{id}/escalation-order` | admin |
| POST / GET | `/api/circles/{id}/invites` | admin |
| GET / POST | `/api/invites/{token}`, `/api/invites/{token}/accept` | link holder / invited email |
| CRUD | `/api/circles/{id}/medications`, `/api/medications/{id}/schedules` | read: members · write: admin |
| GET | `/api/circles/{id}/timeline?date=` | any member |
| POST | `/api/doses/{id}/administer` (`Idempotency-Key`), `/api/doses/{id}/skip` | admin, caregiver |
| GET / PUT | `/api/circles/{id}/escalation-settings` | members / admin |
| GET | `/api/circles/{id}/refills`, `/history`, `/report` | any member |
| POST | `/api/circles/{id}/notes` | admin, caregiver |
| WS | `/ws` → `/topic/circles/{id}` | members (JWT in CONNECT) |

## Future work

- Mobile push notifications (alongside or instead of SMS)
- Pharmacy integration for automatic refill requests
- Multiple care recipients per family, and appointments on the timeline
- Editing your own profile and phone number; per-person notification preferences
- A shared message broker (RabbitMQ STOMP relay) so WebSockets work across several API servers
- Managed AWS services (RDS, ElastiCache, Amazon MQ, ECS) for backups and high availability

## Disclaimer

CareCircle is a portfolio project. All people and medications are fictional. It is not a medical device and must not be used to manage real medication.
