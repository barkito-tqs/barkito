# Barkito: entity-relationship diagram

Logical data model for the PostgreSQL database, derived from the conceptual model of the Product Specification (3.1), the business rules (3.2) and the boat lifecycle (3.3). Table and column names are the ones the JPA entities and the Flyway scripts use. The diagram is the target model: part of it exists in the database now and the rest arrives with the stories named below.

Conventions:

- Primary keys are `UUID`, except for reference tables keyed by their code (`boat_type`, `sla_policy`).
- Money is stored in cents (`*_cents`, integer) so prices never suffer rounding errors.
- Timestamps are `TIMESTAMPTZ` (UTC); domain code reads the time from an injected clock.
- Each module owns its tables (section 4.3). References between modules are plain foreign keys to the other module's `id`, never joins into its internals.
- Accounts with no domain data (operators, client managers, admins) live only in the identity provider and have no table.

![Entity-relationship diagram of the Barkito data model](er-diagram.png)

The source is [`er-diagram.dbml`](er-diagram.dbml). To update the image, paste it into [dbdiagram.io](https://dbdiagram.io/d) and export it as PNG.

> The image was exported before the persistence work (BRK-413) and still shows the first version of the model. The DBML and this page are current; re-export the PNG from the DBML to match.

## What exists now

The Flyway migrations in `backend/src/main/resources/db/migration` create 14 of the tables, one script per module:

| Script | Tables |
|---|---|
| `V1__fleet.sql` | `boat_type` (seeded with STANDARD and XL), `dock`, `berth`, `boat` |
| `V2__maintenance.sql` | `field_technician` (with its assigned `dock_id`), `ticket`, `ticket_note` |
| `V3__trips.sql` | `reservation` |
| `V4__accounts.sql` | `customer` (the columns US-16 needs) |
| `V5__reservation_end.sql` | `reservation.end_reason`, `hold_fee_cents` and `version` (US-11) |
| `V6__payments.sql` | `payment` (US-17: deposit, capture, release and charge of a trip) |
| `V7__trip.sql` | `trip` (US-13: from unlock to its end in a berth, with its price) |
| `V8__trip_reservation.sql` | `trip.reservation_id` (US-18: the reservation a trip started from, whose hold fee is added to its price) |
| `V9__hold_fee.sql` | `payment.reservation_id`, kind `HOLD_FEE` and status `PENDING` (US-19: the hold fee of a reservation that ended without a trip); `payment.trip_id` becomes nullable, and exactly one of the two is set |
| `V11__trip_overtime.sql` | `trip.max_minutes` (default 90), `warned_approaching_at`, `warned_limit_at`, and the price breakdown `unlock_cents`, `normal_minutes`, `minutes_cents`, `overtime_minutes`, `overtime_cents`, `hold_fee_cents` (US-20, BR12: the maximum a trip started with, when its end user was warned, and its price shown apart) |
| `V12__trip_overtime_checks.sql` | drops the default of `trip.max_minutes` and checks that it is more than 10, that the price breakdown is stored whole or not at all, and that it adds up to `price_cents` (BRK-65) |
| `V16__rules.sql` | `usage_rules` (one row: `max_trip_minutes`, `opens_at`, `closes_at`, `updated_at`) and `boat_type_rules` (`type_code`, `min_driver_age`), seeded with the defaults and checked against the limits of the rules of use (US-26: BR1, BR6, BR8, BR12) |
| `V17__unlock.sql` | `boat.unlock_code` (six digits, unique, printed below the QR code; existing boats get a random one), `trip.passengers` (BR4) and the index `trip_one_in_progress_per_customer` (BR3) (US-12) |
| `V18__sla_policy.sql` | `sla_policy` (`ticket_type`, `deadline_minutes`, `updated_at`), seeded with the BR18 defaults and checked against the limits of the SLA deadlines (US-28: more than 0 minutes, TOW more than 30); `ticket.type` now references it |
| `V19__reported_problem.sql` | `ticket.reported_category` and `reported_note`: the problem an end user reported when ending a trip, kept on the boat's REPAIR ticket (US-38) |
| `V20__trip_start_dock.sql` | `trip.start_dock_id`: the dock of the berth the boat left when it was unlocked, shown on the user dashboard (US-29) |
| `V21__trip_battery_alerts.sql` | `trip.low_battery_warned_at` and `operator_alerted_at`: when the end user was warned of a low battery and the operators alerted, so each is sent once per trip (US-08, BR7) |
| `V23__dock_berth_limit.sql` | `dock.berth_limit`: how many boats the client lets moor at the dock, filled with its physical berths (US-27, BR14) |

The other tables in the DBML (`telemetry_reading`, `problem_report`, `promotion`, `trip_discount`) are planned: each gets its migration with the story that first needs it. Their `Table` line in the DBML says which. `points_entry` was removed: points are out of scope (US-33 and US-34, team decision of 10 Dec 2026), because charging does not depend on the end user.

## Tables by module

The "Tables" column is the target; the ones marked (planned) do not exist yet.

| Module | Tables | Stories |
|---|---|---|
| Accounts | `customer` | US-01, US-02, US-16 |
| Fleet | `boat_type`, `dock`, `berth`, `boat` | US-03 to US-06, US-27 |
| Telemetry | `telemetry_reading` (planned) | US-07, US-08 |
| Trips | `reservation`, `trip`; `problem_report` (planned, BRK-1094) | US-09 to US-15 |
| Payments | `payment` (debt in `customer.debt_cents`) | US-16 to US-20 |
| Maintenance | `field_technician` (with its assigned `dock_id`), `ticket`, `ticket_note`, `sla_policy` | US-21 to US-25, US-28, US-39 |
| Rules | `usage_rules`, `boat_type_rules` (in code with the columns of US-26; the other columns planned) | US-26 |
| Extensions | `promotion`, `trip_discount` (planned); `points_entry` out of scope | US-35, US-36 (US-33 and US-34 out of scope) |

## Constraints the database must guard

- `boat.code` is unique (US-03); `boat.unlock_code` is unique too and is exactly six digits (US-12, V17).
- One boat per berth (BR14, BR19): a unique index on `boat.berth_id` where it is set (V13); ending a trip (US-13) and activating a boat (US-05) also check it with the dock row locked.
- `berth (dock_id, number)` is unique.
- `dock.name` is unique ignoring case (a unique index on `lower(name)`), and a dock has from 1 to 10 berths (US-04).
- A trip ends only in a free berth with `in_service = true`, at a dock with fewer boats moored than `dock.berth_limit` (BR14). The limit is checked with the dock row locked; the database only checks that it is not negative, and `Dock.setBerthLimit` that it is at most the physical berths.
- `trip.reservation_id` is unique: a reservation becomes at most one trip.
- `field_technician.dock_id` is required and unique: each technician is in charge of one dock, and a dock has at most one technician (BR17).
- `trip_discount.trip_id` is the primary key: at most one discount per trip (BR24).
- At most one active boat per customer (BR3): a partial unique index on `reservation (customer_id) WHERE status = 'ACTIVE'` (exists) and on `trip (customer_id) WHERE status = 'IN_PROGRESS'` (V17), checked together with the boat in one transaction; reserving and unlocking both lock the customer row first, so the two tables cannot be raced (US-12).
- `boat.version` is the optimistic lock that lets exactly one of many simultaneous reservations of the same boat succeed (SLO4).
- `reservation.version` lets only one of a cancel, the expiry and a fault end a reservation (US-11).

## Deviations until the owning stories

The migrations follow the code, which reached some tables before the stories that complete them. These differences from the DBML target are deliberate; the DBML marks each one `DEVIATION`.

| Where | Now | Target | Why |
|---|---|---|---|
| `reservation.customer_id` | `varchar`, the subject of the token, no FK | `uuid` referencing `customer.id` | The reservation stores who holds the boat by token subject (`customer.idp_subject`); it was not changed when the profile columns arrived (US-01). |
| `customer.email` | not unique | unique | The account is linked by `idp_subject`, never by email, so the database does not depend on emails being unique. |
| `customer.name`, `email`, `birth_date`, `created_at` of accounts that existed before V15 | placeholders: `Unknown`, `<idp_subject>@invalid`, 1990-01-01, the migration time | the values of the token | V13 had no token to copy them from, and the stored profile is not refreshed from later tokens. |
| `customer.payment_method_expiry` | the first day of the month | the month | A `date` column holds the expiry month (`YearMonthAsFirstDay`). |
| `reservation.boat_type` | present, references `boat_type.code` | not in the first ER | The reservation records the type of the boat it held. |
| `payment.trip_id` | no FK | references `trip.id` | The deposit tests hold deposits for trip ids with no `trip` row; the FK can come once unlocking (US-12) creates every trip. |
| `trip` | `customer_id` as the token subject, `boat_type`, `end_berth_id`, `price_cents` (the total), `version`, `reservation_id` (V8); `max_minutes`, the warning times and the breakdown as `unlock_cents`, `normal_minutes`, `minutes_cents`, `overtime_minutes`, `overtime_cents`, `hold_fee_cents` (V11); `passengers` (V17); no docks or `end_reason` | the DBML `trip` | US-13 needed only the end in a berth and the BR11 price, and overtime (US-20) added the maximum, the warnings and the breakdown; unlocking (US-12) added the passengers, and the trip-ending stories (US-14, US-15) add the rest. |
| `ticket.technician_id` | nullable | `not null` | A ticket stays open and unassigned while no technician has room (BR17). |
| `boat` status columns (`battery_level`, `latitude`, `longitude`, `plugged_in`) | nullable | `not null` battery and charger | A boat has no reading until the first telemetry arrives. |
| `boat.locked`, `boat.faults` | added; `faults` is `text[]` | not in the first ER | They are part of the last reading the boat keeps. Fault strings are free text; an array keeps a comma inside a fault. |
| Coordinates (`dock`, `boat`) | `double precision` | `decimal(9,6)` | The code reads and writes doubles. |
| `boat.dock_id` | plain index `boat_dock`, no FK | absent | Part of the last telemetry reading (V13): the dock the boat reports being at, stored as reported even when Barkito does not know the dock. Telemetry never reports the berth. |
| `boat.last_reading_at` | absent | in the DBML | Added with US-07. |
| `ticket.arrived_at` | absent | in the DBML | Added with US-25. |
| `ticket.reported_category`, `ticket.reported_note` | on `ticket` (V19) | the DBML planned a `problem_report` table with `ticket.problem_report_id` | US-38 only needs the report on the REPAIR ticket the technician reads; a `problem_report` table, with its own history, can come with BRK-1094 if reporting before unlocking needs it. |
| `trip.start_dock_id` | nullable (V20) | `not null` | Trips that started before V20 have no start dock; the dashboard says "Start dock not recorded" for them (US-29). |
| `ticket_note.text` | `varchar(1000)` | `varchar` | A length limit on a note. |
| `usage_rules` | `id`, `max_trip_minutes`, `opens_at`, `closes_at`, `updated_at` | also the hold, battery thresholds and maximum of open tickets | US-26 sets only the maximum trip, the hours and the minimum ages; the other values stay code constants until a story lets someone change them. |
| `sla_policy` | `ticket_type`, `deadline_minutes`, `updated_at` | also `on_site_minutes` and `clock_runs_outside_hours` | US-28 lets the client manager change only the closing deadline; the 30 min on site and the clock of towing are fixed in `SlaPolicy`. |
| `boat_type_rules` | `type_code`, `min_driver_age` | also the prices, deposit and recovery fee | The prices stay on `BoatType` until a story lets the client change them. |

## Names agreed with the class diagram

The class diagram and the code use these names, so entities, DTOs and columns match.

| Topic | Decision | Why |
|---|---|---|
| Berths in service and berth limit | `Berth.inService` (boolean on each berth) and `Dock.berthLimit` (a number on the dock) | Two separate facts. US-04: berths are in service by default, and one that failed takes no boat. US-27: the client sets how many boats the dock takes, not which berths, so raising the limit never reopens a failed berth. |
| Charger | `Boat.pluggedIn` | BR19 and BR20 say "plugged in"; `CHARGING` is already a boat state. Every berth has a charger, so the berth has no charger flag. |
| Current dock | No `currentDockId`: the dock comes from `berthId` | One source of truth; a boat on the canal has no berth. |
| Battery | `Boat.batteryLevel` | Same name as the telemetry reading. |
| Retirement | `Boat.retirementReason`: IRREPARABLE, LOST, SUNK, STOLEN | US-06: "retire a boat with a reason". |
| Reservation states | ACTIVE, CONVERTED, CANCELLED, EXPIRED | EXPIRED and CANCELLED follow BR8 and BR9; CONVERTED marks the reservation that became a trip. |
| Trip | `status` IN_PROGRESS, ENDED and `endReason` AT_DOCK, ABANDONED, EMPTY_BATTERY, FAULT | The reason drives the charges: BR15 recovery fee, BR16 no towing fee. |
| Payment kinds | DEPOSIT, CAPTURE, RELEASE, CHARGE, HOLD_FEE, RECOVERY_FEE | One row per movement of BR8, BR13 and BR15. CHARGE is the off-session charge of what exceeds the deposit (BR2); only a failed CHARGE becomes debt. |
| Ticket states | OPEN, CLOSED; notes in `TicketNote` | US-22 keeps a ticket open with notes; TOW arrival is `arrivedAt` (US-25). |
| Field Technician | `name`, `idpSubject` | Email and login come from the identity provider; no phone, because no use case needs it and the platform keeps as little personal data as possible. |
| Per-type prices and age | `BoatTypeRules` in the Rules module | Section 4.3: the operator's prices and the municipality's minimum age are rule parameters. `BoatType` keeps the capacity. |
| Saved card | `Customer.gatewayCustomerId`, `Customer.paymentMethodId` and `Customer.paymentMethodExpiry` only | US-16: card details go from the browser to Stripe. A payment method can be charged off-session (US-17, US-19) only when it is attached to a Stripe customer, so the customer id is kept too. Brand and last 4 digits are read from Stripe when shown; the expiry is copied when the card is saved, so that BR2 needs no call to Stripe. |
| Discounts and points | `TripDiscount` in the Extensions module; `PointsEntry` out of scope | Extensions stay out of the MVP tables. |

