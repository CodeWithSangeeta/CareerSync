# Day 6 local PDF preview and version management

## Closeout confirmed in the Day 7 brief

The owner reported that the manual rapid-scroll preview retest passed and that Day 6 was committed and pushed. Local `main` and `origin/main` both resolved to `cfd54815022b0d22355b2236882d9557b1e3be73` at Day 7 inspection. Earlier pending statements below describe the status at those earlier checkpoints. The original Day 5 library upgrade, independent manual byte comparison after metadata editing, older Android runtime coverage and quantitative preview measurements remain unverified.

The owner approved the plan and required an in-place upgrade that preserves Day 5 PDFs, an isolated preview renderer, immutable versions, and rejection of stale callbacks after an A → B → A switch. The starting commit is `acc1957`, which matched local `origin/main` at inspection. The owner reported pushing Day 5.

The approved design uses an additive Room migration, an owner-scoped version transaction and shared import pipeline, a bounded isolated renderer with descriptor-based IPC, a dedicated FileProvider cache, and a Storage Access Framework destination. The owner deferred the visual redesign, PostgreSQL recovery, and cloud functionality.

Exact session model identifier, reasoning effort, and selection rationale are unavailable.

## Owner brief and implementation decisions

The owner asked to “Implement complete local resume preview and version management.” In the approval they specified, “Existing Day 5 resumes and PDF files must remain accessible after an application upgrade without uninstalling or clearing application data.” They also required selected-version export, bounded rendering and protection against stale callbacks after signing back into the same UID.

- Room V2 adds nullable `resume_versions.notes`. Its explicit `ALTER TABLE` migration keeps V1 rows, identifiers, file paths, indexes and constraints. The Room Gradle plugin exports V2 and packages the historical schema for instrumentation. Both APK variants retain the application ID and use version code 2.
- The existing Hilt, Day 5 import, SAF reader, private storage and reconciliation paths are reused. The repository's mutex coordinates recovery and finalization. The database transaction independently serializes ordinal allocation, insertion and modification time. The unique index enforces owner, resume and ordinal uniqueness. The original bytes and resume count are preserved.
- A separate non-exported isolated service opens a read-only seekable descriptor. Rendering uses a single worker and one request at a time. The binder passes descriptors and control metadata. The app reads a unique pipe while the service writes dimensions and scanlines, validates frame size before allocation and requires EOF after the expected payload. Polling checks cancellation during a stalled read. Open and render have individual eight-second deadlines. A hung isolated process can be terminated on unbind.
- The Compose preview requests visible pages and caches up to 16 MiB of page bitmaps. Each frame is limited to 2,048 px per edge and 2 million pixels. The renderer and in-flight client frame use additional transient memory. This trades fine detail at high zoom for a fixed application-side pixel budget. Keeping the renderer in-process would simplify bitmap transfer, but would give the PDF parser the app's permissions. A dedicated preview service also keeps the existing one-shot validator independent.
- The active Firebase account generation and a per-visit identity gate queries and callbacks. The Sharesheet gets a read-only grant to a single selected-version copy under `cache/resume-share/`. Copies become eligible for cleanup after 24 hours on startup or the next share. A direct provider grant to the persistent resume tree would keep a smaller copy count, but would include the private library within the provider's configured roots. Download streams the selected original through SAF. A receiving app can retain bytes, and a destination provider can retain partial bytes after a failed transfer.
- Production and test dependency versions are unchanged. Android continues to use Room 2.8.5, Hilt 2.58, KSP2 2.3.9, Kotlin 2.3.21, AGP 8.13.2, Gradle 8.13 and min SDK 23.

## Automated checks and debugging

From `android/`:

```powershell
.\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:testReleaseUnitTest :app:assembleDebugAndroidTest
```

- The default sandbox run failed opening the existing shared Gradle wrapper lock file for writing. The same command ran with approved access to the existing cache. An instrumentation compile later rejected inferred heterogeneous SQL bind arguments in the V1 fixture. An explicit `arrayOf<Any>` fixed the fixture. Room's existing schema asset task made a separate Android test asset source directory unnecessary.
- The full command finished successfully in 55 seconds. Debug, unsigned release and debug instrumentation APKs built. Both JVM suites passed 19 tests with no failures, errors or skips. Release lint vital ran.
- An independent Python SQLite smoke check created the historical schema from the exported V1 JSON and inserted a synthetic version row. It applied the SQL from the migration and verified that the row survived with nullable notes and that table, foreign key and index metadata matched the fresh V2 export. The instrumentation APK contains the historical V1 schema. The Android migration test additionally opens the upgraded Room database and checks the synthetic PDF file and concurrent writes.
- Build Tools 35.0.0 `aapt dump badging`, `dump xmltree` and `dump --values resources` confirmed API 23 minimum, both parsers non-exported and isolated, the provider non-exported with a single share cache root, backup off, no broad storage permissions, and release cleartext denied. Debug's XML exception remains local to localhost.

## Change inventory

- Android configuration, manifest, app startup and navigation. Added the preview service and isolated client, and a narrowly scoped provider and share/export implementation.
- Extended resume DAO, repository, Hilt bindings, and library UI. Added details UI and ViewModel, and an account generation in the existing session model.
- Exported `2.json` alongside the unchanged V1 schema. Added JVM filename/provider checks and instrumentation for migration, version concurrency, previous bytes, selected export, rendering and account switches.
- Updated architecture, roadmap and evidence index. Added the [upgrade and physical-device checklist](../../docs/resume-versions.md). No app data or APK is stored in evidence.

## Deferred checks

ADB initially reported the Vivo offline, including after `adb -d reconnect`. The temporary API 35 emulator registered with ADB, but its boot-property shell probe did not finish. After the USB connection recovered, ADB reported API 35 and installed both APKs with `adb -d install -r`. The first `adb -d shell am instrument -w -r com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner` ran 14 cases in 25.706 seconds. Thirteen passed, including the Room migration and selected PDF export. The scroll-and-zoom test rendered page 8, then failed the page counter visibility assertion. The counter now has a separate line above the zoom controls.

The owner’s manual upgrade and walkthrough are separate from automated verification. Runtime behavior on older Android releases remains unverified. The deferred PostgreSQL and real backend authentication checks remain open. Day 6 has no commit or push.

The final layout build succeeded in 3 minutes 23 seconds, including both JVM test tasks. Both rebuilt APKs installed. On the first run of the rebuilt suite, ten cases passed, including migration, export, account isolation and the non-UI renderer checks. All four Compose cases reported that no Compose hierarchy was available, including the three unchanged cases that passed in the earlier run. The phone needed to remain unlocked for UI verification.

An isolated rerun reproduced the exact page-counter assertion after successfully rendering page 8. A partially visible previous page can still be the first visible item, so the test now asserts the rendered page and total page count independently. The final app build passed in 1 minute 27 seconds, including both JVM tasks. The final instrumentation run again passed the ten non-Compose cases. The four Compose cases could not find a Compose hierarchy. The final end-to-end scroll and zoom check and its performance assessment remain pending.

## Follow-up on the Vivo

The owner made the Vivo T2x 5G available again. `adb -d get-state` returned `device`, the device reported API 35, and the window policy showed `SCREEN_STATE_ON` with the keyguard hidden. The four pending cases ran on the already-installed APKs with no code or assertion changes.

```powershell
$classes = 'com.sangeeta.careersync.app.CareerFlowTest,com.sangeeta.careersync.app.PdfPreviewDeviceTest#realPreviewScrollsAndZoomsAcrossMultiplePages'
adb -d shell am instrument -w -r -e class $classes com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner
```

The runner reported `OK (4 tests)` in 13.172 seconds. Offline workspace and back-stack restoration, onboarding and system Back, compact large-text profile navigation, and multipage preview scroll and zoom all passed. The results point to the foreground device test environment as the likely cause of the earlier missing hierarchy. No ADB transport error occurred during this rerun, and the precise earlier screen or activity state was unavailable. Together with the preceding ten non-Compose passes, all 14 cases now have passing results across the two runs. Manual upgrade verification with the owner's existing library and quantitative preview performance measurement remain open.
## Owner manual verification and preview fix

The owner reported passing single-page and multipage preview, zoom, reopening PDFs, version creation, notes, latest-version identification, version history, metadata editing, unchanged Home resume count, sharing latest and previous versions, selected-version downloads, download and import cancellation, invalid PDF rejection, account isolation, restart persistence, and operation with Spring Boot stopped. Name and role edits appeared in the library as parent-level metadata. Exact byte preservation after editing remains manually unverified. The previous automated byte checks still apply.

Day 5 and Day 6 manual testing used different devices. The previous device’s resumes did not appear when signing in with the same Google account, as expected for local-only storage. The automated Room migration passed. Manual in-place upgrade against the existing Day 5 library remains unverified.

Rapid scrolling briefly showed black where new pages were loading. The code path for cache misses drew a text label on a transparent page container, exposing the dark viewer background until a bitmap arrived. The renderer initializes completed frames with white. The fix gives each waiting page an opaque white page surface and a loading label. Zoom reuses the same page’s cached bitmap while a fresh resolution renders, and obsolete-width responses are discarded. Requests remain visible-page-first and use the existing cache budget. Prefetch was deferred because it would compete for the single rendering worker during flings. The owner’s rapid-scroll retest remains pending.

After the fix, `.\gradlew.bat --offline :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebugAndroidTest` passed in 2 minutes 47 seconds. Both APKs were installed on the Vivo using `adb -d install -r`. The targeted `adb -d shell am instrument -w -e class com.sangeeta.careersync.app.PdfPreviewDeviceTest com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner` reported `OK (4 tests)` in 8.249 seconds. This verified the existing multipage scroll and zoom regression and renderer lifecycle checks. Visual confirmation of the loading transition remains pending with the owner.
