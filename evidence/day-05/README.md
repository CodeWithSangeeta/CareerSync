# Day 5 local PDF import

Implementation and testing are complete. Manual device testing passed according to the project owner. The Git checkpoint is pending the owner's commit and push.

## Approved plan

The owner asked to “Implement the local resume import foundation using Hilt, Room Database, Storage Access Framework, app-private storage, Coroutines, Flow, ViewModel and Repository architecture.” On approval, they added “Preserve the original PDF bytes” and “Do not allow validation to hang indefinitely.” The approved scope includes initial PDF import, account isolation, recovery, actual Android verification, and a manual checklist. Earlier evidence-audit changes are retained.

## Design and alternatives

- Hilt provides the existing Firebase session and preferences dependencies and the new Room database, DAO, document reader, validator, storage and repository. Activity-bound Credential Manager and file picker interactions remain at the Android UI boundary.
- Room V1 separates owner-qualified resume rows and immutable version rows so later versions can share the same resume identity. A single combined table would make the first import simpler but would attach file metadata to the resume itself. The repository exposes owner-scoped count and library flows. Its internal recovery query reads all committed paths to protect every account's referenced files.
- A 25 MiB streaming cap applies to the actual bytes read, including when a provider omits or misreports the size. The final PDF retains its selected bytes. The app uses generated storage paths, with a hash of the Firebase UID as the account directory. It uses the temporary SAF grant without persisting it.
- The Android PDF parser opens a seekable read-only descriptor in a non-exported isolated service. Header matching alone would accept files with broken structures. The service returns an opening result and a positive page count. The caller has an eight-second timeout and unbinds on success, cancellation, timeout, or service failure. Successful opening does not establish that every object or page is valid.
- File finalization and recovery share one repository mutex. The file is renamed in the same directory before the Room transaction inserts both records. If a failure occurs after finalization, cleanup removes only a confirmed unreferenced file. Recovery can remove abandoned managed paths on the next library activation or import while preserving referenced files. The UI drops an account's selections and results on session change.

## Dependencies and checkpoints

The implementation starts with Hilt 2.58, KSP 2.3.9 and Room 2.8.5. Android retains the Day 4 toolchain. Exact Codex model, reasoning effort and selection rationale were unavailable. No commit or push is authorized for this implementation.

## Deferred verification

The Day 3 PostgreSQL issue and real backend authentication remain deferred. The [physical device checklist](../../docs/resume-import.md) uses synthetic PDFs. Clearing app data or uninstalling can delete the private library.

## Implementation and verification on 2026-12-15

- Hilt runtime and compiler **2.58**, KSP2 **2.3.9**, and Room plugin, runtime, Kotlin extensions, and compiler **2.8.5** built together on Gradle **8.13**, AGP **8.13.2**, Kotlin and Compose compiler **2.3.21**, and JDK **17**. Android compiles and targets API 35 with a minimum of API 23. The release build ran lint vital.
- The Room processor exported [schema V1](../../android/app/schemas/com.sangeeta.careersync.app.data.resume.ResumeDatabase/1.json). Resume rows store the account UID, resume ID, name, optional role, and creation and update timestamps. Version rows store the same account and resume identifiers, a version ID, ordinal, display filename, byte count, private relative path, and import timestamp. The version foreign key includes the owner. Unique indexes enforce the per-resume ordinal and unique storage paths. Reconciliation runs when the library or count first opens or an import begins.
- From the Android directory, ran the checked-in Windows wrapper:

  ```powershell
  .\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:testReleaseUnitTest :app:assembleDebugAndroidTest
  ```

  Final invocation exited 0 with **BUILD SUCCESSFUL in 35s**. Both APKs and the debug instrumentation APK built. The release APK is unsigned. The XML reports show **17 tests passed per JVM variant**, with zero failures, errors, or skips. New regression coverage includes exact bytes, invalid inputs, streaming limit, cancellation, cleanup, and transaction failure including ambiguous commit. Android instrumentation cases compile separately from the JVM suites.
- Inspected both built APKs with Android Build Tools 35.0.0 `aapt.exe dump badging` and `aapt.exe dump xmltree`. Backup is disabled, the PDF parser is isolated and non-exported, and neither APK requests broad storage access. Release denies cleartext. Debug's XML exception is confined to localhost. The manifest also disables cleartext for API 23, where network security XML is unavailable.
- `git diff --check` exited 0 with Git line-ending warnings only. `git check-ignore` confirmed Android local properties, Firebase configuration, the emulator work directory and build outputs are ignored. The backend diff is empty.
- An early build started before the Hilt session dependency holder was in place and stopped at that missing reference. The next build caught unsupported `use` calls for Room and Android PDF objects in device tests. Explicit `try/finally` cleanup fixed compilation. A PowerShell APK inspection initially failed to extract the resource path because array matching did not populate the capture variable. A scalar regular-expression match let the inspection finish.

## Artifacts and repository status

The local APKs are under `android/app/build/outputs/apk/` and JVM XML reports are under `android/app/build/test-results/`. No APKs, screenshots, PDFs, private identifiers, or raw logs were added to evidence. The Day 5 work is in the working tree pending owner review. The starting checkpoint was `5d6820f`. No Day 5 commit or push was made.

## Automated phone verification

ADB installed the debug and instrumentation APKs successfully on the connected Vivo T2x 5G (Android 15, API 35). The runner exited 0 and reported **OK (7 tests)** in **20.176 seconds**. Three Day 5 cases covered exact PDF bytes, real Room persistence and transaction rollback, isolated PdfRenderer opening and rejection, service timeout and disconnect, descriptor cleanup, and UI cancellation, duplicate save prevention and account switching. Four earlier workspace tests also passed. The timeout and disconnect tests simulated callbacks, and the successful import used the actual isolated service. The temporary API 25 emulator remained offline during the device check. No emulator result is counted.

```powershell
& E:/AndroidSdk/Sdk/platform-tools/adb.exe -d install -r android/app/build/outputs/apk/debug/app-debug.apk
& E:/AndroidSdk/Sdk/platform-tools/adb.exe -d install -r android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
& E:/AndroidSdk/Sdk/platform-tools/adb.exe -d shell am instrument -w -r com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner
```

The automated suite used synthetic inputs.

## Owner-reported manual device verification

On 2026-12-16, the project owner reported that all Day 5 manual test cases passed on a Vivo T2x 5G running Android 15 (API 35). The application worked as expected, and the owner encountered no issues during the run. This is the owner's overall result for the [Day 5 checklist](../../docs/resume-import.md#physical-device-checklist). No per-case observations, screenshots, or recordings were supplied for this run.

Older Android runtime coverage remains open because the API 25 emulator stayed offline. The PDF validation limitations and deferred backend verification recorded above still apply.
