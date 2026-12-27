# Day 14 · Android visual refinement

The owner requested “a UI-only redesign” and “Preserve all existing functionality, including less frequently used actions.” The baseline was clean at 94e95b3. Reviewed the architecture, Day 13 production evidence, navigation, screen state and callbacks before editing.

## Design

- CareerTheme, Components, MainActivity system bar color, themes.xml and ic_splash.xml align the splash, onboarding, sign-in and workspace with the dark teal and mint palette. The stacked document illustration uses Compose Canvas. Status badges animate only their background color.
- WorkspaceScreens uses real counts and a responsive layout. Removed static activity and update placeholders because the Home state has no activity feed.
- ResumesScreen and ResumeDetailsScreen give documents and the latest local version stronger visual hierarchy. JobScreens highlights application status and the original submission. ProfileScreens distinguishes verified and unavailable states.
- CloudPublication uses clearer publishing and rollback labels, selected recipient backgrounds, current-version badges and a chronological display in the existing server order. The confirmation, authorization, request and callback logic remains intact.

## Verification

From android, the pre-edit `./gradlew.bat --offline :app:testDebugUnitTest` succeeded with cached results. After edits, `.\gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease "-PcareersyncBackendUrl=https://careersync-2c6w.onrender.com/api/me" -PcareersyncDemoSigning=true` passed all 20 JVM tests with zero skipped. Both APKs and release lint passed. The compiler reported an existing unnecessary safe call in JobScreens.

SDK apksigner confirmed the release signature matches the local debug APK. DEX inspection confirmed the public HTTPS account endpoint and absence of the localhost account URL. AAPT reported version 3 without a debuggable flag. The existing debug configuration remains local. ADB initially failed to start in the sandbox. An authorized check found the connected device. `adb install -r` succeeded and MainActivity launched. No uninstall or data clearing. The device was initially locked.

The existing CareerFlowTest expects the exact offline message. Restored that copy before instrumentation and rebuilt with `:app:assembleDebugAndroidTest` added to the command above. All builds passed and the final release signature and URL were rechecked. Installed the test APK with `adb install -r -t` and the debug APK with `adb install -r`. Ran `adb shell am instrument -w -r com.sangeeta.careersync.app.test/androidx.test.runner.AndroidJUnitRunner`. Of 16 tests, 11 passed and five failed with “No compose hierarchies found in the app”. The lock screen was in focus before and after the run. This prevents visual inspection and is a likely cause, pending an unlocked rerun. Restored the signed HTTPS APK in place and launched it successfully.

### Unlocked rerun

The owner unlocked the device. ADB confirmed CareerSync was resumed, the device was awake and keyguard was off. Reinstalled the debug APK in place and ran the same runner with `-e class com.sangeeta.careersync.app.CareerFlowTest,com.sangeeta.careersync.app.JobListDeviceTest,com.sangeeta.careersync.app.PdfPreviewDeviceTest#realPreviewScrollsAndZoomsAcrossMultiplePages`. Result **OK (5 tests)**. The three navigation, onboarding and compact large-text checks, job list search/filter/archive check and PDF scrolling/zoom check passed without changes to source or assertions. Across both runs all 16 tests passed at least once. The change in device state supports the lock-screen explanation, though it does not isolate the cause conclusively.

Restored the release APK with `adb install -r` and launched MainActivity. Compared the installed base.apk SHA-256 from ADB with the local signed HTTPS APK using Get-FileHash. They matched. No data clearing or uninstall.

Physical device inspection was partial. ADB reported a 1080 × 2400 display at font scale 1.0. The visible app hierarchy showed separate, non-overlapping bounds for the inspected clickable controls. The device returned to keyguard before the Home screenshot could be captured. Visual review of the full screens remains pending.

## Final compact controls

The owner requested “group related secondary actions into compact icon toolbars or action rows” while preserving security explanations and callbacks. Reviewed the five successful unlocked reruns above before changing presentation. Components.kt adds lightweight Canvas icons and a shared 48 dp icon button with a tooltip and spoken label. ResumeDetailsScreen.kt and JobScreens.kt group preview, share and download, with version-specific labels. CloudPublication.kt groups copy, share and revoke, shortens the link explanation and keeps destructive actions explicit. ProfileScreens.kt pairs edit and retry with icons. Zoom retains its visible labels for clarity and the existing Compose text selectors. No changes to tests, protected logic or signing.

The first build flagged an ambiguous canvas size reference. Qualified it with this.size. Full release lint flagged PropertyEscape in ignored android/local.properties. Escaping only the drive separator was insufficient. Escaping the drive and directory separators retained the same SDK location and cleared the error.

From android, ran `.\gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintRelease :app:assembleRelease "-PcareersyncBackendUrl=https://careersync-2c6w.onrender.com/api/me" -PcareersyncDemoSigning=true` and repeated `./gradlew.bat --offline :app:lintRelease :app:testDebugUnitTest`. Debug, test and HTTPS demo APKs built. JVM XML results showed 20 tests, zero failures or skips. Release lint finished with zero errors, 22 warnings and two hints. The full device runner above returned **OK (16 tests)** in one run. Restored the signed HTTPS APK using adb install -r. The installed SHA-256 matched the build, apksigner confirmed the debug signer match, AAPT confirmed no debuggable flag, and DEX inspection confirmed the HTTPS endpoint without the localhost account URL. Git diff --check passed.

The owner reviewed the earlier redesign favorably. The final build launched, but a different app was in the foreground during the screenshot attempt. No screenshot captured. Direct visual review of the final toolbar and manual production checks remain pending.

## Manual regression checklist

Day 13 results are historical. The following Day 14 checks await owner verification.

1. Confirm existing local resumes, versions and applications remain accessible.
2. Sign in with Google and verify account selection.
3. Check Profile verification and retry after a cold start.
4. Publish a synthetic PDF and confirm the upload dialog.
5. Create a general link and check copy and share.
6. Create an application link and verify the originally submitted version.
7. Open both HTTPS links anonymously on a second device.
8. Check thumbnail, preview, download and original PDF.
9. Add V2 and update one recipient. Verify the unchanged URL and untouched recipient.
10. Roll back from publication history and verify the earlier PDF.
11. Revoke a test link and check its page and PDF endpoints return 404.

Also inspect splash, onboarding, compact screens, large text, keyboard, TalkBack, back navigation, loading and disabled states. No screenshots added. Exact model, reasoning effort and selection reasons unavailable. No staging, commits or pushes.
