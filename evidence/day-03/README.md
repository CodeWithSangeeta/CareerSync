# Day 3 Firebase authentication

Recorded on 2026-12-06 (Asia/Calcutta).

## Approved plan and decisions

1. Inspect the Android signing configuration, backend, and existing PostgreSQL database.
2. Add Google Sign-In through Credential Manager and Firebase Authentication. Keep a small Compose verification screen and use Firebase session restoration.
3. Verify Firebase ID tokens in Spring Security and provision accounts through a separate authenticated POST.
4. Preserve V1 and existing UUIDs. Use Flyway V2 to add the unique Firebase UID and run fresh-database, upgrade, and concurrency tests.
5. Verify both build variants' network rules, test without Firebase credentials, and verify real authentication separately after Firebase and device setup.

Spring Security delegates token verification to Firebase Admin and uses the verified UID as the principal. The backend requires Google as the sign-in provider. Revoked and disabled-account checks add a Firebase read and fail closed when Firebase cannot verify a request. An infrastructure failure produces HTTP 503. Android preserves its Firebase session on 503 or network failure. The platform HTTP client disables redirects and limits cleartext to debug localhost on API 24 and later.

Flyway V2 adds a nullable unique UID. Legacy rows keep their UUID and remain unmapped. New accounts created through the endpoint always have a verified UID. The service inserts using the unique constraint and reads the winning row in a separate statement at READ COMMITTED. GET is read-only and POST handles provisioning. Private app content stays on the device.

## Compatibility and debugging

- Initial Android Gradle build resolved Firebase Auth 25.0.0 via BOM 35.2.0. Manifest merge failed because the library requires API 24. The project switched to BOM 34.19.0, which selects Auth 24.2.0, to preserve the project's API 23 minimum. Credential Manager and the Play Services adapter use 1.3.0, Google ID uses 1.1.1, and Google Services uses 4.6.0.
- Backend retains Spring Boot 4.1.1 and its dependency BOM and uses Firebase Admin 9.12.0. The initial `gradlew.bat compileKotlin` succeeded. The Firebase Admin Firestore and Storage dependencies are excluded.
- Docker's Linux engine pipe was initially absent. A direct executable launch did not restore connectivity. `docker desktop start --timeout 90` succeeded and the Docker server reported Engine 29.8.1.
- The first Android build with Auth 24.2.0 passed manifest merging. D8 later exhausted Gradle's 512 MiB default heap while merging external dex files. The Android Gradle heap was raised to 2 GiB.
- After the heap adjustment, both Android variants reached Kotlin compilation. Auth 24.2.0 carries Kotlin 2.3 metadata, so the Android build moved from Kotlin 2.0.21, AGP 8.7.3 and Gradle 8.9 to Kotlin and Compose plugin 2.3.21, AGP 8.13.2 and Gradle 8.13.
- Backend HTTP tests caught a bean name collision between the security configuration and filter chain, and then a Kotlin final method invoked directly on the transactional proxy. A distinct filter-chain bean name and an overridable service lookup resolved both issues.

## Automated verification

- From `android/`, `.\gradlew.bat wrapper --gradle-version 8.13 --distribution-type bin :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:testReleaseUnitTest` passed in 12m 40s. Both APKs were produced. Each variant passed 5 unit tests with zero failures, errors or skips. Tests covered backup, Internet and cleartext manifest declarations, API-level and destination restrictions, the one-time token refresh, and failure propagation without another refresh.
- Android Build Tools 35.0.0 `aapt dump badging` confirmed minimum SDK 23 and target SDK 35 in both final APKs. `aapt dump xmltree` confirmed the debug localhost exception. In the unsigned release APK, `aapt dump --values resources` located the optimized network resource, and `aapt dump xmltree` confirmed cleartext was denied without a domain exception. The release manifest also declares `usesCleartextTraffic=false` for API 23.
- From the repository root, `.\backend\gradlew.bat -p backend --offline build` passed in 1m 4s. All four backend integration tests passed with zero failures, errors or skips.
- The disposable PostgreSQL tests verified public health, missing and malformed bearer credentials, simulated invalid and expired credentials, simulated verifier outage, authenticated GET and POST, repeated and concurrent provisioning, isolation across callers, and V1-to-V2 migration with preservation of a synthetic legacy UUID. The concurrent test submitted eight first-time requests and asserted one creation response, seven existing-account responses, one UUID and one database row.
- The backend JAR contains Firebase Admin 9.12.0 and Spring Security core and resource server 7.1.1. The JAR listing did not include the excluded Firestore and Storage libraries.
- V1 matched HEAD byte-for-byte. `git check-ignore -v` confirmed rules for `android/app/google-services.json`, representative service-account JSON, and `.env`.

## Development database and packaged API

- `docker compose up -d --wait --no-recreate postgres` started the existing CareerSync container. An authenticated, read-only `psql` transaction reported successful V1, an empty identity table and one UUID column before V2.
- After the isolated backend tests passed, `java -jar backend/build/libs/careersync-backend.jar --server.port=0` applied V2 and started the API. Live requests on loopback returned `200 {"status":"UP"}` from `GET /api/health`, `401 {"error":"unauthorized"}` from `GET /api/me` with no bearer token, and `503 {"error":"authentication_unavailable"}` when the verifier was unconfigured. The verification process was stopped afterward.
- A second read-only query confirmed both successful migrations, zero identity rows and the expected primary key and unique constraint. The separate V1 upgrade test supplies the nonempty-data preservation check.

## Real Firebase and physical device verification

The initial implementation run used a verifier double and did not contact Firebase. In a later manual check, the project owner reported that the renamed Android app (`com.sangeeta.careersync.app`) ran successfully and that Google Sign-In and Firebase Authentication were confirmed in the Firebase Console Users tab.

Full device-to-backend verification remains deferred. The project owner reported that Spring Boot startup currently fails with PostgreSQL password authentication error SQLSTATE `28P01`. Before implementing cloud publishing, restore backend connectivity and verify a real authenticated `/api/me` request and stable account UUID across physical-device sessions. The [Firebase setup and device verification guide](../../docs/firebase-authentication.md) describes the device check.

## Checkpoint verification

On 2026-12-09, the Android tests and current setup guides were aligned with `com.sangeeta.careersync.app`. From `android/`, `.\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest :app:testReleaseUnitTest` succeeded in 6m 21s. The debug APK metadata reported the renamed application ID, and each variant passed five tests with zero failures, errors or skips. Git confirmed that the local Firebase configuration, `.env`, `android/local.properties`, and representative server credential paths are excluded.

## Checkpoints and audit notes

- [Planning and implementation prompt excerpts](../prompts.md). The project owner approved Google-only authentication, handled Firebase Console setup, manually renamed the Android application ID, and reported the Firebase Console verification above.
- Git records the implementation at [`9d9a7871dce4afbbd9177403e87b5d73aaa4c703`](https://github.com/CodeWithSangeeta/CareerSync/commit/9d9a7871dce4afbbd9177403e87b5d73aaa4c703) and the package/test documentation follow-up at [`58a04181128f5048d24aea6d521876516fd6a6f1`](https://github.com/CodeWithSangeeta/CareerSync/commit/58a04181128f5048d24aea6d521876516fd6a6f1). Both commits are dated 2026-12-09.
- A read-only GET and a separate POST were chosen over provisioning through GET. The platform HTTP client kept dependencies small. ADB reverse enabled debug testing without exposing the backend on the LAN.
- The audit found a local, untracked backend JUnit report with four passing integration tests. A redacted Firebase Console screenshot and a completed real device-to-backend trace were unavailable.

The assistant operated as Codex. The exact model identifier, reasoning effort, and reasons for those selections are unavailable.
