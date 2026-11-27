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

Access tokens are JWTs valid for 15 minutes. Refresh tokens are valid for 14 days, single use (rotated on every refresh), and stored only as SHA-256 hashes. Inside a circle, permissions come from the member's role (`circle/Role.java`), checked by `circle/CircleAccess.java`.

## How doses and time zones work

- A schedule says *"08:00 and 20:00, every day"* in the care recipient's **local** time.
- `DoseGenerator` turns schedules into concrete `scheduled_doses` rows for today plus the next 7 days: nightly at 03:00 UTC, at startup, and right after any schedule change. A unique constraint on `(schedule_id, due_at)` plus `INSERT ... ON CONFLICT DO NOTHING` means running it twice never creates duplicates.
- Each dose is stored as an exact UTC instant, computed date by date in the recipient's zone (`DoseCalendar`), so 8:00am stays 8:00am across daylight saving changes (13:00Z in winter, 12:00Z in summer in Toronto).
- The timeline is cached in Redis as one hash per circle (`timeline:circle:{id}`, one field per date). Any change deletes the hash after the transaction commits. Statuses such as *late* or *missed* depend on the current time, so they are computed on every read and never cached.

## Tests

```bash
cd backend && ./mvnw verify               # unit + integration tests (needs Docker for Testcontainers)
cd frontend && npm run lint && npm test   # lint + component tests
```
