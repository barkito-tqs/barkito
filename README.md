# Barkito

[![CI](https://github.com/barkito-tqs/barkito/actions/workflows/ci.yml/badge.svg)](https://github.com/barkito-tqs/barkito/actions/workflows/ci.yml)

## Project abstract

**Barkito** is a light-mobility fleet-as-a-service platform for shared electric boats on city canals. An operator runs a fleet of small electric boats docked at hubs along the canals of a (fictional) city, on behalf of an institutional client. End users find available boats by dock, book them for a period or start an immediate use, and return them at any dock. The client sets the rules of use (zones, maximum duration, capacity per dock) and follows the service through KPIs and SLA compliance.

> Concretization details (city, institutional client, rules of use) to be finalized after approval at checkpoint I1.

## Run with Docker Compose

Needs Docker with the Compose plugin; no Java or Node installation.

```bash
docker compose up --build -d   # build the images and start the system
docker compose ps              # all five services should be running, the backend "healthy"
docker compose down            # stop and remove the containers
```

| Service | URL |
|---|---|
| Web UI | <http://localhost:3000> (calls to `/api` are proxied to the backend) |
| Backend API | <http://localhost:8080> (Swagger UI at `/swagger-ui.html`, health at `/actuator/health`) |

`docker compose up` also starts PostgreSQL (the `db` service, port 5432). The backend creates its tables with Flyway migrations on start, and the data lives in the `barkito-db` volume, so it survives `docker compose restart` and `docker compose down`. `docker compose down -v` deletes the volume and with it all data.

### Fleet telemetry simulator

The boats are played by the course's [fleet telemetry simulator](https://github.com/o-reis/tqs-telemetry-simulator) (the `simulator` service), through an MQTT broker (the `broker` service, port 1883 on localhost). Its scenario, [`simulator/scenario.yml`](simulator/scenario.yml), has the seeded docks and boats: each boat reports every 5 s, charges while locked at its dock, and answers the lock command that ends a trip. Boats move only when Barkito unlocks them, and two scripted faults show the maintenance flow. To watch the messages:

```bash
docker compose exec broker mosquitto_sub -v -t 'fleet/barkito/#'
```

**Load mode (SLO3).** [`simulator/load.yml`](simulator/load.yml) plays the same boats at 40 readings/s (one every 0.475 s each), with no scripted faults. Switch the simulator to it, and back:

```bash
SIMULATOR_SCENARIO_FILE=file:/config/load.yml docker compose up -d simulator
docker compose up -d simulator
```

The backend records the lag between a reading's `timestamp` and the moment its boat is updated in the timer `barkito.telemetry.lag`, with its p95 (SLO3 asks for < 2 s). The admin reads it at `/actuator/metrics/barkito.telemetry.lag.percentile?tag=phi:0.95` (token of the ADMIN role). The timestamp comes from the simulator's clock and the update from the backend's, so the lag is right only while both run on the same machine (as in Compose and on the deployment VM); a reading stamped in the future records nothing.

The simulator is pinned to a release (`SIMULATOR_VERSION`, default `1.0.1`). A backend run outside Compose has MQTT off (`BARKITO_MQTT_ENABLED=false`) and uses in-process stand-ins, as the tests do.

### Payments (Stripe test mode)

Without Stripe keys the backend uses a fake payment gateway, and the wallet saves a Visa test card with one click. To use Stripe's test mode, set both keys of a Stripe test account before starting Compose (never commit them):

```bash
export STRIPE_SECRET_KEY=sk_test_...              # read by the backend
export VITE_STRIPE_PUBLISHABLE_KEY=pk_test_...    # built into the web UI
docker compose up --build -d
```

In the wallet, use the test card `4242 4242 4242 4242` with any future expiry date and any CVC. For `npm run dev`, put `VITE_STRIPE_PUBLISHABLE_KEY` in `frontend/.env.local`.

The backend runs the `dev` profile by default, which also seeds the six docks the web UI uses, their boats and two Field Technicians (once: running it again adds nothing). To run the backend from the IDE or the terminal, start the database first: `docker compose up -d db`, then `cd backend && ./mvnw spring-boot:run` (it connects to `localhost:5432` with the user, password and database `barkito`), and `cd frontend && npm run dev` (Vite proxies `/api` to port 8080). The backend tests need Docker too: they start PostgreSQL with Testcontainers.

## Deployment environment (D4)

Every merge into `main` that passes CI is deployed to the university VM (`deti-tqs-03.ua.pt`): the last job of [CI](.github/workflows/ci.yml) on a push to `main` runs the [Deploy workflow](.github/workflows/deploy.yml). The VM is reachable only from the university network (on campus or through the UA VPN, `go.ua.pt`), so the workflow runs on a self-hosted GitHub Actions runner installed on the VM.

- The backend runs the `demo` profile. It seeds the same docks, boats and Field Technicians as `dev`, uses Stripe test mode, and accepts only tokens signed with the environment's own secret. The committed dev tokens are refused.
- Until sign-in with the identity provider (US-01), the deploy mints one token per role and builds them into the web UI. Anyone who can open the deployed web UI can act as every persona, which is acceptable only because the VM is not reachable from the internet. The tokens last 60 days; run the Deploy workflow by hand (*Run workflow* on `main`) to renew them; it deploys only a commit whose build and tests passed on `main`.
- A failed deploy (build, health checks or smoke test) rolls back to the images that were running before, so the VM keeps serving the last good version.
- Only the web UI is published, on port 80 by default. The API is reached through it at `/api`.
- Settings and secrets live in the GitHub environment `deployment` and are listed in [`deploy.env.example`](deploy.env.example).

On the VM, the runner is installed in `/opt/barkito/actions-runner` (a systemd service; its workspace, `_work`, holds the checkout) and the settings of a manual deploy are in `/opt/barkito/deploy.env` (mode 600). To deploy by hand on the VM, from a checkout of `main`:

```bash
.github/scripts/deploy.sh /opt/barkito/deploy.env
```

A manual deploy replaces the deployment the workflow made and uses the same database, so its values must match the secrets of the `deployment` environment.

## Project team

| Name | Student no. | Role |
|------|-------------|------|
| Claudino Martins | 127368 | Team Coordinator |
| Gonçalo Vila | 125990 | Product Owner |
| Rodrigo Simões | 125514 | QA Engineer |
| Simão Pinto | 126099 | DevOps Master |

All members are developers.

## Project bookmarks

- Jira backlog: <https://barkito-tqs.atlassian.net/jira/software/projects/BRK/boards/1/backlog>
- Related repositories: none
- API documentation: Swagger UI at `/swagger-ui.html` on the running backend (locally <http://localhost:8080/swagger-ui.html>); OpenAPI document at `/v3/api-docs`
- Static analysis dashboard: TBD
- Observability dashboard: TBD
- Deployed application: <http://deti-tqs-03.ua.pt> (university network or UA VPN only; available after the first deploy)
