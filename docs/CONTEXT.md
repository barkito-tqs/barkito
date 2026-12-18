# Barkito

Shared electric boats on city canals: an operator runs the fleet on behalf of an institutional client, and end users book and ride the boats between docks. This file is the glossary: use these words in code, tests, UI text, commits and stories. The rules attached to each term (limits, prices, deadlines) are in [`business-rules.md`](business-rules.md).

## People and roles

**End user**:
A person with an account who finds, reserves, unlocks and rides boats.
_Avoid_: Customer, rider, renter, client

**Operator**:
The company that runs the fleet, and the role of its staff in Barkito.
_Avoid_: Admin, fleet manager

**Field Technician**:
Operator staff in charge of one dock, who also help at the nearby docks that have no technician. Role name: `TECHNICIAN`.
_Avoid_: Mechanic, maintenance user

**Client**:
The institution (the municipality) that contracts the service and sets the rules of use.
_Avoid_: Customer, tenant

**Client manager**:
The client's staff who set the rules of use and follow the KPIs.
_Avoid_: Municipality user, city admin

**Admin**:
The role that administers the platform itself, not the fleet.

## Fleet

**Fleet**:
Every boat the operator runs.

**Boat**:
A small electric boat of the fleet.
_Avoid_: Vessel, vehicle, bike

**Boat code**:
The code painted on the hull that identifies a boat.
_Avoid_: Boat id, plate, name

**Unlock code**:
Six digits printed under a boat's QR code, which holds the same digits, that an end user scans or types to unlock it. It is not the boat code: the boat is still addressed by its boat code once unlocked. Only the operator sees it in the app.
_Avoid_: QR id, PIN

**Boat type**:
The class of a boat, `STANDARD` or `XL`. Capacity, minimum age and prices depend on it.
_Avoid_: Model, size, category

**Dock**:
A hub on the canal where trips start and end. It has a name, a location and berths.
_Avoid_: Station, hub, marina, port

**Home dock**:
The dock a boat is registered to.

**Berth**:
A numbered place at a dock where one boat moors and charges. Every berth has a charger. Telemetry does not report it: the end user chooses it when a trip ends, and the operator when a boat is activated.
_Avoid_: Slot, spot, mooring, bay

**Berth in service**:
A berth that works and can take a boat. One out of service has failed and takes none, whatever the dock's berth limit.
_Avoid_: Active berth, enabled berth

**Berth limit**:
The number of boats the client lets moor at a dock, from 0 (closed) to its physical berths. It closes no berth in particular. At the limit the dock is full, and boats already moored above it stay until they leave.
_Avoid_: Berths in service (that is the state of each berth), capacity

**Free berth**:
A berth in service with no boat moored in it, at a dock below its berth limit. A dock has no more free berths than its limit leaves.

**Plugged in**:
A moored boat connected to its berth's charger.
_Avoid_: Charging (that is a boat state)

## Boat state and telemetry

**Boat state**:
Where a boat is in its lifecycle: `INACTIVE`, `CHARGING`, `AVAILABLE`, `RESERVED`, `IN_USE`, `CHARGE_REQUIRED`, `REPAIR_REQUIRED`, `TOW_REQUIRED`, `RETURN_REQUIRED`, `RETIRED`. Barkito decides it.
_Avoid_: Status (that is the telemetry reading)

**Telemetry reading**:
What a boat reports about itself: battery level, the dock it is at, position, locked, plugged in, faults. The latest reading of a boat is its **boat status**. A boat is plugged in when it is locked at a dock.
_Avoid_: Event, ping, heartbeat

**Battery level**:
The charge of a boat's battery, in percent.
_Avoid_: Charge, autonomy, battery

**Fault**:
A problem the boat reports in a telemetry reading.
_Avoid_: Error, alarm

**Bookable**:
A boat that end users can see and reserve or unlock.
_Avoid_: Free, ready

**Activate / deactivate**:
The operator puts an inactive boat into service, or takes it out of service.
_Avoid_: Enable, disable

**Retire**:
To take a boat out of the fleet for good, with a reason.
_Avoid_: Delete, remove, decommission

## Reservations and trips

**Reservation**:
An end user holds a bookable boat for a short time before unlocking it.
_Avoid_: Booking, hold

**Hold fee**:
What the end user pays for the started minutes a reservation held the boat, at least one and at most fifteen.
_Avoid_: Reservation fee, cancellation fee

**End reason**:
Why a reservation ended without becoming a trip: `CANCELLED_BY_USER`, `EXPIRED` or `BOAT_FAULT`.

**Unlock**:
An end user opens a boat with its unlock code, which starts a trip.
_Avoid_: Start, check-out, rent

**Trip**:
The use of a boat from unlock to its end.
_Avoid_: Ride, rental, journey, session

**Passengers**:
The number of people on board for a trip, limited by the boat type.

**Stationary**:
A boat whose telemetry readings stay within 10 m of where it stopped. A trip's boat becomes stationary at the first reading at that point, and stops being so when a reading is more than 10 m away.
_Avoid_: Idle, parked, stopped

**Abandoned boat**:
A boat left stationary during a trip, which ends the trip.

**Immobilised boat**:
A boat whose battery reaches 0 % or that reports a fault outside a dock during a trip; the trip ends at that moment and the boat waits for a tow.
_Avoid_: Stranded boat, broken-down boat

**Overtime**:
The minutes of a trip beyond the maximum trip duration.

**Overtime warning**:
The notice sent to an end user 10 minutes before the maximum trip duration and when it is reached.

**Problem report**:
What an end user reports about a boat when they end a trip: a category (engine, hull, battery or other) and an optional note. It sends the boat to repair and is shown on its REPAIR ticket to the Field Technician.
_Avoid_: Complaint, issue

## Payments

**Payment method**:
The card an end user saves in their account. It is valid until the end of its expiry month (BR2).
_Avoid_: Wallet, card on file

**Trip price**:
What an end user pays for a trip: the unlock fee, every started minute (at least one) and, when the trip started from a reservation, its hold fee.
_Avoid_: Fare, trip cost

**Unlock fee**:
The fixed part of a trip's price.
_Avoid_: Base fee, start fee

**Recovery fee**:
What an abandoned boat's trip pays when it ends outside a dock (BR15): Standard 20 €, XL 40 €. It is added to the trip price and taken from the deposit.
_Avoid_: Towing fee, salvage fee

**Deposit**:
An amount authorised on the end user's card at unlock and settled when the trip ends.
_Avoid_: Pre-authorisation, caution, guarantee

**Debt**:
What an end user owes when a charge was not covered.
_Avoid_: Balance, arrears

## Maintenance

**Ticket**:
Work for a Field Technician on one boat, of type `CHARGE`, `REPAIR`, `TOW` or `RETURN`.
_Avoid_: Task, job, work order, issue

**SLA deadline**:
The time by which a ticket must be closed, set per ticket type.
_Avoid_: Due date, timeout

**Overdue**:
A ticket that missed its SLA deadline. It stays overdue after it is closed, and the operator is alerted once.
_Avoid_: Late, expired, breached ticket

**Operator alert**:
A message pushed live to the operators signed in to the web UI, such as an overdue ticket.
_Avoid_: Notification, alarm

**Assigned dock**:
The one dock a Field Technician is in charge of. A dock has at most one technician; a dock with none gets help from the technician of the nearest dock that has one.
_Avoid_: Covered docks, home dock (that is a boat's dock)

## Client backoffice

**Rules of use**:
The parameters the client sets for the service: maximum trip duration, operating hours, minimum age per boat type.
_Avoid_: Settings, config, policy

**Operating hours**:
The daily period in which boats can be reserved and unlocked.

**KPI**:
A business or technical indicator the client manager follows.

**Boat in service**:
A boat the operator has not taken out of service: in any state but `INACTIVE` and `RETIRED`.
_Avoid_: Active boat, working boat

**Utilisation**:
The KPI of how much the fleet is used: the time the boats in service spent on trips within the operating hours, over all the operating hours of those boats. The fleet is the current one: the past trips of a boat no longer in service do not count.
_Avoid_: Occupancy, usage rate

**Availability**:
The KPI of the service against the SLA: the share of the tickets whose SLA deadline fell in the period that were closed by it. An overdue ticket still open counts as missed.
_Avoid_: Uptime (and it is not the number of bookable boats)

**Trips per day**:
The KPI of demand. A trip counts on the day it starts.

**Time to repair**:
The KPI of how long repairs take: the average time from opening to closing the `REPAIR` tickets closed in the period, in operating hours. A ticket closed because its boat was retired counts.
_Avoid_: MTTR, downtime

**Technical metric**:
A KPI of how the platform runs, read from the metrics store over the last hour, 24 hours or 7 days: API latency (p95), API error rate (server errors over all requests) and telemetry lag (p95). The ones an SLO bounds are met only when strictly under the bound.
_Avoid_: Monitoring data, stats

## Extensions (after the MVP)

**Points**:
What an end user would earn by plugging the boat in and exchange for rewards. Out of scope (US-33, US-34): charging does not depend on the end user.
_Avoid_: Credits, coins

**Promotion**:
A discount for new end users or a seasonal campaign.
_Avoid_: Coupon, voucher
