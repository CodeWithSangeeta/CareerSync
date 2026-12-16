# Resume preview and versions

Tap a resume in the library to see its details and version history. **Preview resume** opens the latest local version. To open, share, or download an older PDF, use the actions on its history entry. **Add new version** accepts a PDF up to 25 MiB and optional notes. **Edit resume details** changes the resume name or target role.

PDF files and metadata remain on the device by default. Sharing sends a copy to the app you choose. The recipient may keep its own copy. The temporary Sharesheet copy is eligible for cleanup after 24 hours, during app startup or the next share. Android may also reclaim app cache. Download uses the system save picker, so the destination may be a cloud-backed provider you choose. If a provider fails or the export is interrupted, it may retain an empty or partial file. The app cannot retract bytes already received by another application or provider.

## Physical-device checklist

Use the Vivo T2x 5G on Android 15 (API 35) with two test Google accounts and synthetic PDFs. Leave Spring Boot stopped.

| Check | Expected result |
| --- | --- |
| Upgrade in place | Before upgrading, note a known Day 5 resume and its filename or size. Install the Day 6 APK over the existing installation with the same signing key, for example with `adb -d install -r app/build/outputs/apk/debug/app-debug.apk` from `android/`. Keep installed app data. On launch, the Day 5 resume appears with its original name, role and Version 1 PDF. |
| Details and history | Tap a library row. Confirm original creation date, modified date, latest label, filename, size, and one version after upgrade. Back returns to the library. |
| Preview and performance | Preview single-page and multipage PDFs. Scroll rapidly between distant pages, zoom in twice, pan horizontally, zoom out, navigate back and reopen. Check for a responsive UI, correct page numbers, and correct selected pages. Record any slow page or visual defect. |
| Add versions | Cancel the picker and then cancel a filled form. Confirm neither changes history. Add two distinct valid PDFs with optional notes. Confirm 3, 2, 1 ordering, updated modified time, one parent resume, and unchanged Home count. Check a repeated Save tap produces one version. |
| Invalid imports | Try empty, oversized, mislabeled, truncated, and password-required PDFs. Verify a useful error and unchanged committed history. Reopen Version 1 afterward. |
| Metadata | Edit the name and target role, then clear the role. Check updated details and library, with the same history entries and original PDF bytes. |
| Share selected version | Share Version 1 while Version 3 is latest. Use a test recipient to confirm the read opens with the expected original document and a filename ending in `-v1.pdf`. Confirm the receiver can still open it after returning to CareerSync. |
| Save selected version | Download Versions 1 and 2 to separate local files. Compare their hashes with the corresponding source fixtures. Cancel a save and, if available, try a provider that refuses a write. Confirm the app never reports success for a failed write. |
| Account isolation | Create a version under A. Open a picker or export for A, then sign out or switch accounts. Verify B cannot see A’s library, files, or preview. Return to A and check that stale results do not resume a previous visit or create a version. |
| Restart and offline | Force-stop and reopen after saved changes. Check that the library, versions, and preview still work with Spring Boot stopped. |

## Preview limits

To retest page loading, open a synthetic multipage PDF and fling in both directions before all pages have been viewed. Newly visible pages should show a white page-shaped loading surface, then their PDF content. Scroll back, change zoom while scrolling, and check that a page never shows another page’s content. Dark margins between pages are part of the viewer theme.

Android’s PDF renderer opens the selected version in a separate isolated process and rasterizes visible pages. Each frame is capped at 2,048 px per edge and 2 million pixels. The application retains up to 16 MiB in its page cache, plus transient frame and rendering memory. Zoom magnifies the rasterized view and can soften at the limit. The preview supports scrolling and zoom controls. Text selection and search are outside this implementation. PDF import checks that the document opens, so a damaged page can still fail later in preview.
