# Day 11 recruiter page

The final `gradlew.bat --offline :bootJar :test --tests '*BackendIntegrationTest.publishingPreservesBytesAndProtectsBothPermanentLinkTypes'` passed. The packaged HTML matched the source byte-for-byte. The HTTP case verified JPEG dimensions, a changed thumbnail after selective publication, restoration of the earlier thumbnail after rollback, unchanged general-link content, invalid and revoked thumbnail 404s, latest and original PDF bytes, and download headers. A live device walkthrough of this refinement remains pending.

## Final thumbnail refinement

The owner confirmed on Android Chrome that the blocked panel was gone and requested a shorter page with a visual preview. The new layout replaces the iframe with a linked first-page image, compact UTC timestamp, optional note, latest resume actions and a separate original section for eligible links. PDFBox renders one page per request with a single rendering slot, a 1,000-pixel maximum edge and a 16-entry JPEG cache capped at 512 KiB per entry. Authorization precedes every cache lookup. Busy or failed rendering returns a PDF illustration. Original PDF bytes stay intact.

Headless Chrome checked synthetic layouts at 526 and 1254 CSS pixels. The image widths were 192 and 304 pixels respectively, both layouts fit without horizontal overflow, and the empty note was hidden. These measurements used a synthetic image. The first backend run copied the previous HTML before the template edit finished and failed the thumbnail markup assertion. The final build was run after the template was saved.

The owner requested a responsive, anonymous recruiter experience while keeping the original permanent URLs. The backend serves the packaged `web/resume.html` template for browser HTML requests and retains existing raw PDF behavior for other clients. The page presents the current PDF, download and preview fallbacks, an escaped public note and an originally-submitted PDF action for eligible application links.

The page uses no third-party assets. Public requests apply no-store, no-referrer, indexing restrictions and a restrictive browser policy. Separate lookups enforce revocation on current and original PDF requests. The initial baseline timestamp for preexisting links is the V4 migration time.

[Manual workflow](../../docs/cloud-publishing.md)

## Owner verification and mobile fallback

The owner confirmed local anonymous access and revocation of the selected link and its PDF endpoints. After the initial 45/53 checklist record, the owner verbally confirmed opening the original PDF and viewing and downloading the latest PDF. No revised checklist total was supplied.

Android Chrome showed a blocked embedded preview while direct PDF actions worked. The focused HTTP regression exposed a server-side blocker. Spring Security returned `X-Frame-Options: DENY` despite the controller setting SAMEORIGIN. The security header writer now applies SAMEORIGIN exclusively to the inline PDF route and DENY elsewhere. The page allows same-origin frames. The recruiter page hides the preview area on narrow, coarse-pointer or non-hover displays and offers direct view and download actions. It presents the latest and original versions separately, with a readable UTC date and optional public note. Android now explains how to share the permanent link alongside a PDF.

Chromium documents the Android iframe PDF limitation. The first headless Chrome probe timed out waiting for the process to exit, but its DOM output confirmed the preview was hidden at 526 CSS pixels. A separate wide probe showed the preview at 1254 CSS pixels. Neither layout overflowed horizontally. These checks used synthetic HTML and did not render a live PDF. [Chromium Android PDF handling](https://chromium.googlesource.com/chromium/src/+/e088f33684fb95b64504b67f3a92724643aa60dd)

Manual desktop testing, mobile retesting of the revised page and external HTTPS deployment remain pending.

The initial focused HTTP test failed on the effective DENY header. After the scoped header fix, `gradlew.bat --offline :bootJar :test --tests '*BackendIntegrationTest.publishingPreservesBytesAndProtectsBothPermanentLinkTypes'` passed. It verified the page CSP, DENY on HTML and downloads, SAMEORIGIN on the inline PDF, MIME type, content disposition, latest and original bytes, note escaping, and revocation. The revised Android debug APK built with `gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest`. All 19 JVM tests passed and the APK installed in place. Earlier instrumentation results precede this polish.

The packaged HTTP test verified anonymous HTML, escaped note content, latest and original PDF bytes, and HTML and PDF denial after revocation. Headless Chrome rendered a synthetic copy of the template with the preview fitting at measured viewport widths of 526, 734 and 1254 CSS pixels. Those layout checks did not exercise a live PDF viewer or the external deployment. Real browser PDF rendering and external HTTPS remain pending. Nothing was staged, committed or pushed.
