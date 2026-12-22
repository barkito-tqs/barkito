# End-to-end tests (Playwright)

Practice T4 of the QA Manual: end-to-end UI tests **for the main use cases only**. They drive the web UI in Chromium against the whole system (web UI, backend, PostgreSQL, Keycloak, Mosquitto and the fleet telemetry simulator), so they check what the API tests (REST Assured, Cucumber) and the component tests (Vitest) cannot: that the screens, the API, the boat commands and the telemetry work together.

The tests live in [`frontend/e2e/`](../../frontend/e2e/); [`playwright.config.ts`](../../frontend/playwright.config.ts) sets them up.

| Test | Tag | Flow |
|------|-----|------|
| [`core-flow.spec.ts`](../../frontend/e2e/core-flow.spec.ts) | `@critical` | A new end user adds the test card, reserves a STANDARD boat, unlocks it by typing its unlock code, and ends the trip in a free berth of the dock the boat sailed to; the receipt shows the unlock fee, the minutes and the hold fee, and a total that adds up (US-10, US-12, US-13; BR8, BR11, BR14). |
| [`maintenance.spec.ts`](../../frontend/e2e/maintenance.spec.ts) | `@extended` | An end user ends a trip reporting a problem with the engine, so the boat needs a repair and a REPAIR ticket opens, assigned by itself; the operator gives the ticket to the other Field Technician, who sees the user's note and closes the ticket; the boat is in service again (US-38, US-21, US-23, US-22; BR20). |
| [`rules-of-use.spec.ts`](../../frontend/e2e/rules-of-use.spec.ts) | `@extended` | The client manager changes the maximum trip duration in the client backoffice; an end user who then starts a trip sees overtime start at the new maximum (US-26; BR12). The rules are put back after. |

## Run them locally

1. Start the system with the simulator in its E2E mode ([`simulator/e2e.yml`](../../simulator/e2e.yml): the boats report every second and sail between two docks in 13–36 s instead of 10–20 minutes). To keep your own data, use a project of its own: it has its own database volume.

   ```bash
   docker compose down
   SIMULATOR_SCENARIO_FILE=file:/config/e2e.yml docker compose -p barkito-e2e up -d --build --wait
   ```

2. Run the tests from `frontend/` (the first time, `npx playwright install chromium`):

   ```bash
   npm run test:e2e
   ```

   `npm run test:e2e -- --grep @critical` runs only the critical test, as a PR to `develop` does. `npx playwright test --headed` shows the browser; `npx playwright show-trace test-results/<test>/trace.zip` replays a failed test step by step.

   Each run leaves its boat at another dock. After many runs on the same stack a dock can fill up, and a boat that sails to a full dock cannot end its trip there (BR14): start the stack clean again. The same holds after a run you stop halfway (Ctrl+C): the rules of use can stay open all day.

3. Stop it and delete its data: `docker compose -p barkito-e2e down -v`, then `docker compose up -d` for your usual stack.

`E2E_BASE_URL` points the tests at another web UI (default `http://localhost:3000`); `BARKITO_STAFF_PASSWORD` is the staff password, if not the dev one.

## In CI

The workflow [E2E tests](../../.github/workflows/e2e.yml) runs them less often than the other tests (BRK-3337, [what runs when](development-workflow.md#what-runs-when)):

- **every PR to `develop`** runs the `@critical` test, unless the PR changes only documentation (Markdown files and `docs/`): a person can still reserve, unlock and end a trip. When the check of the PR's files fails, the tests run anyway;
- **the release PR to `main`** always runs every test, `@critical` and `@extended`, and a failure blocks the merge (a required check on `main`);
- **by hand**: *Actions → E2E tests → Run workflow* runs every test on the branch chosen.

It starts the system clean with Compose in the E2E mode and runs the tests. On CI a failed test runs once more (`retries: 1`): when it passes then, the run is green, the HTML report marks the test as *flaky* and the run shows a warning on the PR, so look at it. A retry can double the time of that test. The report, the traces, screenshots and videos of failed tries, and on a failure the logs of the system, are kept as the artifact `e2e-results` (14 days).

## How a test is written

- **Each test leaves no trace another test depends on.** It registers a new end user in Keycloak (no trips, no debt, no card) and picks any bookable boat, never a fixed one. What it changes for everyone, it puts back: every test opens the service all day (BR6 reads the real clock) through `PUT /api/v1/rules-of-use` as the client manager, and restores the rules after, including what the test itself changed (`support/rules.ts`). The tests therefore run in any order, one at a time (`workers: 1`, since they share the fleet). A boat ends at another dock; nothing depends on where.
- **Sign in as a person.** `barkito-web` only signs in through the Keycloak page. End users register there ([`support/endUser.ts`](../../frontend/e2e/support/endUser.ts)); staff users sign in there with the realm's dev accounts, each role in a browser context of its own. The steps of a trip are shared in [`support/trip.ts`](../../frontend/e2e/support/trip.ts). For what a person would not do in the UI, such as reading the unlock code printed on a boat's label, [`support/staff.ts`](../../frontend/e2e/support/staff.ts) signs a staff user in and calls the REST API with the token the app sends.
- **Wait for what the user sees, not for time.** No fixed sleeps: wait for the text or the control (for example, that the boat left the dock, then that its new dock's berths can be chosen).
- **Check exactly what is fixed, loosely what is not.** The unlock and hold fees are checked to the cent; the minutes depend on how long the boat took, so the test checks that the line is there and that the total is the sum of the lines.
- **Every seeded dock starts with a free berth** (`DevSeedsLeaveAFreeBerthTest`), since the simulator sails an unlocked boat to any other dock and a trip ends only in a free berth (BR14).

## When to add one

Add an E2E test only for a **main use case** of a role, a flow a person goes through from start to end that crosses the UI, the API and the boats (T4). Everything else belongs lower in the pyramid: a business rule in a unit test, an endpoint in an integration test (REST Assured), an acceptance criterion in a Cucumber scenario, a screen's states in a Vitest component test. One flow per test, from the user's first screen to the outcome they see.

Tag a new test `@critical` only if a broken flow would stop the service for most people (today, the trip of an end user); otherwise `@extended`. Every `@critical` test adds minutes to every PR.

Out of scope: browsers other than Chromium, and visual regression (comparing screenshots).
