# Development workflow and quality gates

Source of truth for QA Manual sections **3.3 Static analysis and quality gates** and **4.1 Development workflow**. Practices referenced: PM3, T1–T5, Q1–Q4, D1, D2, D4, AI3.

Stack: Java 21, Spring Boot (stable), Maven, GitHub Actions, SonarQube, JaCoCo, Testcontainers.

---

## 4.1 Development workflow

### Branching model

| Branch | Purpose | Rules |
|--------|---------|-------|
| `main` | Stable, deployable releases | Protected. Updated only by a PR from `develop` at the end of an iteration, and only if stable. |
| `develop` | Integration branch of the current iteration | Protected. Updated only by PRs from feature/fix/docs branches. |
| `feature/BRK-<n>-<slug>` | One branch per user story | Created from `develop`. Short-lived. |
| `fix/BRK-<n>-<slug>` | Bug fixes | Created from `develop`. Short-lived. |
| `docs/BRK-<n>-<slug>` | Changes to documentation only | Created from `develop`. Short-lived. CI refuses files other than Markdown, `docs/` and `.github/`. |

Example: `feature/BRK-12-dock-availability`.

- `BRK-<n>` is the Jira key of the story (PM3). It is **mandatory** in the branch name and in the PR title; CI validates both.
- It is recommended, but not mandatory, in commit messages on the branch (e.g. `BRK-12 add dock availability endpoint`), because squash merge discards them.

### Merge policy

A pull request is merged only when **all** of the following hold:

1. At least one **human** member other than the author has approved it (Q4). An approval by an AI agent does not count (AI3).
2. CI is green, including the quality gate (see 3.3).
3. There are no merge conflicts.

Merge types:

- feature/fix/docs → `develop`: **squash merge**; the branch is deleted afterwards. The squash commit message is the PR title, so it carries the Jira key.
- `develop` → `main`: **merge commit** (no squash), so that `develop` does not diverge from `main` after each release.

Nobody pushes directly to `main` or `develop`, administrators included (D1).

Because `main` is updated once per iteration, continuous delivery (D4) deploys once per iteration (weekly).

### Continuous delivery (D4)

- **Trigger:** on a push to `main`, that is on every merge from `develop`, the last job of [CI](../../.github/workflows/ci.yml) runs the reusable [Deploy workflow](../../.github/workflows/deploy.yml) once the build and the tests pass, so it deploys the commit CI tested. On `main` a newer push waits for the running CI instead of cancelling it. The Deploy workflow can also be run by hand on `main`; it then deploys only if the build and the tests passed on a push of that commit.
- **Environment:** the university VM `deti-tqs-03.ua.pt`, reachable only from the university network. The job runs on a self-hosted runner on the VM (labels `self-hosted`, `barkito-vm`; installed in `/opt/barkito/actions-runner` as a systemd service), which builds the images with `docker-compose.yml` plus `docker-compose.deploy.yml` and restarts the system with [`.github/scripts/deploy.sh`](../../.github/scripts/deploy.sh). The deploy succeeds only if every container is healthy and the API answers through the web UI with the seeded docks.
- **Rollback:** before building, `deploy.sh` tags the images that are running as `:previous`. If the build, the health checks or the smoke test fail, it puts those images back and restarts the system, so the VM keeps serving the last good version and the workflow fails. The database is not rolled back: migrations the failed version applied stay applied, so migrations must stay backward compatible (additive).
- **Representative data:** the backend runs the `demo` profile, which seeds the docks, boats and Field Technicians of the `dev` profile into PostgreSQL (once per database), uses Stripe test mode, and trusts the tokens of the deployment's Keycloak alone (the `barkito-dev` issuer is not defined outside the `dev` profile).
- **Secrets:** stored in the GitHub environment `deployment` (`POSTGRES_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `BARKITO_STAFF_PASSWORD`, `STRIPE_SECRET_KEY`, `VITE_STRIPE_PUBLISHABLE_KEY`; settings such as `BARKITO_PUBLIC_URL` are listed in [`deploy.env.example`](../../deploy.env.example)), never in the repository. The workflow writes them to a temporary env file outside the workspace and removes it afterwards.
- **Sign-in:** people sign in to the web UI through the deployment's Keycloak, over HTTPS with a self-signed certificate (see the README). The test users of the realm are recreated by every deploy, the staff ones with the password of the secret `BARKITO_STAFF_PASSWORD`; the accounts people register are not kept (BRK-1299).

### Definition of Done (per story)

Always:

- [ ] Acceptance criteria are met.
- [ ] Unit tests cover the new business logic.
- [ ] Coverage on new code is at least 80%.
- [ ] CI and the quality gate are green.
- [ ] The PR is approved by another member.
- [ ] The story is linked to its tests in Xray (PM5): each Gherkin scenario carries the key of its Cucumber Test (`@BRK-n`), and each unit or integration test that covers the story carries `@Requirement("BRK-n")`, on the class when the whole class covers that story.
- [ ] Documentation and API docs are updated, if applicable.

Depending on the story:

- Touches API or persistence → integration tests (Testcontainers), run separately from unit tests (T3).
- Core story → acceptance criteria as Gherkin scenarios automated with Cucumber (T1); end-to-end UI tests only for the main use cases (T4, [E2E tests](e2e-tests.md)).
- Load tests (k6, T5) run on the release PR to `main` ([load tests](load-tests.md)) and are **not** part of the per-story DoD (see [What runs when](#what-runs-when)).

### Review process

Reviewers use the checklist in [`CONTRIBUTING.md`](../../CONTRIBUTING.md). AI-assisted review findings are recorded in the PR as accepted or rejected (AI3).

### Calling the API locally

The `dev` profile is the default, so a backend started with `cd backend && ./mvnw spring-boot:run` runs without Keycloak and accepts tokens of the `barkito-dev` issuer. `./mvnw` needs JDK 21.

The endpoints require a JWT. To get one for manual testing:

1. **A real token from Keycloak (works with the Compose stack).** Start the stack (`docker compose up -d`), open <http://localhost:3000>, sign in as a test user of [`keycloak/barkito-realm.json`](../../keycloak/barkito-realm.json) (password `barkito-<username>` for the end users, `barkito-staff` for the staff users, for example `operator` / `barkito-staff`), and copy the access token from the browser's devtools (*Network*, any `/api` request, the `Authorization` header without `Bearer`). It expires after a few minutes; sign in again or reload for a new one.
2. **A dev token (backend in the `dev` profile only).** Direct access grants are off in Keycloak, so a password cannot be exchanged for a token with `curl`. The `dev` profile instead trusts HS256 tokens signed with `barkito.dev.jwt-secret` (`application-dev.properties`): any HS256 JWT with `iss` `barkito-dev`, a `sub`, an `exp` and `realm_access.roles` (for example `["OPERATOR"]`) signed with that secret is accepted. For an end-user endpoint the token also needs the claims `name`, `email` and `birthdate` (`yyyy-MM-dd`), or the request is refused with 403. No such token is committed; the tests sign them in `DevTokens` (`backend/src/test/java/pt/ua/tqs/barkito/bdd/`), which is a good model.

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/boats
```

- In Swagger UI (`/swagger-ui.html`), click *Authorize* and paste the token value, without `Bearer`.
- Use the token of one role to check that a request is refused with 403 for the other roles.
- Deployed environments must never use the `dev` profile: the deployment environment sets `SPRING_PROFILES_ACTIVE=demo` in `docker-compose.deploy.yml`. With any other profile the `barkito-dev` issuer does not exist, so dev tokens are refused with 401.

---

## 3.3 Static analysis and quality gates

### Tooling

- **SonarQube** for static analysis and dashboard (Q1).
- **JaCoCo** for code coverage, reported to Sonar (Q1).
- **OWASP Dependency-Check** (Maven plugin) whenever the dependencies change and on every release, plus **Dependabot** update PRs (Q3).
- **Trivy** on the backend and web UI images (Q6).

### Quality gate on new code (Q2)

The gate blocks the merge when it fails.

| Metric (new code) | Threshold | Justification |
|-------------------|-----------|---------------|
| Coverage | ≥ 80% | Default of the Sonar way quality gate. |
| Duplicated lines | ≤ 3% | Default of the Sonar way quality gate. |
| Reliability rating | A (no new bugs) | Default of the Sonar way quality gate. |
| Security rating | A (no new vulnerabilities) | Default of the Sonar way quality gate. |
| Security Hotspots reviewed | 100% | Default of the Sonar way quality gate. |

The values are industry defaults, not derived from Barkito data. They were **reviewed after iteration 2** against the real measurements and kept unchanged.

### Dependency vulnerabilities (Q3)

| Tool | Role |
|------|------|
| OWASP Dependency-Check | [Dependency check](../../.github/workflows/dependency-check.yml) runs whenever its result can change (see [when the scans run](#when-the-scans-run)). Fails for any vulnerability with CVSS ≥ 9.0 (Critical band of the CVSS standard). Needs an NVD API key stored as a GitHub secret. |
| Dependabot | Opens weekly update PRs for the Maven and npm dependencies, the GitHub Actions and the base images of the Dockerfiles. Helper only; not a gate. |

The CVSS threshold was also reviewed after iteration 2 and kept at 9.0 (High, 7.0, is the stricter alternative).

### Container images (Q6)

[Image scan](../../.github/workflows/image-scan.yml) builds the two images Barkito ships, the backend and the web UI, and scans each with [Trivy](https://trivy.dev) for known vulnerabilities in its OS packages and libraries. It runs whenever its result can change (see [when the scans run](#when-the-scans-run)).

- Every HIGH and CRITICAL vulnerability that has a fix is listed in the run's summary and in the artifacts `trivy-backend` and `trivy-web` (table and JSON).
- The scan fails on a CRITICAL vulnerability that has a fix, the same band as Dependency-Check. Vulnerabilities with no fix yet are left out: nothing can be done about them until the base image is updated.
- Like Dependency-Check, it is not a required check: it reports on the pull request, and a failure is fixed in the sprint in which it is found, usually by updating the base image.
- Trivy runs from its own image (`aquasec/trivy`, pinned), not through a third-party action. It reads each image from a tar file saved by `docker save`, so it needs no access to the Docker socket.

### When the scans run

Dependency-Check and Trivy run only when their result can change, not on every build:

| When | Dependency-Check | Trivy |
|------|------------------|-------|
| Pull request to `develop` or `main` | if it changes `backend/pom.xml`, the suppressions or the workflow | if it changes a Dockerfile, `backend/pom.xml`, `frontend/package*.json` or the workflow |
| Merge to `main` (release) | always | always |
| Every Monday | always | always |
| By hand (*Run workflow*) | yes | yes |

- **Every change is scanned before it is merged.** Dependencies and images change only through a pull request, and that pull request runs the scan.
- **A merge to `develop` is not scanned again.** Its pull request already was, and a change that does not touch the dependencies or the images gives the same result as the last scan.
- **New CVEs in unchanged dependencies and images** are caught by the Monday run.
- **Every release is scanned** on the merge to `main`, with the vulnerability database of that day.
- **They must never be required checks.** On a pull request that skips them, a required check would stay pending and block the merge.

### Continuous integration (D2)

[CI](../../.github/workflows/ci.yml) runs on every push and every pull request targeting `develop` or `main`:

1. Build (Maven, Java 21) and the Spotless format check.
2. Unit tests.
3. Integration and acceptance tests (Testcontainers, Cucumber), run separately from the unit tests.
4. JaCoCo coverage report.
5. Sonar analysis and quality gate.
6. Web UI: Vitest, ESLint, Prettier, type-check and build.

The E2E and load tests and the dependency and image scans are not part of CI: they have workflows of their own and run less often (next section and [when the scans run](#when-the-scans-run)).

The author is notified of failures through GitHub's notifications, and the README shows a build status badge.

### What runs when

Not every test runs on every change (BRK-3337). The fast checks run on every PR to `develop`; the slow ones run on the release PR to `main`, where their failure blocks the release before it reaches the deployment, and on demand.

| Checks | PR to `develop` | Release PR `develop` → `main` | By hand (*Run workflow*) |
|--------|-----------------|-------------------------------|--------------------------|
| [CI](../../.github/workflows/ci.yml): backend build, unit, integration and Cucumber tests, coverage, Sonar quality gate; web UI tests, lint and build | yes | yes | — |
| [PR checks](../../.github/workflows/pr-checks.yml): Jira key, one `ai:*` label | yes | Jira key skipped | — |
| [Dependency check](../../.github/workflows/dependency-check.yml): OWASP Dependency-Check on the backend (also on the merge to `main` and every Monday) | only if the dependencies change | only if the dependencies change | yes |
| [Image scan](../../.github/workflows/image-scan.yml): Trivy on the backend and web UI images (also on the merge to `main` and every Monday) | only if a Dockerfile or the dependencies change | only if a Dockerfile or the dependencies change | yes |
| [E2E tests](../../.github/workflows/e2e.yml), `@critical`: the core flow of the end user | yes, unless the PR changes only documentation (Markdown files, `docs/`) | yes, always | yes |
| E2E tests, `@extended`: maintenance, rules of use | no | yes | yes |
| [Load tests](../../.github/workflows/load-tests.yml): smoke, SLO1, SLO2, SLO4, stress, spike | no | yes, on the university VM (only a PR from `develop`) | yes, on `develop` or `main` |
| Load tests: soak (30 min) | no | no | yes, with the box "soak" |

Why this split:

- **Fast feedback on every change.** Unit, integration and acceptance tests take a few minutes and catch most defects; the critical E2E test checks that a person can still make a trip. They gate every merge into `develop`.
- **The slow tests gate the release.** The other E2E tests and the load tests take about 30 minutes; they run once per release, on the PR that would deploy. `develop` moves to `main` once per iteration, so they still run at least once per iteration.
- **Load tests on the VM.** GitHub-hosted runners are shared machines whose speed varies from run to run, so a latency threshold there measures luck. The self-hosted runner of the university VM is always the same machine, and it spends none of GitHub's runner minutes. The load tests start a stack of their own there (project `barkito-k6`, no published port, removed at the end), never the deployment.
- **A failed E2E test runs once more on CI** (`retries: 1`): one that passes then does not fail the PR, but it is marked *flaky* in the HTML report (artifact `e2e-results`) and as a warning on the run.

### Repository settings to apply (DevOps)

- Protect `main` and `develop`: require PR, 1 approval, status checks (CI + quality gate), no direct push, including administrators.
- On `main`, also require the checks **E2E tests**, **Load tests** and **Release PR from develop** (BRK-3337), so a failed E2E or load test blocks the release, and only `develop` can open a PR to `main`.
- Require approval to run workflows for **all outside collaborators** (*Settings → Actions → General → Fork pull request workflows*). The repository is public and the VM has a self-hosted runner: a workflow edited in a fork's PR must never reach it. Never approve a fork's PR that changes `.github/`.
- Allow squash merge (feature → `develop`) and merge commit (`develop` → `main`).
- Delete head branches after merge.
