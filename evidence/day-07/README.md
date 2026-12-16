# Day 7 local job applications

The owner requested complete local job application management and approved Room V3, immutable original-submission references, and account-scoped preview and exports. The approval specifically required that changing a confirmed application back to Saved preserve the submission. The clean starting checkpoint was `cfd5481` on local main and origin/main.

The brief directed, “Provide the complete implementation plan and wait for my approval before modifying files.” The owner then approved implementation and required “the original submitted version preservation rule at the repository and persistence layers, not only through disabled UI controls.”

The implementation stores job records and status events in the existing Room database. It preserves the Day 6 resume tables and PDF files. A dedicated submission timestamp distinguishes drafts from confirmed submissions with an unknown version or date. Owner-qualified foreign keys and persistence triggers reject partial references and confirmed-reference changes. A correction workflow is deferred so a future correction can be explicit and auditable.

Exact model identifier, reasoning effort and selection rationale are unavailable. No production dependencies were added.

## Architecture and inventory

- Added `data/application/Applications.kt` and `JobRepository.kt` for Room entities, ordered events, owner-scoped joins, validation, guards and transactional writes. Updated the existing database and Hilt module to register both migrations. Exported Room V3.
- Added `feature/application/JobScreens.kt` and `JobsViewModel.kt`. Updated `MainActivity.kt`, navigation and Home to display the tracker and reactive counts. Application PDF actions use the existing resume details ViewModel, isolated viewer and scoped sharing and download flows.
- Added `JobsDeviceTest.kt` and `JobListDeviceTest.kt`. Updated the historical resume migration test to register both migrations so it exercises the full 1 → 3 chain.
- Updated the roadmap, architecture, evidence index, Day 6 closeout, and [application guide and device checklist](../../docs/job-applications.md). Updated only the Android app version to 0.3.0 and version code 3.

The tracker separates status from submission confirmation. A return to Saved preserves a previously confirmed submission, even if its original version and date were unknown. The app derives a newer local version from the original resume's version history. It does not change what the user recorded as sent. The schema adds no publication fields. Archived applications remain visible in the archived view and are excluded from all Home application counts.

## Verification and debugging

The first KSP pass rejected positional Room annotation arrays with a class cast error. Explicit annotation parameter names allowed the app to compile and Room to export its schema. An incremental Android test compile then reported duplicate candidates for single-definition PDF fixture helpers. Verification was restarted with the Kotlin incremental compilation setting disabled for the invocation.

A host Python SQLite check replayed the SQL from the migration against the exported V2 tables. It matched V3 column, foreign key and index metadata, ignoring column declaration order. It preserved synthetic version notes and proved raw SQL rejected a cross-owner reference, a half-filled reference and a rewrite of the original reference. This is a host check, separate from the Android Room migration test.

From `android/`, the final command completed in 3 minutes 42 seconds.

```powershell
.\gradlew.bat --offline --max-workers=2 "-Pkotlin.incremental=false" :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebugAndroidTest
```

Debug, unsigned release and instrumentation APKs built. Release lint vital ran. Each JVM variant passed 19 tests, with zero failures, errors or skips. ADB installed both debug APKs using `install -r` on the connected Vivo, with no data-clear or uninstall command. This command reported `OK (16 tests)` in 42.904 seconds.

```powershell
adb -d shell am instrument -w com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner
```

The Android suite exercised V2 → V3 against the exported schema with versions, notes and synthetic PDF bytes, V1 → V3 across both registered migrations, a forced failed history insert with status rollback, immutable submission references, archive and restore, dashboard results, duplicate IDs, and persisted records after reopening the database. The Compose list test exercised search, status filtering, opening an item and the archive view. The existing navigation, resume account-session, preview and export suites also passed. The application test resolved the original PDF through the shared repository. Interactive Sharesheet and document picker checks through the new application screen remain in the manual checklist.

Build Tools 35.0.0 `aapt dump badging`, `dump xmltree` and `dump --values resources` confirmed a minimum SDK of 23, no broad storage permissions, backup disabled, isolated PDF services, a share provider limited to the existing cache directory, and release cleartext disabled. Debug retains its localhost exception. The APKs and local JVM reports remain under ignored build outputs.

## Owner-reported manual verification

Day 7 implementation and testing are complete. The project owner reported that all 50 checks in the [manual checklist](../../docs/job-applications.md#physical-device-checklist) passed and the app worked as expected. This includes the in-place upgrade with preservation of existing Day 6 resumes and versions.

- Application creation with and without resume references, planned resume selection, and submission confirmation.
- Original submitted version preservation, newer local version detection, and original PDF preview, sharing and download.
- Application metadata editing, status management and history, search and filtering, archive and restore, and reactive Home counts.
- Account isolation, persistence after restart, and local operation with Spring Boot stopped.

The owner supplied a summary of the successful run. Individual check logs, screenshots and recordings are unavailable.

## Remaining limitations

Older Android runtime coverage and the deferred PostgreSQL and real backend authentication checks remain open. App data remains local to the installation. An auditable correction flow for confirmed submissions remains deferred. The Day 7 commit and push are pending owner review.
