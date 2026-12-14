# Load tests (k6)

Practice T5 of the QA Manual: load tests on the critical flows, with the SLOs of the Product Specification (4.2) as thresholds. A script **fails when a threshold is broken**: k6 exits with code 99 and the workflow turns red.

Each type of load test asks a different question:

| Type | Question | Script |
|------|----------|--------|
| Smoke | Do the system and the scripts work at all? | `smoke.js` |
| Load | Is it fast on a busy normal day? (the SLOs) | `slo1-find-boats.js`, `slo2-trip-loop.js` |
| Concurrency | When many want the same thing at the same instant, is the data right? | `slo4-same-boat.js` |
| Stress | At three times that load, does it slow down without breaking? | `stress.js` |
| Spike | Does it take a sudden crowd and recover once it has gone? | `spike.js` |
| Soak | After a long time at the normal load, is it still as fast? (memory or connections that leak) | `soak.js` |

A breakpoint test (raising the load until it fails) is left out: it has no threshold to pass or fail, only a number to read.

### The SLOs

| Script | SLO | Load | Thresholds |
|--------|-----|------|------------|
| [`slo1-find-boats.js`](../../load-tests/slo1-find-boats.js) | SLO1, finding boats is fast | 100 users, each reading the available boats of a dock every second, for 2 min | p95 of `GET /api/v1/docks/{id}/boats` < 300 ms; errors < 1 % |
| [`slo2-trip-loop.js`](../../load-tests/slo2-trip-loop.js) | SLO2, the trip loop is fast | 50 users, each reserving a boat, unlocking it with its code and ending the trip, again and again with 1–3 s between trips, for 2 min | p95 < 500 ms for each step (reserve, unlock, end trip); errors < 1 %; at least one trip completed and under 25 % of reservations refused because another user took the boat |
| [`slo4-same-boat.js`](../../load-tests/slo4-same-boat.js) | SLO4, a boat is never reserved twice | 50 users reserving the same boat at the same instant | exactly 1 reservation succeeds and 49 are refused with 409 |

### The other types

The SLOs say nothing about these loads, so their thresholds are ours: the system may be slower than the SLOs under stress, but it must not break.

| Script | Load | Thresholds |
|--------|------|------------|
| [`smoke.js`](../../load-tests/smoke.js) | 1 user reads the boats of every dock and makes one trip | every check passes, exactly 1 trip completed, no error |
| [`stress.js`](../../load-tests/stress.js) | 300 users finding boats and 150 on the trip loop, three times the SLOs, reached in 2 min, held 3 min (`DURATION`; 2 min in the nightly run), then down | at the peak: errors < 1 % and p95 < 1 s for finding boats and for each trip step (twice the SLO2 target); errors of the trip steps < 1 % over the whole run; at least one trip completed |
| [`spike.js`](../../load-tests/spike.js) | 10 users finding boats, then 300 within 10 s for 1 min, then back to 10 for 1 min | errors < 1 % throughout; once the crowd has gone, p95 < 300 ms again (SLO1) |
| [`soak.js`](../../load-tests/soak.js) | the SLO2 load (50 users on the trip loop) for 30 min (`SOAK_DURATION`) | the SLO2 thresholds, to the end |

The trip loop is shared by SLO2, smoke, stress and soak ([`lib/trip.js`](../../load-tests/lib/trip.js)).

SLO3 (telemetry lag) is not here: the backend measures it itself (`barkito.telemetry.lag`) with the simulator in load mode (see the README).

## Where they run, and why not on the deployment

The Product Specification says the SLOs are checked on the deployment environment. These tests run instead against the **whole system started with Compose**, for two reasons:

- **Signing in 100 users.** The deployment trusts only its Keycloak, which does not let a script exchange a password for a token. The Compose stack runs the backend's `dev` profile, which also trusts **dev tokens**: tokens signed with the dev secret committed in `application-dev.properties`, the same ones `DevTokens` signs in the backend tests. k6 signs one per user ([`lib/tokens.js`](../../load-tests/lib/tokens.js)), so every run has end users of its own (`k6-<run>-<n>`) with no history (BR2, BR9).
- **Payments.** With no Stripe key the backend uses its FAKE payment gateway, which stands in for the Stripe mock the specification asks for, so SLO2 measures Barkito and not Stripe's rate limits.

The backend runs with **MQTT off** (`BARKITO_MQTT_ENABLED=false`). The boats then stay at their dock and every lock and unlock succeeds, so a trip can end at once in the berth its boat has just freed. With the telemetry simulator a boat sails to another dock for 10–20 minutes. SLO2 measures Barkito's answers, not the boats.

## What counts as an error

With 18 boats for 50 users, two users sometimes pick the same boat, or the same free berth when ending a trip. The 409 they get is the right answer (it is what SLO4 checks), so it is an expected status for reserve and end trip, and the user picks another boat or berth. So is "no trip in progress" (404) when a user checks before a new trip. Every other status (5xx, 401, 422, …) counts towards the 1 % error rate of SLO2.

The scripts prepare their data through the same API, tagged `step: setup` so the thresholds never count it:

- the client manager opens the service all day, 00:00–23:59 (BR6 reads the real clock), once the rest of the setup has worked, and the rules are put back at the end (a run stopped halfway, Ctrl+C, can leave them open: restore them in the client backoffice, or use a throwaway stack as below);
- each end user saves the FAKE test card;
- the operator's boat list gives each boat's unlock code;
- SLO4 cancels the winning reservation at the end;
- the scripts with the trip loop end every trip left in progress and cancel every reservation left behind at the end, since k6 stops virtual users halfway through an iteration when a scenario ramps down; so the next script finds the whole fleet.

## Run them locally

1. Start the system with MQTT off. To keep your own data, use a project of its own (it has its own database volume):

   ```bash
   docker compose down
   BARKITO_MQTT_ENABLED=false docker compose -p barkito-k6 up -d --build --wait
   ```

2. Run a script with the pinned k6 image (Docker only, no k6 to install). The summary is kept in `load-tests/results/`:

   ```bash
   ./load-tests/run.sh smoke
   ./load-tests/run.sh slo1-find-boats
   ./load-tests/run.sh slo2-trip-loop
   ./load-tests/run.sh slo4-same-boat
   ./load-tests/run.sh stress
   ./load-tests/run.sh spike
   ./load-tests/run.sh soak
   ```

   `DURATION=30s` gives a shorter run of SLO1 and SLO2 and a shorter peak of the stress test; `SOAK_DURATION=5m` a shorter soak; `BASE_URL` points at another backend (default `http://localhost:8080`).

3. Stop it and delete its data: `docker compose -p barkito-k6 down -v`, then `docker compose up -d` for your usual stack.

## In GitHub Actions

The workflow [Load tests](../../.github/workflows/load-tests.yml) starts a clean Compose stack and runs the smoke test first: when one user cannot make one trip, it runs nothing else. Then it runs SLO1, SLO2, SLO4, the stress and the spike tests, each one even when an earlier one failed, and the soak test only when asked. It runs:

- **every night at 03:00 UTC on `develop`** (about 25 minutes, without the soak);
- **by hand**: *Actions → Load tests → Run workflow*, with the duration of SLO1, SLO2 and the stress peak, and a box to add the soak test (30 more minutes).

It fails when a threshold fails, and keeps the k6 summaries (and the logs of the system on a failure) as the artifact `load-test-results` for 30 days. It does not run on pull requests: it takes too long, and GitHub's runners vary too much for latency gates on every change.
