# Day 4 Android workspace

Verification completed on 2026-12-10 (Asia/Calcutta).

## Approved plan and implementation

The Day 3 checkpoint was verified at `58a0418` on a clean `main`. The Android application ID remains `com.sangeeta.careersync.app`.

- Build a midnight navy and mint Material 3 theme with shared headings, panels, actions, status messages, and drawn icons. Keep screens scrollable and adapt the Home counters to compact widths and larger text.
- Add platform splash and lifecycle-aware startup navigation. The route is determined by the persisted onboarding flag, Firebase restoration, and profile setup state. The workspace offers four bottom destinations and retains selected-tab and scroll state via Navigation Compose.
- Keep the Firebase session independent from account backend verification. Credential Manager remains the Google provider, and explicit sign-out clears its state. A rejected token after one refresh, missing URL, and service outage have separate statuses. Only Firebase invalid-user results end the session automatically.
- Store onboarding and optional profile details in Preferences DataStore. Profiles are scoped by a hash of the Firebase UID. On account changes the UI verifies the loaded profile belongs to the active session and discards the prior navigation graph. Backend state resets and in-flight results are discarded on account changes.
- Use activity ViewModel factories for dependency injection. Session, preferences, and the account request are injectable for tests. Hilt and Room are deferred.
- The existing backend API, release network policy, backup setting, and package ID stay in scope as compatibility checks. The actionable Home button navigates to Resumes, and the UI explains that importing is planned.

## Dependency resolution

`gradlew.bat :app:dependencies --configuration debugRuntimeClasspath` resolved Navigation Compose 2.8.9, Preferences DataStore 1.1.7, Core SplashScreen 1.0.1, and Lifecycle Runtime Compose 2.8.7. Android retains Kotlin and the Compose compiler 2.3.21, AGP 8.13.2, Gradle 8.13, JDK 17, min SDK 23, and compile and target SDK 35. Firebase Authentication remains on BOM 34.19.0 and Auth 24.2.0.

Test dependencies are JUnit 4.13.2, coroutines-test 1.9.0, Compose UI Test 1.7.8, AndroidX Test JUnit 1.2.1, and AndroidX Test Runner 1.5.0.

## Change inventory

| Area | Files |
| --- | --- |
| Android entry point and configuration | `android/app/build.gradle.kts`, `AndroidManifest.xml`, `MainActivity.kt`, `themes.xml`, `ic_splash.xml` |
| Session and local state | `auth/SessionViewModel.kt` replaces `auth/AuthViewModel.kt`. Added `data/local/WorkspaceStore.kt` and `navigation/WorkspaceViewModel.kt`. |
| Navigation and UI | `navigation/CareerNavigation.kt`, `ui/theme/CareerTheme.kt`, `ui/components/Components.kt`, `feature/onboarding/OnboardingScreen.kt`, `feature/signin/SignInScreen.kt`, `feature/profile/ProfileScreens.kt`, `feature/workspace/WorkspaceScreens.kt` |
| Tests | `DayFourStateTest.kt`, `WorkspaceStoreTest.kt`, `CareerFlowTest.kt`, and `WorkspacePersistenceTest.kt` |
| Documentation | `README.md`, `docs/architecture.md`, `docs/firebase-authentication.md`, `docs/roadmap.md`, `docs/android-workspace.md`, and this evidence file |

## Debugging record

- The first full build exposed a Windows JVM fixture failure when Preferences DataStore attempted to replace an existing file using `File.renameTo`. Trying the Okio path factory still selected Android's file storage in the Windows JVM. The JVM test now checks the repository against a Preferences double. A separate Android test opens and reopens a disposable real DataStore file.
- An isolated Android 35 emulator reached ADB transport but did not complete system boot within the allotted probes. Its settings and test data were kept separate from the connected device.

## Build and automated results

- From `android/`, `.\gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease :app:testReleaseUnitTest :app:assembleDebugAndroidTest` passed. The final rerun took 19 seconds. JUnit XML recorded 10 tests each in Debug and Release, with zero skipped tests, failures, or errors.
- The debug APK and unsigned release APK retain `com.sangeeta.careersync.app`, min SDK 23, and target SDK 35. AAPT inspected the actual packaged network configurations. Release had only the cleartext-denying base configuration. Debug permits cleartext only for `localhost`. The manifest continues to deny legacy cleartext and Android backup.
- State tests cover startup routing, restored login through backend errors, unconfigured and rejected verification, token refresh, confirmed invalid Firebase sessions, account switching, Credential Manager cleanup, and repository preference isolation. The existing account transport and manifest tests passed in both variants.

## Physical-device automated results

- On an authorized Android API 35 phone, `adb -d install -r` installed the debug APK and `adb -d install -r -t` installed the instrumentation APK. No data-clear command or system display setting change was used.
- `adb -d shell am instrument -w -r com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner` reported `OK (4 tests)` in 13.827 seconds. The suite covered onboarding progression and skip, saved Compose state, system Back, profile entry and re-entry, offline navigation and backend retry, a compact 320 × 568 dp composition at 160% font scale, and reopening an actual Android Preferences DataStore file.
- The automated tests used synthetic Firebase and backend doubles. The separate owner-reported manual checks below cover the splash and real Google Sign-In.

## Manual device verification

The project owner reported successful manual testing on a **Vivo T2x 5G running Android 15 (API 35)**.

| Check | Owner-reported result |
| --- | --- |
| App launch | The app logo and splash appeared, followed by a smooth transition to the sign-in screen. |
| Google Sign-In | Account selection and Google authentication succeeded. |
| Profile setup and Home | Entering a name completed profile setup and led to the Home dashboard. |
| Bottom navigation | Home, Resumes, Applications, and Profile all opened through their tabs. |
| Sign-out and account switching | Sign-out from Profile succeeded. The owner then signed in with another Google account. |
| Onboarding persistence | Onboarding did not repeat on subsequent sign-ins. |

The owner reported smooth UI and navigation with no issues during these checks. This manual report does not cover backend authentication or TalkBack. No screenshots or screen recordings are archived for this run.

## Deferred verification

Day 3 device-to-backend verification is still open. The project owner reported PostgreSQL password authentication error SQLSTATE `28P01`. Resolve the connection and verify real protected `/api/me` access and stable UUID before implementing cloud publishing. The Day 4 isolated tests use test doubles and do not establish real Firebase-to-backend verification.

## Project owner review and Git checkpoint

- The project owner approved the navigation, DataStore storage, account isolation, manual dependency injection, and design direction. They required the Day 3 checkpoint before Day 4 edits and subsequently confirmed that the Day 4 implementation and testing were complete and that they committed and pushed the changes.
- Git records the Day 4 checkpoint at [`5d6820fb9fda94d794bcf84393125786867f1ba2`](https://github.com/CodeWithSangeeta/CareerSync/commit/5d6820fb9fda94d794bcf84393125786867f1ba2), committed 2026-12-10 at 01:12:28 IST. During this audit, `git ls-remote --exit-code origin refs/heads/main` returned the same hash, as did local `HEAD` and `origin/main`.
- The owner later confirmed the device model and specific successful checks in the manual verification section above. Keyboard and TalkBack remain outside that manual report. [Physical-device checklist](../../docs/android-workspace.md#physical-device-checklist)
- [Planning and implementation prompt excerpts](../prompts.md). Manual injection was chosen over introducing Hilt for this small dependency graph. Preferences DataStore fits the small set of local values. Room is reserved for later structured records.

## Available artifacts

The audit found the following ignored build outputs in the local checkout. The SHA-256 values identify the bytes present at audit time. These are local build outputs and are not published downloads or attestations of a clean checkout build.

| Local artifact | SHA-256 |
| --- | --- |
| `android/app/build/outputs/apk/debug/app-debug.apk` | `2cf364ae79c620c804e4b5377a34ba19d43e17657aa5340e8c565af89e0845eb` |
| `android/app/build/outputs/apk/release/app-release-unsigned.apk` | `a3908fc5102694cf0011d867e6050ad27fca680011d7d61754fc41c3e0166bf0` |
| `android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `73b0b49f4af5771f8a199247bbcf33f01a7daab5740f3c8ffd7d4e6413478bf8` |

The local JUnit XML under `android/app/build/test-results/` still reports 10 passing tests for each variant. The instrumented result is preserved as a summary above. No Day 4 screenshot or recording was found in the repository.

The assistant operated as Codex. The exact model identifier, reasoning effort, and reasons for those selections are unavailable.
