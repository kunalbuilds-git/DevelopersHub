<div align="center">

# DevelopersHub

A developer-focused platform for discovering resources, projects, tools, and opportunities, all in one place.

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.0-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway-12-CC0200?logo=flyway&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![CI](https://github.com/kunalbuilds-git/DevelopersHub/actions/workflows/ci.yml/badge.svg)
![License](https://img.shields.io/badge/license-MIT-green)

[About](#about) | [Features](#features) | [Architecture](#architecture) | [Tech Stack](#tech-stack) | [Local development](#local-development) | [Tests](#tests) | [CI/CD](#cicd) | [API](#api-overview) | [Errors](#errors) | [Example](#example) | [Web frontend](#web-frontend) | [Contributing](#contributing)

</div>

---

## About

Student developers juggle hackathons, internships, GSoC-style programs, and beginner-friendly open-source issues scattered across a dozen different sites. DevelopersHub brings them into one searchable, filterable, personal place. It is built both as a real tool and as a hands-on, full-stack learning project — the scope notes and early prototypes live in [`docs/`](docs).

> **The backend core and the web frontend are both live.** Opportunities with tagging, search, and expiry handling; user submissions with an admin review queue; bookmarks; JWT auth with rotating refresh tokens and rate limiting; a React app with a landing page and the full browse / save / submit / review flows — all running as a Dockerized stack, with CI on every pull request and CD on every release tag.

---

## Features

**Opportunities**

- Full CRUD for opportunities (create, read, update, delete) with request validation and correct HTTP status codes
- Paginated listing with total count and page metadata (page size capped at 50)
- Many-to-many tagging (opportunities and tags) through a normalized join table
- Combined filtering by type, level, tag, and keyword, built with Spring Data JPA Specifications
- Case-insensitive keyword search across title and organization, with LIKE wildcards escaped
- Any user can submit an opportunity; submissions stay hidden until an admin approves or rejects them
- Bookmark / unbookmark opportunities, with a personal saved list sorted by deadline

**Auth and security**

- User registration and login with JWT authentication (BCrypt password hashing)
- Short-lived access tokens plus rotating, single-use refresh tokens with logout
- Role-based access control: only admins can create, edit, or delete opportunities
- One-time admin bootstrap so the first account can claim the ADMIN role without touching the database
- Sliding-window rate limiting on register, login, and bootstrap (429 with a per-IP budget)

**Engineering**

- Versioned schema migrations with Flyway, plus indexes on the filtered columns
- RFC 7807 ProblemDetail error responses for validation, conflicts, and bad input
- Dockerized PostgreSQL for local development
- Continuous integration on GitHub Actions: backend unit and integration tests, frontend lint and tests, container builds, and security scans run on every pull request and every push to main

### Planned next

Sketched in [`docs/v1-scope.md`](docs/v1-scope.md):

- Email reminders for opportunities that are closing soon
- Automatic import of opportunities from the GitHub API
- Deploying the stack to a real host

---

## Architecture

```mermaid
flowchart LR
    SPA["React SPA (Vite)"] -->|"/api through the proxy"| Controller
    Controller --> Service
    Service --> Repository
    Service --> Spec["Specifications: type / level / tag / keyword"]
    Controller -->|JWT| Security["Spring Security + JwtAuthFilter"]
    Repository --> DB[(PostgreSQL)]
    Flyway["Flyway Migrations"] --> DB
```

A layered Spring Boot backend (**Controller → Service → Repository**) with dynamic filtering through composable JPA Specifications and stateless JWT-based authentication. The React SPA never talks to the database or to a second origin — the dev-server proxy (or a reverse proxy in production) forwards `/api` to the API.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.2.0 |
| Data access | Spring Data JPA (Hibernate) |
| Auth | Spring Security + JJWT |
| Database | PostgreSQL 16 |
| Migrations | Flyway |
| Build tool | Maven |
| Local dev | Docker Compose |
| Frontend | React 19 + Vite + React Router + Tailwind CSS + Framer Motion |
| Tests | JUnit + Mockito + AssertJ (backend) · Vitest + React Testing Library (frontend) |
| CI | GitHub Actions |

---

## Local development

### Prerequisites

| Tool | Version needed | Notes |
|---|---|---|
| [Docker](https://docs.docker.com/get-docker/) + Compose | Any recent version | Runs PostgreSQL, and optionally the API and web images |
| [JDK](https://adoptium.net/) | **21 or newer** | The build enforces this. `./mvnw` downloads Maven for you, so you do not need Maven installed |
| [Node.js](https://nodejs.org/) | **20.19+ or 22.12+** | Required by Vite 8 |

Check what you have:

```bash
java -version
node --version
docker --version
```

### Run the whole stack

The whole stack runs with one command:

```bash
docker compose up --build
```

That builds the API image, starts PostgreSQL, waits for the database to become
healthy, and starts the API on `http://localhost:8080`. It also builds the
frontend and serves it through nginx on `http://localhost:3000` (and on
`http://localhost:80`), with `/api` proxied to the API so the browser only ever
talks to one origin.
Configuration comes from the environment — copy `.env.example` to `.env` and
adjust it (`.env` is git-ignored; no secrets are committed).

```bash
cp .env.example .env
docker compose up --build
```

On PowerShell, use `Copy-Item .env.example .env` instead of `cp`.

Prefer running the API on your own JDK while developing? Stop the API container
first so it does not hold port 8080, then start only the database:

```bash
docker compose stop api web
docker compose up -d db
cd backend
./mvnw spring-boot:run
```

The API listens on `http://localhost:8080`. Configuration is environment-driven, with development defaults baked in:

<details>
<summary>Environment variables</summary>

<br/>

| Variable | Default | Purpose |
|---|---|---|
| `JWT_SECRET` | *(generated at startup)* | HMAC key for signing tokens. **Set this in production**, at least 32 bytes. Without it a random key is generated per restart, so tokens do not survive a restart. |
| `JWT_EXPIRATION_MS` | `1800000` (30 min) | Access-token lifetime. Short by design, since the refresh token is the long-lived credential. |
| `REFRESH_TOKEN_EXPIRATION_DAYS` | `7` | Refresh-token lifetime in days. |
| `ADMIN_SETUP_TOKEN` | *(unset)* | One-time token that lets the first account claim ADMIN via `POST /api/auth/admin/bootstrap`. Unset disables the endpoint; it refuses to run once an admin exists. |
| `DB_URL` | `jdbc:postgresql://localhost:5432/developershub` | Database URL. |
| `DB_USERNAME` | `devuser` | Database user. |
| `DB_PASSWORD` | `devpass` | Database password. |
| `RATE_LIMIT_WINDOW_SECONDS` | `60` | Rate-limit window length. |
| `RATE_LIMIT_LOGIN_MAX` | `10` | Login attempts per IP per window. |
| `RATE_LIMIT_REGISTER_MAX` | `5` | Registration attempts per IP per window. |
| `RATE_LIMIT_BOOTSTRAP_MAX` | `3` | Bootstrap attempts per IP per window. |
| `TRUSTED_PROXIES` | *(empty)* | CIDR ranges of reverse proxies whose `X-Forwarded-For` header may be used to identify the client. Empty means no proxy is trusted. |
| `CORS_ALLOWED_ORIGINS` | *(empty)* | Comma-separated browser origins allowed to call the API. Empty disables CORS. |

</details>

#### How the API works out who a request came from

The auth endpoints are rate limited per client IP. The API decides that IP from
the address of the machine that opened the connection, which a client cannot
forge. `X-Forwarded-For` is only read when that connecting address belongs to a
proxy listed in `TRUSTED_PROXIES`; for such a proxy the forwarding chain is
walked from right to left, skipping trusted proxies, and the first untrusted
address is the client.

That distinction matters because the API can be reached directly as well as
through nginx. A request that arrives straight at the API ignores any
`X-Forwarded-For` header it carries, so it cannot pick a fresh rate-limit
bucket for every attempt.

The compose stack creates its own network with a fixed subnet
(`DH_NETWORK_SUBNET`, `192.168.240.0/24` by default) and gives the nginx
container a fixed address on it (`DH_PROXY_ADDRESS`, `192.168.240.10`), so
`TRUSTED_PROXIES` defaults to that one address and nothing else. The subnet as
a whole is deliberately **not** trusted: the gateway address in it belongs to
the host, and a request that reaches the API directly from the host must not be
able to choose its own budget. Change `DH_NETWORK_SUBNET`, `DH_PROXY_ADDRESS`
and `TRUSTED_PROXIES` together if you move the network. When you run the API on
your own JDK, no proxy is in front of it and `TRUSTED_PROXIES` should stay
empty.

### Health and API docs

- `GET /actuator/health` — public liveness/readiness probe. Reports `UP` while the
  database is reachable, `DOWN` when it is not, and never exposes component details.
- `GET /swagger-ui.html` — interactive Swagger UI for the whole API.
- `GET /v3/api-docs` — the raw OpenAPI description.

### Tests

The suite is split into two tiers, and the file name decides which one a test belongs to.

| Tier | File naming | Runs with | Needs a database? | What it covers |
|---|---|---|---|---|
| Unit | `*Test.java` | `./mvnw test` | No | Individual classes in isolation, with Mockito for the collaborators. Pure JUnit — no Spring context, no container, no network. |
| Integration | `*Tests.java` | `./mvnw verify` | Yes | The real application over HTTP against PostgreSQL. |

```bash
# Unit tier only - fast, and needs nothing running.
cd backend
./mvnw test

# Everything: unit tests, integration tests, and the coverage gate.
docker compose up -d db
./mvnw verify
```

Integration tests run against a dedicated `developershub_test` database, which is created automatically, so local development data is never touched. They connect to PostgreSQL on `localhost:5432` as `devuser` / `devpass` — the same credentials the compose database uses — so start it with `docker compose up -d db` and leave the defaults alone.

That tier covers authentication, role-based access, opportunity CRUD and filtering, bookmarks, JWT handling, health and OpenAPI endpoints, expiry filtering, and per-user submission isolation.

The unit tier covers the service layer (registration, login, refresh rotation, admin bootstrap, bookmark rules, opportunity status transitions), the security layer (token signing and parsing, the sliding-window rate limiter), request validation, error mapping, and the response DTOs.

Coverage is measured with JaCoCo. `./mvnw verify` produces an HTML report at `backend/target/site/jacoco/index.html` and fails the build if bundle-wide line coverage drops below the configured floor.

### Frontend tests

```bash
cd frontend
npm test              # single run
npm run test:watch    # watch mode
npm run test:coverage # with the coverage report
```

Frontend tests use Vitest with React Testing Library in a jsdom environment. They cover the API client (token handling, error mapping, the refresh-and-retry path) and the presentational components.

---

## CI/CD

Every workflow lives in `.github/workflows/`.

| Workflow | Trigger | What it does |
|---|---|---|
| `ci.yml` | Every pull request and every push to `main` | Backend unit tests, backend integration tests, frontend lint + unit tests + build, Docker image builds, and a dependency scan. Ends with a single `CI` job that branch protection can require. |
| `codeql.yml` | Pull requests, pushes to `main`, and weekly | Static analysis of the Java backend and the JavaScript frontend. |
| `release.yml` | A `v*` tag | Re-runs the full verification, publishes the API and web images to GitHub Container Registry, and opens a GitHub release with the generated notes. |

The CI pipeline fans out into independent jobs so one failing area does not hide the rest:

- **Backend / unit tests** — no service container, so it starts immediately and gives the fastest signal.
- **Backend / integration tests** — runs against a PostgreSQL service container and enforces the coverage floor.
- **Frontend** — lint (warnings are errors here), unit tests, coverage, then a production build.
- **Docker** — builds both images and validates the compose file.
- **Security** — Trivy scans the working tree for known vulnerabilities, and the dependency-review action checks what a pull request changes.

Pull requests and pushes to `main` are cancelled and restarted when a newer commit arrives, so a queue of stale runs never blocks the branch.

Images published by `release.yml` are tagged with the semantic version, the major-minor version, the full commit SHA, and `latest`.

### Publishing a release

```bash
git tag v0.4.0
git push origin v0.4.0
```

That triggers `release.yml`, which verifies the commit, publishes `ghcr.io/kunalbuilds-git/developershub-api` and `ghcr.io/kunalbuilds-git/developershub-web`, and opens the release. Pull the images with:

```bash
docker pull ghcr.io/kunalbuilds-git/developershub-api:v0.4.0
docker pull ghcr.io/kunalbuilds-git/developershub-web:v0.4.0
```

Dependabot watches the Maven, npm, Docker, and GitHub Actions dependencies and opens grouped pull requests for each.

---

## API Overview

### Opportunities: `/api/opportunities`

| Method | Endpoint | Auth required |
|---|---|---|
| `GET` | `/` | No. Filterable by `type`, `level`, `tag`, `keyword`, paginated. Only approved opportunities. Past-deadline items are hidden unless `?includeExpired=true`. |
| `GET` | `/{id}` | No |
| `POST` | `/` | Admin. Created approved |
| `PUT` | `/{id}` | Admin |
| `DELETE` | `/{id}` | Admin |
| `POST` | `/submissions` | Logged-in user. Creates a pending submission |
| `GET` | `/submissions` | Admin. The review queue, `?status=PENDING\|APPROVED\|REJECTED` |
| `GET` | `/submissions/mine` | Logged-in user. Only your own submissions, optional `?status=` filter |
| `POST` | `/submissions/{id}/approve` | Admin |
| `POST` | `/submissions/{id}/reject` | Admin |
| `POST` | `/import` | Admin. Bulk-imports opportunities from a CSV or JSON file |

### Bulk import

Admins can load many opportunities at once instead of creating them one by one:

```bash
curl -X POST http://localhost:8080/api/opportunities/import \
  -H "Authorization: Bearer <admin-token>" \
  -F "file=@opportunities.csv"
```

The file may be CSV or JSON — the format is taken from the file name, or worked
out from the content. A CSV needs a header row; a JSON file needs an array of
objects with the same keys.

| Column | Required | Notes |
|---|---|---|
| `title` | yes | |
| `organization` | yes | |
| `type` | yes | `HACKATHON`, `INTERNSHIP`, `PROGRAM`, `OPEN_SOURCE`, `EVENT`, `COMPETITION`, `RESEARCH`, `SCHOLARSHIP`, `FELLOWSHIP` |
| `level` | no | `ANY`, `BEGINNER`, `INTERMEDIATE`, `ADVANCED`. Defaults to `ANY` |
| `deadline` | no | `2027-01-31T18:00:00`, or just `2027-01-31` |
| `link` | no | The application URL. `url` is accepted as an alias |
| `tags` | no | Separated by `;` or `,`. In a CSV, quote the field if you use commas |
| `description` | no | |

Column names are matched without regard to case. Every column needs a name,
and no name can be used twice - a header that breaks either rule is refused,
because it would otherwise read the values of a row into the wrong columns.

Imported opportunities are curated by an admin, so they are **approved** straight
away, exactly like the ones created through the admin form.

Every row is checked on its own. A row that cannot be stored — a missing
title, an unknown type, a deadline that is not a date, or one that duplicates an
existing opportunity — is skipped and listed in the reply. The rest of the file
is still imported, and one bad row never stops the whole file.

```json
{
  "total": 3,
  "imported": 2,
  "skipped": 1,
  "results": [
    { "status": "IMPORTED", "row": 1, "title": "Summer Hackathon", "id": 42, "reason": null },
    { "status": "SKIPPED",  "row": 2, "title": "Broken One", "id": null,
      "reason": "unknown type 'HACKATONN'. Allowed: HACKATHON, INTERNSHIP, PROGRAM, OPEN_SOURCE, EVENT, COMPETITION, RESEARCH, SCHOLARSHIP, FELLOWSHIP" }
  ]
}
```

Two rows are treated as the same opportunity when they have the same title,
organisation and deadline. Title and organisation are compared without regard
to case; the deadline must match exactly, and a row with no deadline only
matches another row with no deadline.

A sample file with three clearly fake rows is in
[`docs/sample-opportunities.csv`](docs/sample-opportunities.csv), and the same
three rows in JSON are in
[`docs/sample-opportunities.json`](docs/sample-opportunities.json). Both are
labelled **EXAMPLE ONLY** — copy one, replace the rows with real ones, and
delete anything you did not mean to import.

### Auth: `/api/auth`

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/register` | Create an account, returns an access token and a refresh token |
| `POST` | `/login` | Returns a fresh access token and refresh token |
| `POST` | `/refresh` | Exchange a refresh token for new tokens (single-use rotation) |
| `POST` | `/logout` | Revoke a refresh token |
| `POST` | `/admin/bootstrap` | Grant ADMIN to an existing account while no admin exists |

### Bookmarks: `/api/bookmarks`

All endpoints require a logged-in user.

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/{opportunityId}` | Bookmark an opportunity |
| `DELETE` | `/{opportunityId}` | Remove a bookmark |
| `GET` | `/` | My saved opportunities, sorted by deadline |

Opportunity and bookmark responses include `deadlineInstant`, the UTC timestamp for the existing server-local `deadline`. Both are null for rolling opportunities. Use the timestamp for expiry and `daysUntilDeadline` for calendar-day counts.

### Opportunity types

`HACKATHON`, `INTERNSHIP`, `PROGRAM`, `OPEN_SOURCE`, `EVENT`, `COMPETITION`, `RESEARCH`, `SCHOLARSHIP`, `FELLOWSHIP`. `EVENT` covers Tech Events. `PROGRAM` remains available for compatibility and is excluded from the eight homepage categories. Any other value is rejected with `400`. Opportunities also carry a `level` (`ANY`, `BEGINNER`, `INTERMEDIATE`, `ADVANCED`) that is filterable via `?level=`.

### Operations

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/actuator/health` | Public. `UP` while the API and database are healthy, `DOWN` otherwise. No details exposed. |
| `GET` | `/actuator/health/liveness` | Public liveness probe |
| `GET` | `/actuator/health/readiness` | Public readiness probe |
| `GET` | `/swagger-ui.html` | Interactive Swagger UI (public) |
| `GET` | `/v3/api-docs` | OpenAPI 3 description (public) |

---

## Errors

Errors are returned as RFC 7807 ProblemDetail documents:

```json
{
  "type": "about:blank",
  "title": "Validation failed",
  "status": 400,
  "detail": "Validation failed",
  "errors": { "email": "must be a well-formed email address" }
}
```

| Status | When |
|---|---|
| `400` | Validation failure, malformed body, unknown opportunity type, bad parameter |
| `401` | Wrong credentials, or a token that is missing, expired, or invalid |
| `403` | Authenticated but not allowed (for example, a non-admin creating an opportunity) |
| `404` | Opportunity or bookmark does not exist, including pending submissions, which are invisible to non-admins |
| `409` | Email already registered, opportunity already bookmarked, or a submission reviewed twice |
| `429` | Rate limit exceeded on register, login, or bootstrap |
| `503` | Admin bootstrap attempted while `ADMIN_SETUP_TOKEN` is not configured |

---

## Example

```bash
# Register (returns both tokens)
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"you@example.com","password":"Password123!"}'
# -> {"token":"...","refreshToken":"..."}

# Exchange a refresh token for a fresh pair (old refresh token is retired)
curl -X POST http://localhost:8080/api/auth/refresh \
  -H "Content-Type: application/json" \
  -d '{"refreshToken":"..."}'

# Create an opportunity as an admin
curl -X POST http://localhost:8080/api/opportunities \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <token>" \
  -d '{"title":"Spring Boot Hackathon","organization":"DevelopersHub","type":"HACKATHON","description":"Build something","url":"https://example.com","deadline":"2026-12-31T23:59:00","tags":["java","backend"]}'

# Browse and filter (no auth needed)
curl "http://localhost:8080/api/opportunities?type=HACKATHON&tag=java&keyword=spring&page=0&size=10"

# Submit an opportunity as a regular user, then approve it as an admin
curl -X POST http://localhost:8080/api/opportunities/submissions \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <user-token>" \
  -d '{"title":"Local OSS Meetup","organization":"Campus Club","type":"OPEN_SOURCE","description":"...","tags":["opensource"]}'
curl -X POST http://localhost:8080/api/opportunities/submissions/1/approve -H "Authorization: Bearer <admin-token>"
```

A listing looks like this:

```json
{
  "content": [
    {
      "id": 1,
      "title": "Spring Boot Hackathon",
      "organization": "DevelopersHub",
      "type": "HACKATHON",
      "level": "ANY",
      "description": "Build something",
      "url": "https://example.com",
      "deadline": "2026-12-31T23:59:00",
      "status": "APPROVED",
      "createdAt": "2026-10-28T17:13:26.807",
      "daysUntilDeadline": 42,
      "tags": [{ "id": 1, "name": "java" }]
    }
  ],
  "page": 0,
  "size": 10,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

## Web frontend

The `frontend/` directory contains a React (Vite) single-page app in the Mossline visual language — custom design tokens, fonts, nav, and footer — split into a scroll-driven landing page and the app itself:

- **Landing** (`/`) — the scroll story: hero, vision, solutions, and the station animation, with the opportunity totals (all-time and live right now) pulled from the API and counted up as the section scrolls into view
- **Browse** — paginated opportunity cards with deadline countdowns (soonest highlighted)
- **Search and filter** — keyword search across title and organization, type pills, level filter (beginner/intermediate/advanced), and tag filter, all reflected in the URL so views are shareable
- **Register / login** — JWT stored in `localStorage`, attached to API calls, with automatic refresh when the backend issues refresh tokens
- **Bookmark toggle** — save or unsave any opportunity straight from its card
- **Saved list** — your bookmarked opportunities, sorted by deadline
- **Submit** — users share opportunities they find; submissions go live after admin approval
- **Review** — admins approve or reject pending submissions from a queue
- **My submissions** — track the status of everything you have submitted
- **Show expired** — a toggle that reveals opportunities whose deadline has passed

Routes:

| Route | Page |
|---|---|
| `/` | Landing story |
| `/browse` | Browse and filter opportunities |
| `/login`, `/register` | Sign in / create an account |
| `/saved` | Your bookmarked opportunities |
| `/submit` | Share an opportunity for review |
| `/review` | Admin review queue (admin only) |
| `/my-submissions` | Status of everything you submitted |

Anything else redirects to `/browse`. Signed-out visitors who open a guarded page are sent to `/login` (and returned where they were headed after signing in); a non-admin who opens `/review` is sent back to `/browse`.

### Run it

```bash
# 1. Start the backend on http://localhost:8080
docker compose stop api web
docker compose up -d db
cd backend && ./mvnw spring-boot:run

# 2. Start the frontend dev server (in a second terminal)
cd frontend
npm ci
npm run dev
# open http://localhost:5173
```

The Vite dev server proxies `/api` requests to the backend on port 8080, so no CORS setup is needed for local development. For other setups, set `CORS_ALLOWED_ORIGINS` on the backend.

`npm run build` produces a production bundle in `frontend/dist`. CI builds the frontend on every pull request.

Use `npm ci` rather than `npm install` — it installs exactly the versions in
`package-lock.json`, which is what CI does, so your machine matches the build.

The dev server binds to `localhost` (IPv6). If `http://127.0.0.1:5173` does not
connect, use `http://localhost:5173` instead.

Before you push a frontend change, run the same checks CI runs:

```bash
cd frontend
npm run lint -- --max-warnings 0   # warnings are errors here
npm test
npm run build
```

---

## Contributing

New to the project, or ready to pick something up? Start with
**[CONTRIBUTING.md](CONTRIBUTING.md)** — it covers how to claim an issue, how to
name a branch, the commit format, and what a pull request needs before it can
be merged.

When you open an issue, the **Bug report** and **Feature request** templates
give you the right fields to fill in, so the next person can act on it without
asking you five follow-up questions.
