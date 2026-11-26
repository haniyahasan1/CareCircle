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

Access tokens are JWTs valid for 15 minutes. Refresh tokens are valid for 14 days, single use (rotated on every refresh), and stored only as SHA-256 hashes. Inside a circle, permissions come from the member's role (`circle/Role.java`), checked by `circle/CircleAccess.java`.

## Tests

```bash
cd backend && ./mvnw verify               # unit + integration tests (needs Docker for Testcontainers)
cd frontend && npm run lint && npm test   # lint + component tests
```
