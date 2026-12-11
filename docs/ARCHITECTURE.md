# Architecture

Map of the code: where things live, which way the dependencies point, and where to add new work. Domain words are defined in [`CONTEXT.md`](CONTEXT.md). The data model is in [`diagrams/er-diagram.md`](diagrams/er-diagram.md).

## System

| Part | Path | Stack |
|---|---|---|
| Backend | `backend/` | Java 21, Spring Boot, Maven. A modular monolith exposing a REST API under `/api/v1`. |
| Web UI | `frontend/` | React 19, TypeScript, Vite, React Router. Served by nginx in Docker, which proxies `/api` to the backend. |
| Identity provider | `keycloak` service in Compose, realm in `keycloak/barkito-realm.json` | Keycloak (OpenID Connect). Owns credentials, registration and roles, and issues the JWTs the backend checks. See [Identity](#identity). |
| Database | `db` service in Compose | PostgreSQL through Spring Data JPA. Flyway migrations in `backend/src/main/resources/db/migration`, one per module (`V1__fleet.sql`, `V2__maintenance.sql`, `V3__trips.sql`, `V4__accounts.sql`, `V6__payments.sql`; `V5__reservation_end.sql` changes trips `V7__trip.sql` adds the `trip` table to them and `V8__trip_reservation.sql` links a trip to its reservation, `V11__trip_overtime.sql` adds the maximum, the overtime warnings and the price breakdown to it, and `V12__trip_overtime_checks.sql` checks them, `V15__end_user_profile.sql` adds the profile columns to `customer`, `V17__unlock.sql` adds the boats' unlock codes, the trip's passengers and the index of one trip in progress per customer; `V16__rules.sql` adds the rules of use; `V18__sla_policy.sql` adds the SLA deadlines; `V19__reported_problem.sql` adds the problem an end user reported to `ticket`; `V20__trip_start_dock.sql` adds the dock a trip started from; `V21__trip_battery_alerts.sql` adds when a trip's low-battery warning and operator alert were sent). |

`docker-compose.yml` runs PostgreSQL, Keycloak, the backend, the web UI, an MQTT broker (Mosquitto), the course's fleet telemetry simulator (`ghcr.io/o-reis/tqs-telemetry-simulator`, scenario in `simulator/scenario.yml`), Prometheus and Grafana. The data lives in a named volume, so it survives a restart of the containers (`docker compose down -v` deletes it). Prometheus scrapes the backend's `/actuator/prometheus` every 15 s and keeps the samples in the `barkito-prometheus` volume. Grafana reads them; nginx serves it at `/grafana/` with its own login, and `monitoring/` provisions the datasource and the dashboards. Telemetry arrives and lock/unlock commands leave through ports: with `barkito.mqtt.enabled=true` (set by Compose) the adapters talk MQTT to the simulator, following its contract (copied in `backend/src/main/resources/schemas/contract`); otherwise, as in the tests and in a backend run from the IDE, in-process stand-ins take their place.

## Backend modules

Each module is a package `pt.ua.tqs.barkito.<module>` with these packages:

```
<module>/
├── controller/    REST controllers, request/response records, @RestControllerAdvice
├── application/   services (use cases), application exceptions, results returned to controllers
├── models/        JPA entities, value objects, enums, domain exceptions
├── repository/    Spring Data repositories (interfaces extending JpaRepository)
├── port/          interfaces for external integrations, only in modules that have one (TelemetrySource, PaymentGateway, BoatControl)
└── adapter/       implementations of those ports and other infrastructure, e.g. telemetry/adapter/mqtt, trips/adapter/mqtt, accounts/adapter/security
```

Persistence has no port: services use the Spring Data repositories and JPA entities directly. Every other external integration (fleet simulator, payment gateway, metrics store, WebSocket push) sits behind a port in `port/`, so it can be replaced by a fake in tests.

| Module | Holds | Status |
|---|---|---|
| `accounts` | `Role`, JWT security, the rules for who can reach each endpoint; `Customer`, the end user's account (profile from the token, created on the first request, see [Identity](#identity)), with the BR2 check that reserving and unlocking call (`CustomerService.requireCanReserveOrUnlock`) | in code |
| `fleet` | boats, docks, berths, boat lifecycle, including retiring a boat for a reason that fits its state (US-06, `POST /api/v1/boats/{id}/retirement`, transitions 25 to 29) and unlocking it (US-12, `BoatService.unlock`, transitions 7 and 8); each boat's six-digit unlock code (`UnlockCode`, random and unique, printed below its QR code), shown only to the operator in `BoatResponse`; publishes `BoatStateChanged`, and `BoatStatusRecorded` for every telemetry reading (US-30) | in code |
| `telemetry` | parses telemetry readings in the simulator contract's format (a vehicle is a boat by its code, a hub is a dock by its id; plugged in = locked at a dock; the battery rounded down) and applies them to boats, recording the lag from the reading's `timestamp` to the boat's update in the timer `barkito.telemetry.lag` (p95 published; SLO3), which `/actuator/metrics` shows to the ADMIN role. `adapter/mqtt/MqttTelemetrySource` subscribes to `fleet/{fleetId}/vehicles/+/telemetry`; `adapter/simulator/SimulatedTelemetrySource` stands in without MQTT | in code |
| `maintenance` | tickets opened when a boat needs a Field Technician, their assignment (BR17) and SLA deadlines (BR18); each technician's own tickets, notes and closing, which moves the boat through the fleet (US-22); the dock each technician is in charge of, set by the operator (US-39); the open tickets of a retired boat are closed at once, with their rows locked (US-06); the operator reassigns an open ticket with `PUT /api/v1/tickets/{id}/technician` (US-23), whatever the technician's open tickets, with the ticket row locked; the SLA deadlines (US-28, BR18): the client manager sets the closing deadline of each ticket type in whole minutes with `GET`/`PUT /api/v1/sla-deadlines` (`CLIENT_MANAGER`); `SlaDeadlines.ofMinutes` checks the limits (all four types, each more than 0, TOW more than its 30 min on site) and throws `InvalidSlaDeadlinesException` (422); `SlaService` stores them in `sla_policy` (last write wins) and `TicketService` reads the policy of the type each time it opens a ticket, which keeps its `due_at`, so a change applies only to tickets opened afterwards; the on-site deadline and the clock of towing stay fixed in `SlaPolicy`, and `MaintenanceRules` holds only the maximum of open tickets (BR17); overdue tickets (US-24, BR18): `OverdueTicketJob` checks every 10 s, `TicketService.markOverdue` marks each ticket past its deadline with its row locked, and closing a ticket after its deadline marks it too; either way the ticket publishes one `OperatorAlert`; a problem an end user reports when ending a trip (US-38) arrives as the fleet event `BoatProblemReported`, and `TicketService.onBoatProblemReported` keeps its category and note on the boat's open REPAIR ticket (`reported_category`, `reported_note`), which `TicketResponse.reportedProblem` shows apart from the technician's notes | in code |
| `alerts` | alerts pushed live to the web UI (US-24). A module raises one by publishing an `OperatorAlert` (`alerts.models`) as an event; `OperatorAlertRelay` sends it after the transaction commits through the `AlertChannel` port, whose adapter (`adapter/websocket`) is STOMP over WebSocket at `/api/v1/ws`, topic `/topic/operator/alerts`. The endpoint and its broker are set up in `config/WebSocketConfig`, shared with `trips`, which sends the end user's notices to the `/queue` user destinations (prefix `/user`). The operator dashboard (US-30) is told what changed on `/topic/operator/dashboard`: `DashboardRelay` sends a `DashboardChanged` (FLEET or TICKETS, and the id) after commit for each `BoatStateChanged` and `BoatStatusRecorded` of the fleet and for each one `maintenance` publishes when a ticket is opened, assigned, reassigned or closed; the web UI reloads that part at most once a second. Reused by the low-battery alerts (US-08): `trips` raises `LOW_BATTERY` for a boat on a trip | in code |
| `payments` | the saved payment method (US-16) and the trip deposit (US-17, BR2, BR13): `DepositService.hold(idpSubject, tripId, boatType)` authorises the deposit with manual capture, and unlocking (US-12) calls it before the unlock command and maps `DepositDeclinedException` to 422; `DepositService.settle(tripId, amountDueCents)` captures up to the deposit, releases the rest and charges the excess off-session, adding to `customer.debt_cents` only what cannot be charged; ending a trip (US-13) calls it with the price, and a failed unlock calls it with 0 in the same transaction before it rethrows (both methods join the caller's transaction, so a rollback after `hold` would lose the deposit row while the card stays authorised). Callers map `PaymentGatewayException` to 502 in their own handler, since `PaymentsExceptionHandler` covers only `PaymentMethodController`. The hold fee of a reservation that ended without a trip (US-19, BR8): `HoldFeeService.recordPending(reservationId, idpSubject, cents)`, which ending a reservation calls in its own transaction, stores a `PENDING` `HOLD_FEE` row (a fee of 0 stores nothing) without calling the gateway; `HoldFeeChargeJob` charges each one every 10 s in a transaction of its own, with the row locked, off-session with the key `hold-fee-<reservationId>`. A decline, or an account with no saved card, records it `FAILED` and adds it to the debt (BR2); any other gateway failure leaves it `PENDING` for the next run. Every money movement is a row of `payment` (`V6__payments.sql`, `V9__hold_fee.sql`: a row belongs to a trip or to a reservation). Each gateway call carries an idempotency key built from the trip (`deposit-<tripId>-<paymentMethodId>`, `capture-`, `cancel-`, `charge-<tripId>`), so a retry does not move the money twice. The gateway sits behind the `PaymentGateway` port: `adapter/stripe` when `STRIPE_SECRET_KEY` is set, `adapter/fake` otherwise in the `dev` profile only (other profiles refuse to start without the key) | in code |
| `trips` | reservations (US-10, US-11): BR3, BR6, BR8, BR9, BR10; cancelling, expiry every 10 s (`ReservationExpiryJob`) and the hold fee, handed to payments with `HoldFeeService.recordPending` (US-19) and announced as a `ReservationEnded` event; BR2 through `accounts` (`CustomerService.requireCanReserveOrUnlock`, which unlocking calls too); BR1 from the birth date of the account, read through the `CustomerProfiles` port (`trips/adapter/AccountsCustomerProfiles` implements it with `CustomerService`; it lives in `trips` because an adapter in `accounts` would make `accounts` depend on `trips`, a module cycle); the operating hours (BR6) and the minimum age per boat type (BR1) are read from `RulesService.current()` on each reservation. Unlocking (US-12): `UnlockService.unlock` behind `POST /api/v1/trips` (`{unlockCode, passengers}`, 201 with the trip) finds the boat by its unlock code (404 when none has it, and no command is sent), locks the account and checks, in this order, the state (409: a trip in progress, a reservation of another boat, the boat reserved by someone else, the user's own reservation expired at 15:00, a boat that is not bookable) and then the rules (422 with `rule`: BR1 without a reservation, BR2, BR4 against `BoatType.capacity()`, BR6 until closing time). In one transaction it converts the user's reservation, moves the boat to IN_USE, stores the trip with its passengers, holds the deposit and sends the unlock command through `BoatControl` by the boat code; when the boat refuses (409) or does not answer (504) it releases the deposit and rolls back. No refusal names the boat, and the only state it tells is a reservation by someone else, as the story asks; so an unlock code does not tell which boat it belongs to. Trips (US-13): `TripService.endCurrentTrip` ends the customer's trip in progress in the berth the end user chose, of the dock the boat reports being at (`GET /api/v1/trips/current` gives that dock and its free berths, `POST /api/v1/trips/current/end` takes `{berthId}` and, to report a problem with the boat (US-38), `problem: {category, note?}`, with `category` one of `ENGINE`, `HULL`, `BATTERY`, `OTHER` and a note of at most 1000 characters; a reported problem sends the boat to REPAIR_REQUIRED whatever its charger and battery (BR20) and publishes `BoatProblemReported` (in `fleet.models`, so `trips` and `maintenance` stay independent of each other), and it does not change the price); BR14 refuses with 409, a `reason` (`NOT_MOORED`, `WRONG_DOCK`, `BERTH_NOT_IN_SERVICE`, `BERTH_TAKEN`) and the `nearestDock` with a free berth (left out when none has one), measured from the boat or from its dock; the berth row is locked (`BerthRepository.findLockedById`) so that of two boats ending in one berth only the first does. In one transaction it moves the boat through `BoatService.endTrip` (BR20), records the berth, the end and the price (`TripPrice`: BR11 plus the BR8 hold fee), sends the lock command through the `BoatControl` port and settles the deposit, so a failed lock or payment leaves the trip in progress. `adapter/mqtt/MqttBoatControl` publishes the contract's command and waits for the boat's response (`barkito.mqtt.command-timeout`): a refusal is 409 with the boat's `reason`, no answer is 504; `adapter/simulator/SimulatedBoatControl` stands in without MQTT. End users read the free berths of every dock at `GET /api/v1/docks/free-berths`. The trip price (US-18, BR8, BR11): unlocking (US-12) calls `Reservation.convert(now)`, which turns the reservation CONVERTED with the hold fee of its started minutes, or expires it and throws `ReservationExpiredException` from 15:00 of hold on (the caller must keep the expiry: save before rethrowing or use `noRollbackFor`); unlocking then starts the trip with `Trip.start(reservation, now, maxMinutes, passengers)`, which keeps `reservation_id`; ending a trip (US-13) prices it with `TripPrice.of(boatType, duration, maxMinutes, holdFeeCents)`, the hold fee read from that reservation (`TripPrice.NO_HOLD_FEE` without one), stores the breakdown and settles the deposit with `totalCents()`. Overtime (US-20, BR12): a trip copies its `maxMinutes` from the rules of use (`RulesService.current().maxTripMinutes()`, 90 by default) when it starts, so a later change does not affect it; every started minute past it is overtime at `BoatType.overtimeCentsPerMinute()`, and `GET /api/v1/trips/current` returns `maxMinutes` and, once ended, the `price` breakdown. `OvertimeWarningJob` runs every 10 s (`barkito.trips.overtime-warning-job.enabled`) and calls `TripService.warnOvertime` only for the trips in progress that are owed a warning now (10 min or less from their maximum, not yet warned of the limit), each in a transaction of its own with the trip row locked: `Trip.dueWarning` decides `APPROACHING` (10 min before the maximum) or `LIMIT_REACHED` (at it; a late check sends only this one), the trip records it so it is sent once, and the `TripNotifier` port pushes it; its adapter (`adapter/websocket/StompTripNotifier`) sends it to the end user's STOMP destination `/user/queue/notices` on the `/api/v1/ws` endpoint, authenticated on CONNECT; user dashboard (US-29): `GET /api/v1/trips` lists the end user's ended trips, last first, each with the names of the docks it went from (`trip.start_dock_id`, the dock of the berth the boat left, read before the unlock frees it) and to, and its price breakdown as charged; trips ended before the breakdown was kept (BRK-65) are left out; low-battery alerts (US-08, BR7): `LowBatteryService` listens to the fleet's `BoatStatusRecorded` and, for a boat on a trip, in its own transaction with the trip row locked, warns the end user at 20 % or less through `TripNotifier` (`LowBatteryNotice` on `/user/queue/notices`), sending them to the nearest dock with a free berth (BR14), the nearest dock when all are full, or the dock the trip started from when the reading has no position, and alerts the operators with an `OperatorAlert` of type `LOW_BATTERY` at 10 % or less, or at 20 % or less when no dock has a free berth; each once per trip (`trip.low_battery_warned_at`, `operator_alerted_at`), and a failure is logged without failing the reading; BR16, an immobilised boat ends its trip: `TripService.onBoatStateChanged` reacts to the fleet's `BoatStateChanged` IN_USE → TOW_REQUIRED (lifecycle transition 21) inside the reading's transaction, ends the trip with no berth, charged until then with no towing fee and no lock command, and settles the deposit, and after the commit `TRIP_ENDED` (`TripEndedNotice`) goes to `/user/queue/notices` through `TripNotifier` | in code |
| `rules` | the rules of use the client manager sets (US-26): the maximum trip duration (BR12), the operating hours (BR6, `OperatingHours`) and the minimum driver age per boat type (BR1), in `usage_rules` (one row) and `boat_type_rules`. `RulesOfUse.of` checks the limits (maximum > 10 min, opening before closing on the same day with more than one 15 min hold between, ages ≥ 16) and throws `InvalidRulesOfUseException` (422). `RulesService.current()` reads them from the database on every call and `change()` replaces them (last write wins); `GET`/`PUT /api/v1/rules-of-use` serve the `CLIENT_MANAGER`. Trips read it for reservations (BR1, BR6) and for the maximum a trip copies when it starts; maintenance reads the hours for the SLA clock of new tickets (BR18) | in code |
| `extensions` | see the ER diagram's "Tables by module" | planned |
| `config` | cross-cutting Spring config (the `RequestIdFilter`, which gives each HTTP request an id in its JSON log lines and in the `X-Request-Id` header, BRK-1267; OpenAPI, the `Clock`, the WebSocket endpoint and its broker, the rule parameters, dev data seeding) | in code |

### Dependency rules

[`ArchitectureTest`](../backend/src/test/java/pt/ua/tqs/barkito/ArchitectureTest.java) (ArchUnit) enforces these, and the build fails when one is broken:

- `models` depends on no other package of its module. It may use JPA annotations, but not Spring beans or web types. It may use other modules' `models` types.
- `repository` depends only on `models`.
- `application` depends on `models`, `repository` and `port`, never on `controller` or `adapter`.
- `controller` depends on `application` and `models`, never on `repository`.
- A module's adapters do not depend on another module's adapters.
- There are no dependency cycles between modules.

A module uses another module through its `application` services or `models` types, never through its `repository`. Only the cross-cutting `config` package (the dev seeders) may use any module's repositories. For example, `TelemetryService` calls `fleet.application.BoatService.recordStatus`, and `TelemetryReading` carries a `fleet.models.BoatStatus`.

The fleet publishes every change of a boat's state as a `BoatStateChanged` event through Spring's `ApplicationEventPublisher`; other modules react with an `@EventListener` in their `application` layer (for example `TicketService` opens a ticket when a boat enters `REPAIR_REQUIRED`). Listeners run synchronously, inside the transaction of `BoatService`. `trips` publishes `ReservationEnded` the same way when a reservation ends without becoming a trip; after a fault it is published inside the boat's transaction, so its listeners must hand slow work off, for example with `@Async`. The hold fee does not go through the event: `trips` already depends on `payments` (`DepositService`), so a `payments` listener on a `trips` event would make a cycle; `trips` calls `HoldFeeService.recordPending` instead, which only writes a row, and `HoldFeeChargeJob` calls the gateway later.

### Conventions

- **Entities** are JPA `@Entity` classes in `models`. A state change goes through a method named after the domain action, which checks the business rule and refuses an invalid change (`boat.activate()` throws `BoatTransitionRefusedException`). Entities have no public setters for state that a rule guards. Factories are named after the domain action (`Boat.register`, `Dock.register`). Value objects and enums that are not stored on their own are records or enums.
- **Business rule constants** live on the domain type they constrain, as named constants that cite the rule ID from [`business-rules.md`](business-rules.md) (`Boat.MIN_BOOKABLE_BATTERY_PERCENT`, BR5).
- **Repositories** in `repository` extend `JpaRepository<Entity, Id>` (`BoatRepository`). Tables and columns take the names in the ER diagram. Services receive repositories through their constructor.
- **Ports** are interfaces in `port`, only for external integrations (`TelemetrySource`). Adapters in `adapter` implement them as Spring beans. Services receive the ports through their constructor.
- **Services** in `application` are `@Service` classes, one per aggregate or use case group (`BoatService`, `DockService`). They throw application exceptions such as `DockNotFoundException` or `DuplicateDockNameException`. The domain throws its own, such as `BoatTransitionRefusedException`.
- **Controllers** map `/api/v1/<resource>`. They take `@Valid` request records and return response records built with `XResponse.from(...)`, never domain objects. They are documented with springdoc `@Operation`/`@ApiResponse`. An action on a resource is a `POST` to a sub-resource noun (`POST /boats/{id}/activation`).
- **Errors** are RFC 9457 Problem Details. Each module has one `@RestControllerAdvice` (for example `FleetExceptionHandler`) that maps its exceptions: not found → 404, conflict with current state → 409, a broken business rule → 422, bean validation → 400.
- **Security**: `SecurityConfig` grants every endpoint to exactly one role and refuses everything else (`denyAll`). Roles come from the JWT claim `realm_access.roles`. The resource server picks the validator by the token's `iss` (`SecurityConfig`): Keycloak (`KeycloakJwtConfig`, RS256 with the JWKS, mandatory properties outside `dev`) in every profile, and `barkito-dev` (`DevJwtConfig`, HS256 with `barkito.dev.jwt-secret`) only in `dev`. Any other issuer is 401. The WebSocket handshake (`/api/v1/ws`) is open; `StompSecurityConfig` requires the bearer token in the STOMP CONNECT frame, validates it by its issuer like the REST API, and lets a role subscribe only to its own destinations (`/topic/operator/**` → OPERATOR, `/user/queue/**` → END_USER, each end user getting only their own notices, since the STOMP user is the token subject); clients cannot send. The `dev` profile also accepts the tokens in `dev-tokens.env`. See [Identity](#identity).
- **Logs** are JSON in the Elastic Common Schema (ECS), one object per line on the console, in every profile (`logging.structured.format.console=ecs`). Each line written while handling an HTTP request carries its `requestId`, also returned in the `X-Request-Id` response header (`config/RequestIdFilter`; a well-formed id sent by the caller is kept). Log through SLF4J with `{}` placeholders, and never log secrets, tokens or personal data (Quality Manual 3.1): refer to boats, tickets and trips by their code or id, never to an end user or a card.
- **Concurrency** is settled by the database, never by `synchronized` or an in-memory lock: `@Version` on `Boat` (optimistic lock, a boat is reserved once), unique indexes (one active reservation per customer, one trip in progress per customer, dock names ignoring case) and row locks for tickets (`TicketRepository.findLockedById`) for docks when berths are added (`DockRepository.findLockedById`) and for accounts when they change (`CustomerRepository.findLockedByIdpSubject`). Reserving and unlocking both lock the account first (`CustomerService.lockAccount`), so a reservation and an unlock of one user queue and BR3 holds across the two tables. An account is registered with `insert ... on conflict do nothing`, so two first requests of one user register it once. `BoatService.recordStatus` is `@Retryable`: a telemetry reading is retried, up to 3 attempts, when it hits an optimistic-lock conflict.
- **Migrations**: the schema changes only through a new Flyway script (`V<n>__<module>.sql`); `spring.jpa.hibernate.ddl-auto=validate` makes the application refuse to start when an entity and the schema disagree.
- **Dev profile**: `@Profile("dev")` beans seed data (`DevDockSeeder`, `DevBoatSeeder`, `DevTechnicianSeeder`, idempotent: they add only what is missing. The dev end user starts with no trip and unlocks a boat in the app (US-12), reading the code from the QR code on the operator's boat page) and configure the dev JWT decoder. Deployed environments must not run it.

## Identity

Keycloak owns who people are; the database owns what they do in Barkito.

| Owned by | What |
|---|---|
| Keycloak (realm `barkito`) | credentials, registration, sign-in, the roles (`realm_access.roles`), and the name, email and `birthdate` of each user |
| The Barkito database | the domain data of an end user: `customer` (payment method, debt, a copy of the profile), reservations and trips |

### Flow

1. The browser opens the web UI. `keycloak-js` (`frontend/src/auth/keycloak.ts`) starts with `check-sso`, which restores an existing Keycloak session without forcing a login. Only when the user clicks *Sign in* or *Create an account* does it redirect to Keycloak, with the authorization code flow and PKCE (S256). The client `barkito-web` is public, has no secret and has direct access grants off, so a password can only be typed into Keycloak's own pages.
2. Keycloak authenticates or registers the user and returns an RS256-signed access token with `sub`, `name`, `email`, `birthdate`, `realm_access.roles` and `iss`.
3. The web UI sends the token as `Authorization: Bearer` on every `/api` request and refreshes it before it expires (`frontend/src/api/auth.ts`).
4. The backend picks the validator by the token's `iss`, checks the signature and the issuer, and maps the roles (`SecurityConfig`, `RealmRolesConverter`).
5. An end-user endpoint takes an `EndUserProfile` parameter. `EndUserProfileResolver` (`accounts/adapter/security`, the only place that reads an end user's token) builds it from the claims and calls `CustomerService.findOrRegister`, which creates the `Customer` on the first request and returns it afterwards. The controller never sees the token.

### Trusted issuers

| Profile | Keycloak (RS256, JWKS) | `barkito-dev` (HS256, `barkito.dev.jwt-secret`) |
|---|---|---|
| `dev` (default) | trusted when `BARKITO_SECURITY_KEYCLOAK_ISSUER` and `BARKITO_SECURITY_KEYCLOAK_JWKSETURI` are set (the Compose stack sets them), optional so the backend starts from the IDE without Keycloak | trusted (`DevJwtConfig`) |
| `demo` (deployment) and every other profile | trusted; both properties are mandatory and startup fails without them | not defined, so its tokens are 401 |

`JwtIssuerAuthenticationManagerResolver` holds one authentication manager per `TrustedIssuer`. A token whose `iss` is not in the map is 401.

### Just-in-time provisioning

The account is born on the first authenticated end-user request. The alternatives were refused: a `/me` endpoint the web UI must call first (an end user who skips it, or a client that is not the web UI, would hit endpoints with no account), events from the identity provider (Keycloak needs a custom event listener for them, and a lost event leaves a user with no account), and SCIM (a protocol for syncing users from a directory, far more than this needs). Provisioning on the request needs nothing in Keycloak and cannot be skipped.

- A token that lacks `name`, `email` or `birthdate`, or with a birth date that is not `yyyy-MM-dd`, is refused with 403 and a problem detail (`IncompleteProfileException`, `AccountsExceptionHandler`), and no account is created. The realm requires the birth date at registration (BR1), so a user who registered there always has one.
- The account is linked by `sub` (`customer.idp_subject`, unique), never by email. Email is not unique in `customer`: the user can change it in Keycloak, and Barkito does not depend on the realm's duplicate-email setting. Reservations and trips carry the same `sub` in `customer_id`.
- The profile is stored once, when the account is registered; later changes in Keycloak are not copied. Registering is `insert ... on conflict do nothing`, so two first requests of one user create one account.
- Accounts that existed before `V15__end_user_profile.sql` were backfilled with placeholders: name `Unknown`, email `<idp_subject>@invalid`, birth date 1990-01-01 and the migration time as `created_at`. Nothing refreshes a stored profile from a later token, so those accounts keep the placeholders (and BR1 reads the placeholder birth date) until they are corrected.
- BR1 (minimum age) reads the stored birth date through the `CustomerProfiles` port of `trips`.

### The issuer inside and outside Docker

The `iss` of a token is the address the browser used to reach Keycloak, `http://localhost:8180/auth/realms/barkito` in development. From inside the backend's container `localhost` is the backend itself, so the backend cannot fetch Keycloak's discovery document from that address. `KeycloakJwtConfig` therefore does not use discovery: it checks the public issuer (`BARKITO_SECURITY_KEYCLOAK_ISSUER`) and reads the keys from the address the container reaches (`BARKITO_SECURITY_KEYCLOAK_JWKSETURI`, `http://keycloak:8080/auth/realms/barkito/protocol/openid-connect/certs`). Keycloak is started with `KC_HOSTNAME=http://localhost:8180/auth` so that every token carries the browser-visible issuer, and with `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true` so that server-to-server calls use the address they came in on.

### Deployment (docker-compose.deploy.yml)

How to deploy, open the demo and reach the admin console is in the [README](../README.md#deployment-environment-d4). The reasons behind the setup:

- **Exposure.** nginx publishes only `/auth/realms/barkito/` and `/auth/resources/`; every other `/auth/` path is 404, so the admin console and the other realms are not public. Keycloak is published only on the VM's loopback.
- **HTTPS.** `keycloak-js` needs a secure context (WebCrypto for PKCE), which plain HTTP on a name other than `localhost` is not, so the VM serves HTTPS with a self-signed certificate.
- **Hostname.** Keycloak runs with `KC_HOSTNAME_STRICT=false` and no fixed `KC_HOSTNAME`: a fixed hostname sent the admin console login, opened through the ssh tunnel, to the public address, where the master realm is closed. nginx instead sets the `X-Forwarded-*` headers to fixed values, so a client cannot change the issuer by sending its own.
- **No persistence.** Keycloak runs in `start` mode with `KC_DB=dev-file` and no volume: each deploy imports the realm again and registered accounts are lost, while `customer` rows stay in PostgreSQL keyed by `sub`. The real path is [BRK-1299](https://barkito-tqs.atlassian.net/browse/BRK-1299).

## Backend tests

Tests mirror the main package. Each test runs at the narrowest level that proves the behaviour:

| What | Where | How |
|---|---|---|
| Entities and services | `<module>/models`, `<module>/application` | Plain JUnit 5 and Mockito, no Spring. Services get a mocked repository. |
| Repositories | `<module>/repository/*RepositoryIT` | `@DataJpaTest` against PostgreSQL in Testcontainers (`PostgresTestcontainer`, one container shared by all tests). Constraints, custom queries and locks. |
| Controllers | `<module>/controller/*ControllerTest` | `@WebMvcTest` with `SecuredWebMvcTestConfig` and `TestRoles.as(Role)`. The service is a `@MockitoBean`. |
| Endpoint authorization | `accounts/adapter/security/EndpointAuthorizationTest` | One row per endpoint and role. Every new endpoint adds a row. |
| Acceptance (Gherkin) | `src/test/resources/features/<module>/*.feature`, steps in `bdd/` | Cucumber with Spring. |
| Architecture | `ArchitectureTest` | ArchUnit. |
| API (HTTP) | `<module>/*ApiIT`, extending `ApiIntegrationTest` | REST Assured against the whole app on a random port, with real dev tokens, a fixed clock (10:00 Lisbon) and the shared PostgreSQL container. Each test removes the rows it stored. |
| Integration | `*IT` classes (Spring context, concurrency, API documentation) | Failsafe, against the shared PostgreSQL container. Surefire runs the `*Test` classes, Failsafe the `*IT` ones; `./mvnw verify` runs both. |

## Web UI

```
frontend/src/
├── api/         http.ts (fetch wrapper, ApiError from Problem Details), store.ts (app state), mockData.ts
├── auth/        keycloak.ts (keycloak-js, PKCE), identity.ts (user and role from the token), session.tsx, SignIn in pages/
├── domain/      types.ts mirrors the API types; rules.ts and pricing.ts are client-side checks
├── pages/       one folder per role: user/, operator/, technician/, client/, admin/
├── components/  AppShell, RequireRole, nav, shared UI (ui.tsx)
├── lib/         formatting and hooks with no domain meaning
└── styles/      tokens.css (design tokens), base.css, components.css
```

- **`store.ts` mixes the real API and mocks.** Docks and berths call the backend through `http`. Every other action is an in-memory stand-in with the same signature and the same `ApiError` status codes, so a screen moves to the real API by changing only the store function. When a backend endpoint arrives, replace the matching mock in `store.ts`.
- **Live alerts** come through `api/alerts.ts` (STOMP over WebSocket, `@stomp/stompjs`), which sends the token in the CONNECT frame. `AppShell` listens while an operator is signed in, on one connection: each alert goes to `receiveOperatorAlert` in `store.ts`, which shows it as a notice and reloads what it concerns, and each dashboard change to `receiveDashboardChange`, which reloads the boats or the tickets at most once a second (US-30). While an end user is signed in, `api/notices.ts` listens to `/user/queue/notices` and shows each overtime warning (BR12), low-battery warning (BR7) and trip-ended notice (BR16) as a toast through `pushNotice`.
- **The backend is the source of truth for business rules.** `domain/rules.ts` and `domain/pricing.ts` exist for the mocks and for immediate feedback in forms. A rule that the backend enforces must not live only in the frontend.
- **Routes** are declared in the `AREAS` table in `App.tsx`, each with the one role that may open it. `RequireRole` guards them.
- **Styling** uses the CSS variables in `styles/tokens.css`. Shared components are in `components/ui.tsx`.

## Where to add

**A new endpoint**
1. Add the use case to the module's service in `application`, and the rule it needs to the entity in `models`.
2. Add the controller method, the request/response records and the springdoc annotations in `controller`.
3. Map any new exception in the module's `@RestControllerAdvice`.
4. Add the role rule in `SecurityConfig` and a row in `EndpointAuthorizationTest`.
5. Tests: entity/service unit tests, a `@WebMvcTest`, and a Cucumber scenario if it is a core story.

**A new entity or aggregate**
1. Add the `@Entity` in `<module>/models`. Use the table and column names in the ER diagram.
2. Add a Flyway script `V<n>__<module>.sql` for its table, and its `JpaRepository` interface in `<module>/repository`, with a `*RepositoryIT` for its constraints and custom queries.

**A new external integration**
1. Add the port interface in `<module>/port`, named after what the module needs (`PaymentGateway`), not after the provider.
2. Add the adapter in `<module>/adapter/<name>` and a fake for tests.

**A new module**
1. Create `pt.ua.tqs.barkito.<module>` with `controller`, `application`, `models` and `repository`, plus `port` and `adapter` only if it has an external integration. `ArchitectureTest` covers it automatically.
2. Take the module name and its tables from the ER diagram's "Tables by module".

**A new screen**
1. Add the page under `pages/<role>/` and a row in `AREAS` in `App.tsx`. Add it to `components/nav.ts` if it belongs in the menu.
2. Read and write through `api/store.ts`, never with `fetch` directly.
