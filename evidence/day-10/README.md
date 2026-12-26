# Day 10 selective publication updates

The owner requested that candidates be able to explicitly update selected permanent links and restore an earlier version without changing the URL. Starting commit `f10b93c`. Exact model identifier, reasoning effort and selection rationale were unavailable.

Flyway V4 adds append-only history. Existing links receive a baseline event at migration time because earlier timestamps were unavailable. Owner-qualified lookups and an owner row lock protect selected mappings. Expected version checks reject stale conflicting selections. Idempotent repeats add no history when the mapping already points to the target. The original application version is never modified. Existing durable object reservation and storage cleanup paths are shared by publication and update.

[API and manual workflow](../../docs/cloud-publishing.md)

## Owner verification

The owner recorded 45 of 53 initial checklist checks. They confirmed initial publication of a general link and two application links. Importing V2 left all three links on V1. Selecting the general and Google links moved them to V2 while Microsoft stayed on V1. All URLs remained stable. Individual rollback, history, selected-link revocation and persistence after reopening Android worked. Dedicated concurrency testing remains open.

The backend command `gradlew.bat --offline :bootJar :test` passed all five integration tests. The live Supabase smoke test was skipped by default. The expanded HTTP case verified individual and combined updates, stable URLs, stored PDF reuse, rollback, original PDF retention, escaped notes, cross-account rejection and storage failure recovery. The migration case exercised V1 through V4. Concurrent publication mapping changes use the same owner lock, but a dedicated racing-update case was not run.

Android `gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest` passed all 19 JVM tests. The instrumentation APK built, and both APKs installed in place. The connected phone passed all 16 existing instrumentation tests in 25.031 seconds. A real-account publication update and rollback walkthrough remains open.
