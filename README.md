# Barkito

[![CI](https://github.com/barkito-tqs/barkito/actions/workflows/ci.yml/badge.svg)](https://github.com/barkito-tqs/barkito/actions/workflows/ci.yml)

## Project abstract

**Barkito** is a light-mobility fleet-as-a-service platform for shared electric boats on the canals of Ria Nova, a fictional coastal city. An operator runs a fleet of small electric boats, docked at hubs where every berth has a charger, on behalf of an institutional client, the Municipality of Ria Nova. End users find available boats by dock and type (Standard or XL), reserve one for up to 15 minutes or unlock it straight away with the code on the boat, pay per minute, and end the trip in a free berth of any dock. The client sets the rules of use (maximum trip duration, opening hours, minimum driver age, berths per dock, SLA deadlines) and follows the service through business KPIs and technical metrics.

## Run with Docker Compose

Needs Docker with the Compose plugin; no Java or Node installation.

```bash
docker compose up --build -d   # build the images and start the system
docker compose ps              # all eight services should be running, the backend "healthy"
docker compose down            # stop and remove the containers
```

| Service | URL |
|---|---|
| Web UI | <http://localhost:3000> (calls to `/api` are proxied to the backend) |
| Backend API | <http://localhost:8080> (Swagger UI at `/swagger-ui.html`, health at `/actuator/health`) |
| Keycloak | <http://localhost:8180/auth> (the realm `barkito`; admin console at `/auth/admin`, user `admin`, password `admin`, development only) |
| Grafana | <http://localhost:3000/grafana/> (admin / admin; dashboard *Barkito backend*) |
| Prometheus | <http://localhost:9090> |

`docker compose up` also starts Keycloak (the `keycloak` service, port 8180, with its own PostgreSQL in the `keycloak-db` service and the `barkito-keycloak-db` volume, so registered accounts survive `docker compose down`), PostgreSQL (the `db` service, port 5432), Prometheus (the `prometheus` service, port 9090 on localhost) and Grafana (the `grafana` service, reached only through the web at `/grafana/`). Grafana also provisions the SLO alert rules (folder *Barkito*, Alerting → Alert rules), which fire when SLO1–SLO3 are broken; in the deployment they are also posted to the team's Discord channel. The backend creates its tables with Flyway migrations on start, and the data lives in the `barkito-db` volume, so it survives `docker compose restart` and `docker compose down`. `docker compose down -v` deletes the volumes and with them all data, including the Prometheus samples (`barkito-prometheus`).

### Sign in and test users

Users register and sign in through Keycloak. Keycloak imports the realm [`keycloak/barkito-realm.json`](keycloak/barkito-realm.json) when its database is empty, and on every `docker compose up` the one-shot `keycloak-config` service applies the file again with [keycloak-config-cli](https://github.com/adorsys/keycloak-config-cli) and exits, so an edit to the file reaches a running Keycloak with `docker compose up keycloak-config`. The web UI's buttons open Keycloak's pages; the backend trusts the tokens it issues. The realm has seven test users. The two end users have the password `barkito-<username>`; the five staff users (operator, technicians, client manager and admin) share the password `barkito-staff` locally, set by `BARKITO_STAFF_PASSWORD` in `docker-compose.yml` and read by the `${BARKITO_STAFF_PASSWORD}` placeholders of the realm file:

| Username | Role | Note |
|---|---|---|
| `user` | End user | born 1990-05-15 |
| `user-minor` | End user | born 2009-12-31, under the minimum age (BR1) |
| `operator` | Operator | |
| `technician`, `technician-rui` | Field Technician | |
| `client-manager` | Client manager | |
| `admin` | Administrator | |

These passwords are not secrets: they are in the repository on purpose and only serve the local environment. Never reuse them anywhere else. The deployed realm is public, so there the staff users take their password from the secret `BARKITO_STAFF_PASSWORD` (the committed one does not work); the two end users keep theirs, since an end user reaches no staff area. How the backend validates the tokens, and how it creates the account of a user on the first request, is in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md#identity). To call the API by hand, see [Calling the API locally](docs/qa/development-workflow.md#calling-the-api-locally).

**Login theme.** The realm's `loginTheme` is `barkito`, a theme in [`keycloak/themes/barkito`](keycloak/themes/barkito) that inherits from the built-in `keycloak.v2` and paints the Barkito palette, logo and type (the tokens of `frontend/src/styles/tokens.css`). Compose mounts it at `/opt/keycloak/themes`, so editing its CSS shows on the next page load. Changing `keycloak/barkito-realm.json` itself reaches a running Keycloak with `docker compose up keycloak-config`. It is a child of the built-in `keycloak.v2` (PatternFly 5): `theme.properties` keeps the parent's `styles.css` and adds `css/barkito.css`, which repaints the `--keycloak-*` hooks and the PatternFly tokens, draws one border per field and turns PatternFly's pseudo-element outline off. In the deployment the theme comes with the same checkout (no separate image), and in `start` mode Keycloak caches themes, so a change needs the container recreated.

### Fleet telemetry simulator

The boats are played by the course's [fleet telemetry simulator](https://github.com/o-reis/tqs-telemetry-simulator) (the `simulator` service), through an MQTT broker (the `broker` service, port 1883 on localhost). Its scenario, [`simulator/scenario.yml`](simulator/scenario.yml), has the seeded docks and boats: each boat reports every 5 s, charges while locked at its dock, and answers the lock command that ends a trip. Boats move only when Barkito unlocks them, and two scripted faults show the maintenance flow. To watch the messages:

```bash
docker compose exec broker mosquitto_sub -v -t 'fleet/barkito/#'
```

**Load mode (SLO3).** [`simulator/load.yml`](simulator/load.yml) plays the same boats at 40 readings/s (one every 0.45 s each), with no scripted faults. Switch the simulator to it, and back:

```bash
SIMULATOR_SCENARIO_FILE=file:/config/load.yml docker compose up -d simulator
docker compose up -d simulator
```

The backend records the lag between a reading's `timestamp` and the moment its boat is updated in the timer `barkito.telemetry.lag`, with its p95 (SLO3 asks for < 2 s). The admin reads it at `/actuator/metrics/barkito.telemetry.lag.percentile?tag=phi:0.95` (token of the ADMIN role). The same p95 is on the Grafana dashboard *Barkito backend*. The timestamp comes from the simulator's clock and the update from the backend's, so the lag is right only while both run on the same machine (as in Compose and on the deployment VM); a reading stamped in the future records nothing.

The simulator is pinned to a release (`SIMULATOR_VERSION`, default `1.0.1`). A backend run outside Compose has MQTT off (`BARKITO_MQTT_ENABLED=false`) and uses in-process stand-ins, as the tests do.

### Payments (Stripe test mode)

Without Stripe keys the backend uses a fake payment gateway, and the wallet saves a Visa test card with one click. To use Stripe's test mode, set both keys of a Stripe test account before starting Compose (never commit them):

```bash
export STRIPE_SECRET_KEY=sk_test_...              # read by the backend
export VITE_STRIPE_PUBLISHABLE_KEY=pk_test_...    # built into the web UI
docker compose up --build -d
```

In the wallet, use the test card `4242 4242 4242 4242` with any future expiry date and any CVC. For `npm run dev`, put `VITE_STRIPE_PUBLISHABLE_KEY` in `frontend/.env.local`.

The backend runs the `dev` profile by default, which also seeds the six docks the web UI uses, their boats, two Field Technicians and 5 weeks of past trips and closed tickets for the KPIs (once: running it again adds nothing). To run the backend from the IDE or the terminal, start the database first: `docker compose up -d db`, then `cd backend && ./mvnw spring-boot:run` (it connects to `localhost:5432` with the user, password and database `barkito`), and `cd frontend && npm run dev` (Vite proxies `/api` to port 8080). The backend tests need Docker too: they start PostgreSQL with Testcontainers.

## Deployment environment (D4)

Every merge into `main` that passes CI is deployed to the university VM (`deti-tqs-03.ua.pt`): the last job of [CI](.github/workflows/ci.yml) on a push to `main` runs the [Deploy workflow](.github/workflows/deploy.yml). The VM is reachable only from the university network (on campus or through the UA VPN, `go.ua.pt`), so the workflow runs on a self-hosted GitHub Actions runner installed on the VM.

- The backend runs the `demo` profile. It seeds the same docks, boats, Field Technicians and history as `dev`, uses Stripe test mode, and trusts the tokens of Keycloak alone. Tokens of the `barkito-dev` issuer are refused.
- Users register and sign in through Keycloak, which the web reaches at `/auth` on its own address. Keycloak keeps its data in its own PostgreSQL (`keycloak-db`, volume `barkito-keycloak-db`, password from the secret `KEYCLOAK_DB_PASSWORD`), and every deploy applies the `barkito` realm of [`keycloak/barkito-realm.json`](keycloak/barkito-realm.json) with keycloak-config-cli. The admin password comes from the secret `KEYCLOAK_ADMIN_PASSWORD`.
- A failed deploy (build, health checks or smoke test) rolls back to the images that were running before, so the VM keeps serving the last good version.
- Only the web UI is published: HTTPS on port 443, and HTTP on port 80 redirecting to it. The API is reached through it at `/api`, and only the `barkito` realm of Keycloak at `/auth`.
- Settings and secrets live in the GitHub environment `deployment` and are listed in [`deploy.env.example`](deploy.env.example).

### Opening the demo

Open <https://deti-tqs-03.ua.pt> (from the university network or the UA VPN). The web serves HTTPS with a self-signed certificate, which the first deploy makes on the VM and the next ones reuse, so the browser warns that the connection is not private: accept it once (*Advanced*, then *Proceed*). The sign-in does not start without HTTPS.

### Keycloak admin console

The admin console is not public. It listens only on the VM's loopback, so open an ssh tunnel to the VM and use the console in your browser:

```bash
ssh -L 8180:localhost:8180 <user>@deti-tqs-03.ua.pt
# then open http://localhost:8180/auth/admin (user admin, password: the secret KEYCLOAK_ADMIN_PASSWORD)
```

### Keycloak accounts and realm changes

The accounts people register in the demo survive every deploy. The realm is configuration as code: each deploy runs keycloak-config-cli on [`keycloak/barkito-realm.json`](keycloak/barkito-realm.json) after the other services are up, and the deploy fails (and rolls back the images) if the file cannot be applied. A file that cannot be read leaves the realm as the last good deploy left it; one that fails halfway may leave it partly applied, until the next good deploy. Things to know:

- **Change the realm in the file, not in the admin console.** Every deploy puts back what the file describes, the seeded test users included, and removes the clients, roles, client scopes and flows it created earlier and that are no longer in the file. Accounts that are not in the file are never touched.
- **The first deploy with this setup starts Keycloak on an empty database**, so the accounts registered before it are lost one last time; the realm and its test users come from the file.
- **`KEYCLOAK_ADMIN_PASSWORD` is applied only once**, when Keycloak starts on an empty database. To change it later, change it in the admin console first and then the secret, or keycloak-config-cli can no longer log in and every deploy fails.
- **`KEYCLOAK_DB_PASSWORD` is applied only when the `barkito-keycloak-db` volume is created**, like `POSTGRES_PASSWORD`.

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
- API documentation: Swagger UI at <https://deti-tqs-03.ua.pt/swagger-ui.html> (university network or UA VPN only) and locally at <http://localhost:8080/swagger-ui.html>; OpenAPI document at `/v3/api-docs`. Endpoints still need a Keycloak token; why it is open is in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md#api-documentation)
- Public GBFS v3.0 feed (US-37): <https://deti-tqs-03.ua.pt/api/v1/gbfs/gbfs.json> (locally <http://localhost:8080/api/v1/gbfs/gbfs.json>); open data, no sign-in
- Static analysis dashboard: SonarCloud, <https://sonarcloud.io/dashboard?id=barkito-tqs_barkito>
- Observability dashboard: Grafana, <https://deti-tqs-03.ua.pt/grafana/> (dashboard *Barkito backend* and the SLO alert rules; university network or UA VPN only); locally <http://localhost:3000/grafana/>
- Deployed application: <https://deti-tqs-03.ua.pt> (university network or UA VPN only)
- Test results in Xray: the Test Executions imported by CI on every merge to `develop`, newest first: <https://barkito-tqs.atlassian.net/issues/?jql=project%20%3D%20BRK%20AND%20issuetype%20%3D%20%22Test%20Execution%22%20ORDER%20BY%20created%20DESC>
- Pipelines (GitHub Actions): [CI](https://github.com/barkito-tqs/barkito/actions/workflows/ci.yml) on every pull request and push, [E2E tests](https://github.com/barkito-tqs/barkito/actions/workflows/e2e.yml) (the critical one on every PR to `develop`, all of them on the release PR to `main`), [Load tests](https://github.com/barkito-tqs/barkito/actions/workflows/load-tests.yml) on the release PR to `main`, on the university VM, and by hand, [Deploy](https://github.com/barkito-tqs/barkito/actions/workflows/deploy.yml) on every merge to `main`
- QA documentation: [development workflow](docs/qa/development-workflow.md) (with [what runs when](docs/qa/development-workflow.md#what-runs-when)), [E2E tests](docs/qa/e2e-tests.md), [load tests](docs/qa/load-tests.md); the QA Manual and the Product Specification are in [`docs/`](docs/)
