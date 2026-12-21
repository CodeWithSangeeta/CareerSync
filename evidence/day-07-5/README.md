# Day 7.5 backend recovery

## Owner requests and scope

The owner requested a PostgreSQL investigation before cloud publishing. After the read-only checks, they approved “Spring Boot startup and API verification” using the existing credentials and the backend JVM option `-Duser.timezone=Asia/Kolkata`. Firebase Admin setup and Android integration remain separate approval steps. Exact model identifier, reasoning effort and selection rationale are unavailable.

## Stage 1 diagnostics

- `docker inspect` and a host TCP probe found the existing CareerSync container stopped and port 55432 closed. Starting that container restored health on the existing named volume. The Windows listener is Docker's loopback forwarding process.
- In-memory comparison showed the Compose application and administrator passwords matched the corresponding container environment values. A noninteractive container `psql` query authenticated as `careersync_app` over TCP with the current password. Role flags confirmed login enabled, a stored password present, no expired validity deadline and CONNECT on the application database.
- The inspected launch shell lacked the required application password variable. Compose reads the repository's local configuration automatically. Spring Boot reads the launch environment.
- A host JDBC probe returned SQLSTATE `22023` because PostgreSQL rejected the JVM time zone `Asia/Calcutta`. The same JDBC driver, host, port and password succeeded after the probe JVM used `Asia/Kolkata`. The historical PostgreSQL log contains one `careersync_app` authentication rejection. The password supplied by that historical launch is unavailable.

## Stage 2 implementation

The PowerShell launcher resolves the effective Compose configuration in memory, hands only the application password and port to the Java launch, and sets the time zone for that JVM. The README documents the commands and equivalent IDE settings. Backend source and dependencies are unchanged. The existing database volume and role credentials were retained.

Docker Desktop's Linux engine was initially unavailable in the Stage 2 session. With approval, `docker desktop start` and `docker start careersync-postgres` restored the existing healthy service. A read-only query of the development Flyway history returned successful entries for versions 1 and 2 before backend startup.

From `backend/`, `.\gradlew.bat --offline :bootJar :test --rerun-tasks` succeeded in 8 minutes 37 seconds. JUnit reported four integration tests, zero failures, errors or skips. The suite uses isolated PostgreSQL and a Firebase verifier double. It covers health, protected requests and account provisioning, persistence, and preservation of existing UUIDs during the V1 upgrade.

The rebuilt executable JAR started through `backend/start-local.ps1`. PostgreSQL accepted the application connection and HikariCP added a connection and completed initialization. Flyway validated both migrations and reported the `careersync` schema at version 2 with no migration required. Hibernate's configured schema validation completed and JPA initialized. Embedded Tomcat bound to `127.0.0.1:8080`, and Spring Boot reported successful startup.

| Live HTTP request | Observed response |
| --- | --- |
| `GET /api/health` | HTTP 200, `{"status":"UP"}` |
| `GET /api/me` with no token | HTTP 401, `{"error":"unauthorized"}`, Bearer challenge |
| `POST /api/me` with no token | HTTP 401, `{"error":"unauthorized"}`, Bearer challenge |
| `GET /api/me` with malformed bearer syntax | HTTP 401, `{"error":"unauthorized"}` |

The backend was left running on loopback for the next stage. Firebase Admin configuration, real-token verification, and the Android end-to-end check remain pending approval. No database password was rotated and no volume was recreated. The working tree contains the launcher, README and evidence updates. The Git checkpoint is pending.

## Stage 3 diagnostics and owner verification

The owner reported that PostgreSQL was healthy, TCP port 55432 was reachable, health returned `{"status":"UP"}`, a missing bearer returned 401, and a syntactically valid dummy bearer returned 503. A localhost `Invoke-WebRequest` probe reproduced health 200, missing bearer 401, malformed bearer 401, and dummy bearer 503 with `{"error":"authentication_unavailable"}`. Each authentication failure denied access.

The Spring Security bearer resolver rejects a malformed header before invoking Firebase. A header that passes bearer parsing invokes the Admin verifier, which initializes lazily. The inspected Stage 2 launch environment supplied no `CAREERSYNC_FIREBASE_PROJECT_ID`. The verifier first checks that the project ID is present, so it fails before ADC lookup. The current shell had no explicit ADC path and no well-known Windows ADC file was found. The Android client has a configured Firebase project. There is no backend project configured to compare against yet.

The launcher inherits Firebase variables from the invoking process and resolves only the PostgreSQL settings from Compose. Supply the matching Firebase project ID and an ADC credential through the local launch environment after the owner confirms credential availability. Any service-account JSON must remain outside the repository. The previously passed four integration tests cover invalid tokens and simulated verifier unavailability with a test double. A fresh post-configuration run and live invalid-token verification with operational Firebase remain pending. The running backend was left in its verified Stage 2 state.

## Stage 3 closeout and Stage 4 readiness

The owner reported configuring Firebase Admin credentials outside the repository, supplying the matching project ID and ADC path in the launcher session, and starting Spring Boot through the local launcher. Independent PowerShell HTTP probes returned health 200 with `{"status":"UP"}`, missing bearer 401 and syntactically valid dummy bearer 401. The former 503 for the dummy bearer was no longer reproduced. A fresh `.\gradlew.bat --offline :test --rerun-tasks` finished in 1 minute 56 seconds with four integration tests passing and no failures, errors or skips. These tests use a verifier double.

ADB reported an authorized Android API 35 device with CareerSync debug 0.3.0 installed. An inspection of the installed APK's DEX verified `http://localhost:8080/api/me`. The installed and local APKs differ, and both contain the debug URL. No reinstall was needed. `adb -d reverse tcp:8080 tcp:8080` installed the forwarding rule. It was listed immediately afterward, but disappeared between diagnostic sessions. A device-side raw HTTP probe did not confirm a response. Reissue the rule from the user's own PowerShell session immediately before the manual test.

The client uses the active Firebase ID token for GET and provisions via POST only after an authenticated 404. PostgreSQL baseline totals were zero account rows, zero mapped Firebase accounts, zero distinct Firebase mappings and zero distinct internal IDs. Only aggregate counts were inspected. The first Google Sign-In, stable repeat sign-in, second-account separation, local data isolation, and offline workspace checks await owner interaction. The backend was left running.

## Stage 4 first account checkpoint

The owner reported successful Google Sign-In and backend account verification on the physical device. A read-only PostgreSQL aggregate query confirmed one account row, one non-null Firebase mapping, one distinct Firebase mapping and one distinct internal UUID, up from zero in each category. The API health check remained HTTP 200 and ADB showed the phone connected with port 8080 reversed. A salted digest of the single mapping was saved under ignored build output for later comparison. Account identifiers and the digest are excluded from evidence. Same-account repeat sign-in, second-account separation, account-scoped data access and device-path outage recovery are pending. The backend remains running with the owner's Firebase launch environment.

## Stage 4 manual follow-up and Stage 5 audit

The owner reported successful repeat sign-in and verification for A, verification and local data isolation for B, restored local data after returning to A, and continued local functionality during a device-path outage. Restoring ADB reverse and retrying backend verification also passed in the owner’s walkthrough.

The final read-only query recorded **one account row, one mapped UID, one distinct UID, one distinct internal UUID, and one match to A’s original salted mapping fingerprint**. This confirms A’s stored mapping is unchanged and no duplicate row exists. The expected second backend mapping was absent at inspection, so distinct backend provisioning for B remains open despite the successful manual report. The CareerSync PostgreSQL container published port 55432 and reported active application JDBC connections. ADB reverse was present and Java was listening on loopback port 8080. The root cause of the discrepancy is unconfirmed. A targeted B-only verification is pending.

The prior backend regression run remains four passed. No backend restart or repeated regression run was needed for this check. Commit readiness for the complete integration checkpoint and the Day 8 handoff remain pending the second mapping. Nothing was staged, committed, or pushed.

## Final PostgreSQL recheck

The read-only aggregate query now returned two account rows, two mapped Firebase UIDs, two distinct Firebase UIDs, two distinct internal UUIDs and exactly one match to A’s original salted mapping fingerprint. This confirms the second backend identity is separate and A’s original mapping remains unchanged. Each UID has one record. The earlier one-row result is retained as a historical observation. No account identifiers or fingerprint values were recorded in evidence.

The owner-reported device checks and independent PostgreSQL recheck close the Day 7.5 integration checkpoint. The four passing backend regression results remain current. The checkpoint is ready for the owner’s commit and review before Day 8.
