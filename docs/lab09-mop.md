# Lab 09: Runtime Verification and Monitoring-Oriented Programming

## Presenter handoff: start here

This section is a presentation script for a teammate who did not implement the monitors. Read this section first, rehearse the demo, then read the component specifications and theoretical answers below. The diagrams explain the implementation; the Java monitors perform runtime checking; the JUnit tests demonstrate and verify that checking.

### Before the laboratory

1. Obtain the complete implementation branch `feature/task-uri-noi` from the accompanying GitHub pull request, including Java source and tests, not only this Markdown file. Fetch the repository and check out that branch before following the presentation steps. Publication was requested after implementation and verification; merging remains a team review decision.
2. Check `java -version` and `./mvnw -version` from `backend/`; select JDK 21. The macOS `JAVA_HOME` example later in this document is machine-specific; use the installed JDK path on your own computer.
3. Check `docker info`. For the recommended automated demonstration, Docker must run Linux containers and be able to obtain `postgres:16-alpine`. The tests start their own disposable database and Spring application context. They do not require a separately running backend, frontend, Compose stack, demo users, `.env`, or manual database seeding.
4. Run the exact demonstration command below before class. Check the final test counts and `BUILD SUCCESS`. If the ten database tests are skipped, use the local PostgreSQL alternative or the limited proxy demonstration below and explain the limitation honestly.
5. Open this document and the source files in the following table in editor tabs. Keep the terminal output available. The previously recorded results describe the implementation machine; report your own rerun results separately.

### Presentation script: approximately 8–10 minutes

The statements below can be paraphrased. Explain the code and execution rather than only reading the document.

| Time | Open / show | What to explain |
| --- | --- | --- |
| 0–1 min | This document's component selection table | “We implemented both Lab 09 components inside the existing marketplace. One checks the lifecycle of a paid lead purchase; the other checks lead capacity. We use Spring AOP and custom monitors following MOP principles.” |
| 1–2 min | [`LeadServiceImpl.claimLead`](../backend/marketplace-application/src/main/java/ro/marketplace/application/service/LeadServiceImpl.java) | “The existing business flow reserves a slot, deducts credits, appends the claim, and runs capacity-dependent assignment. An ordering defect could leave a paid purchase inconsistent.” Point out the existing UnitOfWork transaction. |
| 2–3 min | [`ClaimMonitoringAspect`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/ClaimMonitoringAspect.java), methods `observeClaim` and `observeStep`, then [`ClaimEvent`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/ClaimEvent.java) | “The aspect observes real calls through Spring proxies and abstracts them into RESERVED, DEBITED, CLAIMED, and COMPLETED events correlated with one lead and professional. Failed calls do not advance the trace.” |
| 3–4 min | [`ClaimProtocolMonitor`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/ClaimProtocolMonitor.java), methods `expect`, `accept`, and `finish`; the state diagram below | “This is the mandatory component, adapted from the object lifecycle example in slide 17. It accepts the stages in order, rejects repeated or premature stages, and requires completion before successful return. An unfinished prefix is not an immediate violation while the operation is still running.” |
| 4–5 min | [`LeadCapacityAspect`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/LeadCapacityAspect.java) and [`LeadCapacityMonitor.verify`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/LeadCapacityMonitor.java) | “This is the optional component, adapted from the global comparison in slide 8. After relevant writes, it checks the actual counter: maximum > 0 and 0 ≤ reserved ≤ maximum. Exactly full is valid. It checks cumulative state, not just the requested increment.” |
| 5–6 min | [`MonitoringActions`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/MonitoringActions.java), [`MonitoringTransactions`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/MonitoringTransactions.java), and [`PropertyViolationException`](../backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/PropertyViolationException.java) | “Validation logs are observable actions. A violation logs and throws before commit, causing rollback. VALIDATED means an observation or finite trace was accepted; COMMITTED is emitted only after the actual transaction commits.” |
| 6–9 min | Run the database demonstration and open [`AbstractMonitoringIntegrationTest`](../backend/marketplace-app/src/test/java/ro/marketplace/app/integration/AbstractMonitoringIntegrationTest.java) | Show one successful purchase and the two deliberate defects described below. Explain that test-only fault aspects exercise the actual application monitors and are not shipped in the production JAR. Show the database assertions, not only the green test summary. |
| 9–10 min | The architecture diagram and course concepts mapping below | “The chain is program execution → observation → abstract events → verification → action. The checks run online whenever the application executes the intercepted operations. Tests verify those monitors; tests are not the monitors themselves.” |

Be explicit if asked about tooling: **this is MOP implemented with Spring AOP and custom verifiers, not an installed JavaMOP/J-LO/MaC tool**. The supplied course material presents conceptual models and a J-LO specification; no runnable JavaMOP integration was required by the supplied task.

### Recommended demo: real application monitors and PostgreSQL

From the repository root, enter `backend/` and run:

```bash
./mvnw -B -pl marketplace-app -am -Dtest=MonitoringIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected with working Docker: **10 tests run, 0 failures, 0 errors, 0 skipped**, followed by `BUILD SUCCESS`. No browser or REST setup is necessary for this demonstration. Testcontainers creates the database, Flyway applies the real migration, and Spring starts the actual services, repository adapters, and monitoring aspects.

Explain these three methods from `AbstractMonitoringIntegrationTest` while showing their output:

| Method | Execution and expected evidence | Meaning |
| --- | --- | --- |
| `validClaimCommitsBothMonitorsAndPersistentEffects` | Four ordered protocol events; capacity validation; `TRACE_COMPLETE`; `COMMITTED`; one saved claim and the expected reduced balance | Both properties accept a real valid purchase |
| `repeatedTerminalEventRollsBackReservationDebitLedgerAndClaim` | The test-only workflow aspect invokes finalization a second time; `VIOLATED property=lead-claim-protocol ... event=COMPLETED`; exception expected; `assertNoPurchaseCommitted` checks zero reservations, claims, and ledger rows, original balance, and no commit report | Mandatory monitor rejects an event after the completed phase and prevents partial persistence |
| `invalidObservedCapacityRollsBackTheActualSqlReservation` | A real SQL reservation occurs, then a test-only aspect changes the managed snapshot above its maximum before flush; `VIOLATED property=lead-capacity ... event=reserveSlot`; exception expected; reservation is rolled back | Optional monitor detects the invalid runtime state while database constraints remain enabled |

Search the terminal for `MOP result=`. You should see `VALIDATED`/`COMMITTED` for the successful case and `VIOLATED`/`ABORTED` for rejected transactions. A violation test **passes** when it observes the expected exception and proves that invalid effects were not committed. A WARN log from a deliberately invalid scenario does not mean the Maven test failed; inspect the final summary.

The fault injectors only exist under `src/test/java`. They let us reproduce execution defects that the correct public API normally prevents. The monitor remains the same production monitor in both valid and invalid tests.

### Alternative when Docker is unavailable

For real database evidence, use `MonitoringLocalPostgresIT` with an empty disposable local PostgreSQL database, following the full commands in “Build, execution, and test commands” below. It runs the same ten scenarios. The local cluster path shown later is for macOS/Homebrew; use an equivalent disposable PostgreSQL instance on another machine.

If no database is available at all, this command still demonstrates real Spring proxy interception and the monitor actions:

```bash
./mvnw -B -pl marketplace-infrastructure -am -Dtest=MonitoringObservationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Expected: **13 tests run, 0 failures, 0 errors, 0 skipped**, followed by `BUILD SUCCESS`. Show `realServicesAndRepositoryProxiesEmitBothPropertiesAndCommitActions`, `outOfOrderRealRepositoryInvocationIsRejectedAndRollsBack`, and `invalidPersistedCapacityIsDetectedBeforeStandaloneCommit`. Explain the boundary: these tests use real services, adapters, and Spring proxies but stub storage and use a test transaction manager. They prove observation, verification, actions, and rollback requests; they do not prove physical SQL rollback. Use the PostgreSQL scenarios for that evidence.

### Optional browser/REST demonstration

The REST walkthrough later in this document demonstrates the same monitors during a normal purchase in the running application. It needs existing accounts, sufficient credits, and professional verification. It is an additional demo, not a prerequisite for the automated PostgreSQL demonstration.

A duplicate HTTP purchase is rejected by an existing business guard and produces an aborted trace. Do not present that 409 alone as proof that MOP detected an invalid protocol. Use the deliberate runtime defects above to demonstrate actual MOP violations.

### Troubleshooting and statements to avoid

| Situation | What to do or explain |
| --- | --- |
| Tests show `Skipped: 10` | No database scenarios ran. Start Docker or use the local PostgreSQL harness; do not describe skipped tests as passed. |
| Java release or compiler error | Select JDK 21 and verify `./mvnw -version` before rerunning. |
| Database image cannot be downloaded | Check Docker/network access before the lab, or use the local PostgreSQL harness. |
| REST returns 401/403 | Check the account, role, and token. This is authentication/authorization, not a MOP violation. |
| REST purchase returns 409 | Check duplicate ownership, verification, available credits, lead status, and capacity; inspect MOP logs to distinguish business rejection from a monitor violation. |
| Asked why an exception test is green | The test expects the monitor to reject the defect and asserts rollback; rejection is the correct outcome. |
| Asked whether Spring AOP is JavaMOP | Say that Spring AOP is the observation mechanism used in this custom MOP implementation. |
| Asked whether every possible execution is proven correct | Say that online monitors check the observed proxied paths; they are not exhaustive formal verification. |
| Asked about team contributions or grades | Report actual work agreed by the team. The responsibility table is a proposal, not evidence of individual authorship or negotiated grades. |

Finish by explaining the two different strategies: the mandatory monitor keeps a bounded per-invocation temporal state; the optional monitor checks a mathematical invariant on each observed snapshot. Refer to the detailed specifications and Q&A below for follow-up questions.

## Laboratory objectives and scope

Runtime Verification checks the execution currently being observed against a specified property. Monitoring-Oriented Programming (MOP) separates the program, observation, abstract trace, verification, and response. This implementation targets both Lab 09 components (15 + 15 points) inside the existing marketplace.

The course reference is the supplied description of ASET07, December 7, 2026, slides 6–17. No ASET07 PDF was found in the repository. This is a custom online MOP implementation using the existing Spring AOP/AspectJ pointcut infrastructure. It does not integrate or claim to implement the JavaMOP, MaC, or J-LO tools, nor a general LTL interpreter.

### Project analysis and selection

The repository contains a Java 21 / Spring Boot 4.1.1 Maven backend with four Clean Architecture modules, PostgreSQL, Flyway, Spring Data JPA, and a Next.js 16 / React 19 frontend. Domain and application modules are framework-free. Application services use `UnitOfWork`; infrastructure supplies Spring transactions. Existing SQL analysis already enables Spring AOP, including when SQL logging is disabled. Authentication, profiles, wallet, leads, Stripe test-mode payments, disputes, and audit are implemented; some chat, AI, matching, and dashboard documents describe planned functionality rather than executable backend components.

Candidates inspected included wallet balance/ledger integrity, Stripe purchase completion, dispute resolution, lead terminal states, and lead purchases. Existing `Credits`, domain validations, guarded SQL updates, optimistic locking, unique claims, append-only ledgers, and database CHECK constraints remain authoritative business protections. The monitors add execution-level checks without moving or copying those business decisions into controllers.

The strongest complementary candidates are:

| Component | Existing operations | Strategy | Motivation |
| --- | --- | --- | --- |
| Mandatory: lead claim protocol | `claimLead`, `reserveSlot`, `deductCredits`, `createClaim`, `markAssignedIfFull` | Per-invocation finite-state machine | Detect a missing, repeated, miscorrelated, or out-of-order stage before committing a paid lead purchase |
| Optional: lead capacity | Lead creation and every existing focused lead mutation | Stateless mathematical invariant over runtime snapshots | Detect invalid reservation counters at write boundaries, including a defect introduced in an adapter |

The components share the lead business area but verify independent properties: a correctly bounded resource can still be purchased in the wrong order, and a correctly ordered purchase can still produce an invalid counter. A protocol defect cannot be detected by the capacity equation alone.

There are no new endpoints, ports, database tables, migrations, frontend changes, or dependencies. `V0` is unchanged.

## Mandatory component — 15 points

### Course adaptation and monitored property

Slide 17 creates an observer for an object lifecycle, requires `tearDown()` before disposal, and forbids subsequent calls. Here, entry to `LeadService.claimLead` creates a short-lived claim trace. The required protocol is its lifecycle, successful return is its finite completion boundary, and trace cleanup corresponds to disposal. Finalization must occur before successful return; another mutation after completion is rejected. Exceptions abort the invocation and roll back its effects instead of requiring a failed purchase to finish successfully. Slides 9–10 also motivate detecting transaction bugs in a multistep operation.

This monitor covers synchronous calls through the Spring-managed `LeadService` bean. It does not assert that a lead entity itself becomes immutable after its first sale; other professionals may legitimately purchase the same lead within capacity.

### Observation and abstract events

`ClaimMonitoringAspect.observeClaim` observes service entry/return. `observeStep` captures calls to the existing repository port and wallet service using Spring AOP. It abstracts the calls to `ClaimEvent(kind, leadId, professionalId)`:

| Event | Runtime source | Meaning |
| --- | --- | --- |
| Trace creation | `claimLead(leadId, professionalId, ...)` | Begin a new purchase invocation |
| `RESERVED` | `reserveSlot(leadId)` returns `true` | A slot was successfully reserved |
| `DEBITED` | `deductCredits(...)` returns a correlated ledger transaction | The wallet operation completed successfully for this lead and buyer |
| `CLAIMED` | `createClaim(claim)` returns successfully | Claim append completed |
| `COMPLETED` | `markAssignedIfFull(leadId)` returns successfully | Final capacity-dependent assignment step ran; it may legitimately be a no-op below capacity |
| `TRACE_COMPLETE` | Service returns the matching claim and monitor accepts the full sequence | Successful finite trace, still subject to transaction commit |
| Transaction outcome | Spring transaction synchronization | Commit or abort of all observed effects |

Before a step runs, the monitor checks its expected order and resource identity. State advances only after successful return. A failed reservation (`false`) and a throwing debit do not advance it. The returned debit transaction and final returned claim must refer to the monitored lead and professional. No descriptions, phone numbers, emails, passwords, or tokens enter the abstract trace.

### State and specification

The initial state expects `RESERVED`. Each successful event advances exactly once. `finish` is permitted only after all four steps. `finish` and `abort` close the trace; subsequent events are invalid. The implementation uses a bounded event index and terminal flag, with no history list or global per-entity map.

```mermaid
stateDiagram-v2
    [*] --> Started
    Started --> Reserved: RESERVED
    Reserved --> Debited: DEBITED
    Debited --> Claimed: CLAIMED
    Claimed --> Completed: COMPLETED
    Completed --> Finished: successful service return
    Started --> Aborted: operation failure
    Reserved --> Aborted: operation failure
    Debited --> Aborted: operation failure
    Claimed --> Aborted: operation failure
    Completed --> Aborted: operation failure
    Finished --> [*]: release trace
    Aborted --> [*]: release trace
```

All unlisted step transitions are violations. Equivalent semi-formal temporal rules, scoped to one invocation, are:

```text
G(RESERVED  -> stateBefore = Started)
G(DEBITED   -> stateBefore = Reserved)
G(CLAIMED   -> stateBefore = Debited)
G(COMPLETED -> stateBefore = Claimed)
G(successfulReturn -> stateBefore = Completed && resultMatchesTrace)
G(terminal -> !furtherStep)
G(step -> leadMatchesTrace && professionalMatchesTrace)
```

`G` means always; `stateBefore` is the state immediately before the abstract event. `terminal` means finished or aborted, and `furtherStep` is any later event on the same trace. The protocol is a finite-trace safety check: a prefix such as `RESERVED` is valid so far. It becomes incomplete only at a successful return boundary. No unfulfilled eventuality is reported while the operation is still running, and no deadline or garbage-collector detection is invented.

Valid trace: `start → RESERVED → DEBITED → CLAIMED → COMPLETED → successfulReturn → commit`.

Valid failed attempt: `start → RESERVED → debit throws → rollback → cleanup` (no completed purchase).

Invalid traces include `start → CLAIMED`, `RESERVED → CLAIMED`, repeated `RESERVED`, a step for another buyer/lead, `RESERVED → successfulReturn`, and another `COMPLETED` after the completed phase.

### Actions and transaction placement

Every accepted step explicitly logs `MOP result=VALIDATED property=lead-claim-protocol ... event=...`. `TRACE_COMPLETE` validates the finite trace; it is not a commit claim. A transaction synchronization emits `COMMITTED` only after successful database commit or `ABORTED` after rollback.

A violation logs `VIOLATED` and throws `PropertyViolationException`, an unchecked subclass of the existing `ConflictException`. The existing HTTP handler produces 409 with its established ProblemDetail format and a fixed English message. The exception rolls back the transaction.

The aspect runs at order 0 and opens/joins a `PROPAGATION_REQUIRED`, `READ_COMMITTED` transaction around the entire service call. Existing `UnitOfWork` calls join it. `finish` therefore runs before the transaction can commit, including when the service originally opened its own transaction. If a caller already owns a transaction, final satisfaction is deferred to that outer transaction's completion.

### State isolation and cleanup

A `ThreadLocal` in the observation aspect holds the current invocation's trace, and a `finally` block removes it on every exit. The monitor itself has no shared mutable trace state. Different request threads and different purchases remain independent. Nested `claimLead` calls on the same thread are rejected because no existing business flow requires them. Existing entities require no reconstructed lifecycle history: every purchase starts a fresh invocation trace. Rollback never updates a long-lived monitoring map.

## Optional component — 15 points

### Course adaptation and monitored property

Slide 8's `always (x > y)` becomes this existing marketplace capacity rule:

```text
G(maximumSlots > 0 && 0 <= reservedSlots && reservedSlots <= maximumSlots)
```

`reservedSlots` is the persisted lead's authoritative `currentPros` counter. `maximumSlots` is its `maxPros`. The production creation policy currently sets capacity to four; the monitor reads the actual maximum instead of hardcoding four. Equal-to-capacity is valid, negative counters and nonpositive maxima are invalid. It does not count unrelated input parameters or assume that a single requested increment proves cumulative safety.

### Observation, abstraction, and verification

`LeadCapacityAspect.observeMutation` intercepts every existing `LeadRepository` operation capable of mutating the lead row: `create`, `reserveSlot`, `markAssignedIfFull`, and `updateStatus`. Creation also checks the proposed snapshot before persistence. After each successful call, the aspect reloads the lead through the existing Spring Data repository and abstracts it to `CapacitySnapshot(leadId, reservedSlots, maximumSlots, operation)`. The snapshot has no personal data. A missing row on an existing no-op update produces no fabricated capacity snapshot.

`LeadCapacityMonitor.verify` checks the equation at each observation. It is stateless: the database supplies the current cumulative counter, so no cache needs resetting after rollback or eviction. `createClaim` writes history, not the lead counter; it is covered by the protocol monitor instead. Profile, wallet, and payment operations do not change capacity.

Valid snapshots include `(0,4)`, `(3,4)`, and `(4,4)`. An invalid sequence is `(1,4) → (2,4) → (3,4) → (4,4) → (5,4)`. Other invalid snapshots are `(-1,4)` and `(0,0)`. Observing another entity does not affect the first entity.

### Actions, concurrency, and database protections

Each accepted snapshot explicitly logs `VALIDATED property=lead-capacity`; each violation logs `VIOLATED` and throws the dedicated exception. Transaction callbacks report `COMMITTED` or `ABORTED` for accepted operations. Validation describes that snapshot at that boundary, not a proof about all future executions.

The aspect runs at order 10 and wraps the adapter call and verification in a REQUIRED transaction. This is essential for direct adapter calls: advice running after an independently committed repository transaction would be too late to prevent persistence. During a purchase, it joins the protocol transaction. Existing conditional SQL updates and row locks still serialize concurrent reservations; verification occurs after the mutation while its lock is retained. The monitor does not replace the database's CHECK constraints, unique claims, or atomic updates. Other invalid SQL may be rejected by a constraint before a snapshot can be observed; that is a database failure, not falsely reported as a MOP violation.

## Architecture and course concepts mapping

```mermaid
flowchart LR
    P[Existing services and repository adapters] --> O[Spring AOP observation]
    O --> A[ClaimEvent / CapacitySnapshot]
    A --> V[ClaimProtocolMonitor / LeadCapacityMonitor]
    V --> H[MonitoringActions]
    H --> S[VALIDATED / COMMITTED logs]
    H --> F[VIOLATED log and exception]
    F --> R[Transaction rollback and HTTP 409]
```

| Course concept | Implementation |
| --- | --- |
| Online monitoring, slide 6 | Advice observes the running application synchronously |
| Program execution, slide 7 | Existing lead, wallet, repository, and UnitOfWork operations |
| Observation, slides 7–8 | `ClaimMonitoringAspect`, `LeadCapacityAspect` |
| Abstraction / PEDL concept | Argument/return/snapshot conversion to resource identifiers and named events |
| Abstract trace | Ordered `ClaimEvent` stream and finite prefix index; snapshot stream for capacity |
| Verification / MEDL concept | FSM checks and the capacity equation |
| Monitor state | One bounded `Trace` per purchase; none for the snapshot verifier |
| Safety property | No out-of-order purchase stage; no invalid observed capacity |
| Temporal property, slides 14–17 | Required predecessor and terminal-state constraints on each claim trace |
| Validation action | Explicit `VALIDATED` log; transaction-level `COMMITTED` log |
| Violation action | `VIOLATED` log and `PropertyViolationException` |
| Feedback / SADL concept | Immediate rejection, rollback, and existing HTTP 409 handling |
| Transaction bug detection, slides 9–10 | Incomplete successful traces cannot commit |

The PEDL/MEDL/SADL mapping describes separation of responsibilities inspired by MaC. These languages are not installed or used as executable specifications.

## Implementation file inventory

Paths below are relative to the repository root.

| File | Purpose and implementation detail |
| --- | --- |
| `backend/marketplace-infrastructure/src/main/java/ro/marketplace/infrastructure/monitoring/ClaimEvent.java` | Immutable event abstraction with four fixed event kinds and resource correlation |
| `.../monitoring/ClaimProtocolMonitor.java` | Mandatory verifier; bounded per-invocation trace, predecessor/identity/terminal checks |
| `.../monitoring/ClaimMonitoringAspect.java` | Mandatory observation, transactional service boundary, proxy step interception, result checks, thread cleanup |
| `.../monitoring/CapacitySnapshot.java` | Immutable abstraction of the authoritative capacity values |
| `.../monitoring/LeadCapacityMonitor.java` | Optional verifier; stateless global invariant check |
| `.../monitoring/LeadCapacityAspect.java` | Optional observation across all current lead mutation paths, transactional snapshot verification |
| `.../monitoring/MonitoringActions.java` | Shared structured log actions and violation rejection; excludes user-provided text |
| `.../monitoring/MonitoringTransactions.java` | Shared transaction-completion reporting; distinguishes prefixes from committed outcomes |
| `.../monitoring/PropertyViolationException.java` | Dedicated rollback exception compatible with existing 409 mapping |
| `backend/marketplace-infrastructure/src/test/java/ro/marketplace/infrastructure/monitoring/ClaimProtocolMonitorTest.java` | Mandatory protocol, resource isolation, failure, terminal, and prefix tests |
| `.../monitoring/LeadCapacityMonitorTest.java` | Optional lower/upper/invalid boundaries and cumulative snapshots |
| `.../monitoring/MonitoringObservationTest.java` | Real Spring proxy/service/adapter execution with stubbed storage for deterministic faults; verifies action invocations and transaction synchronization |
| `backend/marketplace-app/src/test/java/ro/marketplace/app/integration/AbstractMonitoringIntegrationTest.java` | Shared real PostgreSQL scenarios and test-only fault aspects; checks committed rows and rollback |
| `.../integration/MonitoringIntegrationTest.java` | Standard PostgreSQL 16 Testcontainers harness, automatically run by the default suite |
| `.../integration/MonitoringLocalPostgresIT.java` | Explicit opt-in local PostgreSQL harness for the exact same scenarios; excluded from the default Surefire name patterns |
| `backend/marketplace-app/src/test/java/ro/marketplace/BackendApplicationTests.java` | Adds mocks for the two newly required infrastructure dependencies in the existing database-free context test |
| `README.md` | Links to this laboratory guide |
| `docs/lab09-mop.md` | Specifications, course mapping, execution instructions, demonstration, coordination, and theoretical answers |

The `.../monitoring/` rows use the same parent directory as the first full path in their group; `.../integration/` rows use the app integration test directory.

## Build, execution, and test commands

Use JDK 21. On macOS with the installed Temurin JDK:

```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
```

From `backend/`, build the runnable backend and run the complete suite:

```bash
./mvnw -B clean verify
```

Docker must be available for the existing integration suites and the default MOP PostgreSQL harness. With Docker unavailable, Testcontainers reports skips; a successful non-Docker run must not be presented as complete PostgreSQL coverage.

Run only the MOP unit and real-proxy tests, from `backend/`:

```bash
./mvnw -B -pl marketplace-infrastructure -am \
  -Dtest=ClaimProtocolMonitorTest,LeadCapacityMonitorTest,MonitoringObservationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Run real PostgreSQL MOP scenarios with Docker, from `backend/`:

```bash
./mvnw -B -pl marketplace-app -am -Dtest=MonitoringIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Alternatively, explicitly select `MonitoringLocalPostgresIT` with `MOP_TEST_DATABASE_URL`, `MOP_TEST_DATABASE_USER`, and optionally `MOP_TEST_DATABASE_PASSWORD` pointing to an empty disposable PostgreSQL database. The harness applies the real Flyway migration and validates JPA mappings; it creates committed fixtures and must not target an application database.

For example, the following macOS commands create a separate local cluster when PostgreSQL 14 is already installed. This is a fallback compatibility run; the default harness remains PostgreSQL 16 and Compose remains PostgreSQL 18.

```bash
/opt/homebrew/opt/postgresql@14/bin/initdb -D /tmp/lab09-mop-postgres \
  -U mop_test --auth-local=trust --auth-host=trust
/opt/homebrew/opt/postgresql@14/bin/pg_ctl -D /tmp/lab09-mop-postgres \
  -l /tmp/lab09-postgres.log -o '-p 55439 -h 127.0.0.1 -k /tmp' start
cd backend
MOP_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:55439/postgres \
MOP_TEST_DATABASE_USER=mop_test \
./mvnw -B -pl marketplace-app -am -Dtest=MonitoringLocalPostgresIT \
  -Dsurefire.failIfNoSpecifiedTests=false test
cd ..
/opt/homebrew/opt/postgresql@14/bin/pg_ctl -D /tmp/lab09-mop-postgres stop
```

For repeated runs, start the already initialized cluster instead of rerunning `initdb`. Loopback trust authentication is only for this disposable test cluster, not a deployment configuration.

Start the application from the repository root using the existing local `.env` configuration:

```bash
docker compose up -d --build db backend
curl --fail http://localhost:8080/actuator/health
docker compose logs -f backend
```

Or, after `./mvnw -B -DskipTests package` in `backend/`, load `.env` in the repository-root shell and run the built JAR:

```bash
set -a
source .env
set +a
java -jar backend/marketplace-app/target/marketplace-app-0.0.1-SNAPSHOT.jar
```

Both monitors are active in the standard Spring application context. Disabling SQL analysis does not disable MOP. No monitoring-specific environment secret or feature flag is required.

## Laboratory demonstration

### Files and explanations to show

1. Show `LeadServiceImpl.claimLead` and the existing UnitOfWork, repository, and wallet calls. Explain the business risk of recording a claim without charging or leaving a reserved slot without a claim.
2. Show `ClaimEvent`, `ClaimMonitoringAspect.observeClaim` / `observeStep`, and `ClaimProtocolMonitor.expect` / `accept` / `finish`. Walk through the finite-state diagram and resource correlation.
3. Show `CapacitySnapshot`, `LeadCapacityAspect.observeMutation`, and `LeadCapacityMonitor.verify`. Explain why observing cumulative persisted counters differs from validating a requested increment.
4. Show `MonitoringActions`, `MonitoringTransactions`, and `PropertyViolationException`. Explain why `VALIDATED` is not `COMMITTED` and why the exception still runs before commit.
5. Run the tests below and show logs together with assertions on stored capacity, balance, ledger, and claims. Test-only fault aspects run inside the actual application context and are never packaged into production.

### Successful execution through REST

Use three existing demo accounts only if the optional repository seed has already been applied: client `skillingclient@contact.ro`, professional `skillingprof@contact.ro`, administrator `skillingadmin@contact.ro`. Credentials for these development accounts are documented in the root README. Otherwise use actual accounts provisioned through the existing application. The professional must be verified, must not own the lead, and must have enough credits. Do not seed or reset an existing database just for this demonstration.

The following commands require `jq`; token values stay in shell variables. Enter passwords interactively so they are not embedded in command history:

```bash
API=http://localhost:8080
read -r -s -p 'Client password: ' CLIENT_PASSWORD; echo
CLIENT_TOKEN=$(jq -n --arg password "$CLIENT_PASSWORD" \
  '{email:"skillingclient@contact.ro",password:$password}' | \
  curl --fail -sS "$API/api/auth/login" -H 'Content-Type: application/json' --data-binary @- | jq -r '.token')
read -r -s -p 'Professional password: ' PRO_PASSWORD; echo
PRO_RESPONSE=$(jq -n --arg password "$PRO_PASSWORD" \
  '{email:"skillingprof@contact.ro",password:$password}' | \
  curl --fail -sS "$API/api/auth/login" -H 'Content-Type: application/json' --data-binary @-)
PRO_TOKEN=$(printf '%s' "$PRO_RESPONSE" | jq -r '.token')
PRO_ID=$(printf '%s' "$PRO_RESPONSE" | jq -r '.user.id')
unset CLIENT_PASSWORD PRO_PASSWORD PRO_RESPONSE

LEAD_ID=$(curl --fail -sS "$API/api/leads" \
  -H "Authorization: Bearer $CLIENT_TOKEN" -H 'Content-Type: application/json' \
  --data '{"title":"MOP laboratory website","categoryId":"it-software","subcategory":"Website","description":"Build a small website for a local service.","location":"Bucharest","budgetMin":1000,"budgetMax":2000,"budgetCurrency":"RON","budgetIsNegotiable":true,"budgetIsConfirmed":true,"timeline":"Two weeks","clientCity":"Bucharest","workMode":"REMOTE","requiredCapabilities":[],"preferredCapabilities":[]}' | jq -r '.id')

curl --fail -sS -X POST "$API/api/leads/$LEAD_ID/claim" \
  -H "Authorization: Bearer $PRO_TOKEN"
curl --fail -sS "$API/api/wallet/$PRO_ID/balance" -H "Authorization: Bearer $PRO_TOKEN"
curl --fail -sS "$API/api/leads/$LEAD_ID" -H "Authorization: Bearer $CLIENT_TOKEN"
```

These commands use Bash's interactive `read` syntax; run them in Bash. If the professional needs verification, an authenticated administrator uses the existing `POST /api/admin/verify/{userId}` with JSON `{"credits":30}`. For additional test credits, the existing administrator-only `POST /api/wallet/{userId}/top-up` accepts `{"credits":100,"description":"Laboratory credits"}`. Never expose administrator tokens in logs or source files.

Creation produces capacity validation. The purchase produces all four protocol events and capacity snapshots, followed by commit logs. Check `MOP result=...` in backend logs. A partially sold lead remains claimable; assignment may be a no-op until the fourth buyer.

Repeat the claim request to demonstrate an ordinary rejected business operation:

```bash
curl -sS -i -X POST "$API/api/leads/$LEAD_ID/claim" -H "Authorization: Bearer $PRO_TOKEN"
```

Expect 409 and `ABORTED`, with no additional debit or claim. This is an existing duplicate-claim guard, not a MOP violation. The production API cannot intentionally skip a protocol step or overbook a lead while its existing protections are functioning. Client-supplied capacity and price are not accepted as authority.

### Actual monitoring violations

Use controlled test-only defects rather than adding an unsafe production endpoint. From `backend/`, with Docker:

```bash
# Successful protocol and real persistence
./mvnw -B -pl marketplace-app -am \
  '-Dtest=MonitoringIntegrationTest#validClaimCommitsBothMonitorsAndPersistentEffects' \
  -Dsurefire.failIfNoSpecifiedTests=false test

# Mandatory: a repeated finalization after reservation, debit, and claim must roll back all four effects
./mvnw -B -pl marketplace-app -am \
  '-Dtest=MonitoringIntegrationTest#repeatedTerminalEventRollsBackReservationDebitLedgerAndClaim' \
  -Dsurefire.failIfNoSpecifiedTests=false test

# Optional: an invalid managed capacity snapshot after a real SQL reservation must roll it back
./mvnw -B -pl marketplace-app -am \
  '-Dtest=MonitoringIntegrationTest#invalidObservedCapacityRollsBackTheActualSqlReservation' \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

For the local fallback, substitute `MonitoringLocalPostgresIT` and export the three database variables described above. For a Docker-free proxy demonstration, run `MonitoringObservationTest#outOfOrderRealRepositoryInvocationIsRejectedAndRollsBack` and `MonitoringObservationTest#invalidPersistedCapacityIsDetectedBeforeStandaloneCommit`. Those proxy tests prove interception and transaction-manager rollback requests, not SQL rollback; the PostgreSQL scenarios provide the SQL evidence.

Look for `VIOLATED property=lead-claim-protocol ... event=COMPLETED` and `VIOLATED property=lead-capacity ... event=reserveSlot`. The tests assert the dedicated exception, zero persisted reservations/claims/ledger rows, the original credit balance, and absence of `COMMITTED`. Database constraints remain enabled during fault injection.

## Test coverage and verification record

`ClaimProtocolMonitorTest` covers valid completion, accepted prefixes, premature claims/debits, repeated stages, terminal events, identity mismatches, interleaved resources, and clean retry after abort. `LeadCapacityMonitorTest` covers zero, below limit, exactly at limit, overflow, negative counts, nonpositive maxima, integer boundaries, cumulative operations, and independent resources.

`MonitoringObservationTest` uses real Spring AOP proxies, real application services, the real repository adapter, and deterministic mocked storage. It verifies both actions, all four capacity mutation pointcuts, failed reservation/debit/persistence, fresh traces, standalone transaction coverage, and pre-persistence rejection.

The shared PostgreSQL scenarios verify successful persistence, incomplete return rollback, an operation before its predecessor, repeated terminal events, capacity corruption rollback, retry cleanup, outer rollback after finite-trace completion, multiple buyers up to capacity, concurrent independent purchases, and invalid creation. The existing concurrent same-lead integration test remains part of the full suite.

Verification performed on December 9, 2026 with Temurin Java 21.0.6:

| Check | Observed result |
| --- | --- |
| `./mvnw -B clean verify` with Docker Engine 29.2.1 available | BUILD SUCCESS; all 281 tests passed, 0 failures, 0 errors, 0 skipped; executable backend JAR generated |
| MOP unit and real-proxy scenarios within that run | 28 passed: 9 protocol, 6 capacity, 13 observation/integration-with-proxies tests |
| Standard PostgreSQL Testcontainers suites | All 22 scenarios passed on PostgreSQL 16: 10 MOP scenarios and 12 existing migration, ledger, concurrency, claim, and profile integration scenarios |
| `MOP_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:55439/postgres MOP_TEST_DATABASE_USER=mop_test ./mvnw -B -pl marketplace-app -am -Dtest=MonitoringLocalPostgresIT -Dsurefire.failIfNoSpecifiedTests=false test` | BUILD SUCCESS; all 10 real PostgreSQL MOP scenarios passed, 0 failures/errors/skips; Flyway and `ddl-auto: validate` succeeded |
| Packaged JAR started against the disposable PostgreSQL cluster on port 18089, with SQL analysis disabled | Application started; `/actuator/health` returned HTTP 200 and `status=UP`; MOP remained active |
| Actual REST workflow against that isolated JAR | 13 requests passed their expected status assertions: register test users, authenticate the administrator, verify the professional, top up credits, create a lead, purchase it (201), reject the duplicate (409), and reload balance/claims; exactly one debit and one claim verified |
| Runtime monitoring logs during REST workflow | Capacity validation on creation and mutation; all four protocol events plus `TRACE_COMPLETE`; `COMMITTED` for the successful purchase and `ABORTED` for the duplicate attempt |
| `git diff --check` and whitespace checks of every new file | Passed |
| `docker compose build backend` | Passed; the multi-stage Dockerfile compiled and packaged the backend and produced `ingineria-programarii-2-backend:latest` |
| Built image running in a disposable Docker network with PostgreSQL 18 | Health `UP`; 13 REST requests passed their status assertions; exactly one debit and one claim after a successful purchase and rejected duplicate; all four protocol events, finite-trace completion, both commit actions, and the duplicate abort verified in container logs; SQL analysis was disabled |

The initial standard-suite run skipped 22 database scenarios because Docker Desktop could not start. All ten MOP database scenarios first passed through the local PostgreSQL 14 harness. Docker was subsequently recovered by restarting its blocked backend process without resetting data, and the complete standard suite was rerun successfully: all 281 tests passed, with no skips. This final Docker run supersedes the earlier incomplete standard-suite result. The local PostgreSQL run remains supplemental compatibility evidence. The temporary local database server and application process were stopped after verification.

The isolated HTTP setup provisioned its administrator directly in the disposable test database before logging in through the real authentication API. It did not alter existing application users, load the application's `.env`, or print passwords/tokens. Test credentials and the signing key were generated for that process only.

The Docker image runtime check repeated that HTTP workflow with fresh disposable backend and PostgreSQL 18 containers, using a dynamically assigned loopback port and an isolated Docker network. Both temporary containers and their network were removed afterwards. Existing application containers and database volumes were not replaced or reset for this check.

## Team coordination

Suggested allocation only; these are responsibilities to assign, not claims about actual contributors or grades. Each component is designed for two contributors; assignments may overlap in a team of at least three.

| Component | Contributor responsibility A | Contributor responsibility B | Joint work |
| --- | --- | --- | --- |
| Mandatory | Observation aspect, event abstraction, proxy coverage, transaction integration | FSM specification, monitor, protocol boundary tests, course slide 17 explanation | Real database faults, review, demonstration, documentation |
| Optional | Mutation-path inventory, capacity observation, concurrency analysis | Invariant verifier, boundary/cumulative tests, course slide 8 explanation | Transaction rollback tests, integration review, documentation |

The coordinator agrees on the two pairs, tracks implementation and review evidence, verifies each member can explain their code, rehearses the short presentation, and negotiates individual points based on actual work and the laboratory rubric. The team records names, real contributions, and negotiated grades during its own review; none are invented here. Use the accompanying pull request for review and coordination; merge only after the team accepts the change.

## Theoretical questions and short answers

| Question | Answer |
| --- | --- |
| What is Runtime Verification? | Checking an observed execution against an explicit property while the system runs, or against a recorded trace offline. |
| What is MOP? | Structuring software so dedicated observers, monitors, and actions enforce properties separately from business operations. |
| Observation versus verification? | Observation captures and abstracts what executed; verification decides whether those events satisfy the property. |
| What is an abstract execution trace? | A sequence of meaningful events that omits irrelevant implementation and sensitive data; here, resource-correlated reservation, debit, claim, and completion events. |
| What is a safety property? | A property saying something bad never happens. A finite bad prefix, such as a claim before debit or an excessive counter, demonstrates a violation. |
| What is a temporal property? | A constraint on order or behavior over time, rather than one isolated value. |
| What is Linear Temporal Logic? | A formal language for propositions along a linear trace, using operators such as G (always), F (eventually), X (next), and U (until). The implementation uses an FSM, not an LTL parser. |
| MOP versus ordinary input validation? | Input validation checks one request's shape or values. These monitors observe effects and the relationship between multiple executed operations, including returned results and cumulative persisted state. |
| MOP versus unit testing? | Unit tests exercise selected executions beforehand. Runtime monitors check every intercepted application execution in the running deployment. Tests also verify the monitors themselves. |
| Why these two components? | Paid lead purchases have a real transactional ordering dependency, and capacity is a real cumulative allocation limit; the properties are independent and demonstrable. |
| How are actions triggered? | Dedicated verifiers invoke the shared handler; valid observations log, violations log and throw, and transaction callbacks report commit/abort. |
| How does this match slide 7? | Existing execution → AOP observation → abstract records → verifier → structured log or rejection/rollback. |
| How were the course examples adapted? | Slide 17's short-lived object lifecycle becomes the purchase invocation lifecycle; slide 8's global comparison becomes the capacity inequality. |
| How are concerns separated? | No monitoring conditions were added inside controllers or business services; aspects, records, verifiers, and actions live in infrastructure. |
| How does observation work? | Spring-generated proxies intercept existing application and adapter methods, read arguments/returns, and reload capacity while still inside the transaction. |
| How is state maintained? | A bounded per-invocation trace is held in a ThreadLocal and removed in finally; capacity verification is stateless. |
| How are invalid sequences handled? | Check the predecessor and resource correlation before the step, then throw the dedicated unchecked exception on violation. Missing stages are checked at successful return. |
| How is inconsistent state prevented? | Verification is enclosed in the same REQUIRED transaction as mutations. A violation escapes before commit and rolls back reservation, wallet, ledger, claim, and audit effects. |
| What about rollback and concurrency? | Invocation traces are thread-confined and discarded; database row locks/conditional SQL protect reservations. Commit reporting waits for the outermost transaction outcome. |
| What are the limitations? | Only Spring-proxied synchronous paths are observed. Self-invocation, manually constructed objects, direct SQL, and future unregistered mutation paths bypass these pointcuts. The claim protocol checks stage order and correlation, not an independent financial reconciliation. Capacity checks add reads and callbacks. Logs are operational results, not a durable monitoring audit store. |

## Requirements checklist

- [x] Mandatory component implemented using a concrete course lifecycle example.
- [x] Optional component implemented using a different verification strategy.
- [x] Observation and abstraction implemented for both components.
- [x] Dedicated verification implemented for both components.
- [x] Explicit validation and violation actions implemented for both components.
- [x] Monitoring integrated into existing runtime functionality.
- [x] Automated unit, proxy, and PostgreSQL test scenarios implemented.
- [x] All 38 new logical MOP test scenarios executed successfully (28 unit/proxy and 10 PostgreSQL).
- [x] Documentation and valid/invalid demonstration instructions provided.
- [x] New technical names, logs, tests, and documentation are in English.
- [x] Suggested two-contributor responsibilities and coordinator duties documented.
- [x] Publication requested explicitly after implementation and verification; no automatic merge.
- [x] Changes prepared for code review on `feature/task-uri-noi`.
- [x] Full Docker integration/migration suite and container image build verified successfully.

Rerun the documented checks on the final shared commit before submission; the recorded final Docker verification has no skipped tests.
