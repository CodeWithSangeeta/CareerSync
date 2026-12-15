# Day 1 implementation and verification

Date recorded: 2026-12-04 (Asia/Calcutta).

## Decisions

- Android uses JDK 17, Gradle 8.9, AGP 8.7.3, and Kotlin 2.0.21. The Compose compiler plugin matches Kotlin. Activity Compose 1.9.3 supplies the activity bridge, and Material 3 1.3.1 supplies the UI components. Compile and target SDK are 35 and minimum SDK is 23. Versions were selected from the local tool and dependency inventory, pending an end-to-end build.
- Backend uses JDK 17, Gradle 9.3.1, Spring Boot 4.1.1 with its dependency BOM, and Kotlin 2.3.21, which matches the BOM. Spring MVC serves the health route, and Kotlin reflection supports Kotlin integration. A controller suffices for the single route. The application binds to loopback for local development.
- The independent Gradle wrappers let each app select its own toolchain. The recruiter web directory is a documentation scaffold. PostgreSQL will run locally through Docker Compose, with integration planned for Day 2.
- The Android manifest disables backup and has no network permission. Later publishing must send only the explicitly selected resume version and necessary publication metadata.

## Environment and observed results

- Git inspection found a clean `main` at `00c29d3` before implementation.
- PowerShell `Test-Path -LiteralPath` confirmed on two checks that the preferred SDK path, `E:\Android\Sdk`, is absent. The fallback `E:\oppia-env\Android\Sdk` contains Platform 35 and Build Tools 34.0.0. Its conventional `platform-tools\adb.exe` path is absent. ADB was found separately on PATH.
- From temporary bootstrap projects, cached Gradle ran `--offline wrapper --gradle-version 8.9 --distribution-type bin` and `--offline wrapper --gradle-version 9.3.1 --distribution-type all`. Both wrapper tasks succeeded after escalation. The initial sandboxed attempts could not load `native-platform.dll`.
- PowerShell `Get-Item android/gradlew.bat,backend/gradlew.bat` confirmed both Windows wrapper filenames. The invocation within each project is `.\gradlew.bat`.
- `git check-ignore -v` matched all representative probes for generated files, local settings, credentials, signing keys, and private documents.

## Follow-up verification

The user approved using the shared Gradle cache and the existing SDK. Commands below used that cache in offline mode. Android was run with `ANDROID_HOME=E:\oppia-env\Android\Sdk`.

| Check | Command from the component directory | Result |
| --- | --- | --- |
| Android debug build and unit-test task | `.\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest` | Failed before task execution. AGP reported that Build Tools 34.0.0 lacks Windows `aapt.exe`. No APK or unit-test result was produced. |
| Backend starter build | `.\gradlew.bat --offline build` | Passed in 1m 20s and produced `backend/build/libs/careersync-backend.jar`. The test task reported `NO-SOURCE` on this run, which preceded the new tests. |
| First follow-up backend build with automated test | `.\gradlew.bat --offline build` | Approval for this initial follow-up was declined. See the final backend verification below for the completed run. |
| Backend startup and health smoke test | `java -jar backend/build/libs/careersync-backend.jar --server.port=0`, then `Invoke-WebRequest -UseBasicParsing http://127.0.0.1:65504/api/health` | Passed with approved loopback access. Tomcat started on port 65504, and the request returned HTTP 200 with `{"status":"UP"}`. The process was stopped after verification. The initial sandboxed attempt failed to open a loopback connection. |
| Android device launch | `.\gradlew.bat :app:installDebug` and `adb shell am start -n com.careersync.app/.MainActivity` | Pending a build and an attached device or running emulator. |

The Android test class checks that the merged debug manifest disables backup and omits the Internet permission. The backend integration test starts Spring Boot on an ephemeral loopback port and asserts HTTP 200, JSON content type, and the expected response body. Both use JUnit 4.13.2, whose JAR was present in the shared cache.

The approval request to download Google's Windows Build Tools 34.0.0 into an ignored CareerSync SDK directory was declined. The shared SDK and external projects were left untouched. `git check-ignore -v .android-sdk/build-tools/34.0.0/aapt.exe` confirmed the proposed workspace-local SDK directory is ignored.

## Windows SDK follow-up

The user identified `E:\AndroidSdk\Sdk` as the existing Windows SDK. Its installed platforms are 21, 33, 34, 35, 36, 36.1, and 37.0. Build Tools versions 34.0.0, 35.0.0, 35.0.1, 36.0.0, 36.1.0, and 37.0.0 contain Windows `aapt.exe` (MZ header), `aapt2.exe`, and `zipalign.exe`. Platform 35 includes `android.jar`.

CareerSync now selects that SDK through `sdk.dir=E:/AndroidSdk/Sdk` in `android/local.properties`. `git check-ignore -v -- android/local.properties` matched the ignore rule, and `git status --short --ignored -- android/local.properties` reported `!!`. No SDK packages or duplicate SDK were needed.

From `android/`, `.\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest` passed SDK validation and failed at `:app:checkDebugAarMetadata` because the shared cache lacks several AndroidX dependencies, including Compose Runtime 1.7.0 and Lifecycle 2.6.1. Gradle also reported a nonfatal SDK metadata XML version warning.

With network access approved, `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest` resolved the missing Maven dependencies and passed in 3m 26s. Gradle packaged `android/app/build/outputs/apk/debug/app-debug.apk` (8,736,410 bytes). It reported a nonfatal native symbol stripping warning and packaged the affected library as-is. After making the test manifest path explicitly non-null, the offline command passed in 8s. The JUnit XML reported 2 tests, 0 failures, 0 errors, and 0 skipped. Device installation and launch were outside this verification run.

## Final backend verification

- The first offline `.\gradlew.bat --offline build` stopped at `:compileTestKotlin` because the cache lacked Hamcrest Core 3.0. An approved `.\gradlew.bat build` resolved that dependency and exposed a Kotlin compile error for the nullable Spring web server reference. The test now checks that the server is present before reading its port.
- The final `.\gradlew.bat --offline build` from `backend/` passed in 34s. The JUnit XML recorded 1 test, 0 failures, 0 errors, and 0 skipped. The test made a live HTTP request and checked the status, content type, and body.
- From `backend/`, `java -jar build/libs/careersync-backend.jar --server.port=0` started the packaged Spring Boot application on loopback port 60051. `Invoke-WebRequest -UseBasicParsing http://127.0.0.1:60051/api/health` returned HTTP 200 with the exact body `{"status":"UP"}`. The process was stopped after the check.
- No blockers remain for the Day 1 acceptance criteria. Android device installation and launch were outside the verification scope.

## Checkpoint and audit notes

- [Planning and implementation prompt excerpts](../prompts.md). The project owner approved the plan and changed the endpoint to `/api/health`, the web directory to `web/`, and the evidence location to `evidence/day-01/`. The owner later identified the correct Windows Android SDK.
- In the Day 2 brief, the project owner reported that Day 1 installation and visual verification were complete. The device, OS version, steps, and screenshot are unavailable in the audited material. This later report is separate from the earlier automated run above.
- Git checkpoint on 2026-12-04 is [`a9a6146690dcb7ff414ed204baae3e84eee08e65`](https://github.com/CodeWithSangeeta/CareerSync/commit/a9a6146690dcb7ff414ed204baae3e84eee08e65).
- Separate Gradle wrappers were chosen over a shared root build for toolchain independence. A small health controller provided the one required endpoint. Actuator was considered for future operational checks.
- The historical build and health outputs are summarized above. A preserved Day 1 APK, raw test report, or screenshot was unavailable in the audited evidence.

The assistant operated as Codex. The exact model identifier, reasoning effort, and reasons for those selections are unavailable.
