# Day 8 cloud publishing

The owner requested an end-to-end publishing phase with Day 9, chose the Supabase Free S3-compatible service and required a private bucket, explicit PDF selection and no automatic synchronization. The starting commit was `7c600d4`. Exact model identifier, reasoning effort and selection rationale were unavailable.

- The backend uses an S3 adapter behind a three-operation storage interface. The launcher loads an allowlisted external configuration file while inheriting Firebase settings and preserving its existing PostgreSQL setup.
- Flyway V3 adds owned published versions and permanent link mappings. A committed pending reservation makes an interrupted storage operation retryable. An owner transaction serializes link creation and publication. A content digest rejects different bytes for an existing version. Failed storage calls attempt cleanup only for the unpublished key.
- The backend checks media type, the configured storage ceiling capped by the Android limit, PDF signature, PDFBox parsing and a readable page. The original bytes are stored. The 25 MB provider limit is applied as 25,000,000 bytes, below the Android 25 MiB limit.
- Android exposes cloud actions on version rows after backend verification. Publication requires explicit confirmation and an owner-scoped private file lookup. The existing local workflows have no cloud dependency.

[Configuration, API and manual checklist](../../docs/cloud-publishing.md)

## Observed verification

- From `backend/`, `.\gradlew.bat --offline --max-workers=2 :bootJar :test` built the executable JAR and passed all five PostgreSQL integration tests. The live storage test was skipped by default. The first compile caught a missing escaped Spring property placeholder, and the first test compile caught a nullable web-server reference and a missing assertion import. These were corrected before the passing run.
- `.\start-local.ps1 -StorageSmokeTest` ran the separate live Supabase case and passed with zero failures, errors or skips. It used a uniquely named synthetic PDF, compared retrieved bytes to the original, checked anonymous access against the public object route, and successfully deleted the synthetic key.
- From `android/`, `.\gradlew.bat --offline --max-workers=2 :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest` built the debug and instrumentation APKs. All 19 Android JVM tests passed. ADB reported no connected device, so the instrumentation APK was not run.
- The existing Day 7.5 backend still returned health 200. Its Firebase launch configuration was unavailable in the diagnostic shell, so the live service was left running. Manual Firebase-backed publication on the new build remains open.
