# Day 11 recruiter page

The owner requested a responsive, anonymous recruiter experience while keeping the original permanent URLs. The backend serves the packaged `web/resume.html` template for browser HTML requests and retains existing raw PDF behavior for other clients. The page presents the current PDF, download and preview fallbacks, an escaped public note and an originally-submitted PDF action for eligible application links.

The page uses no third-party assets. Public requests apply no-store, no-referrer, indexing restrictions and a restrictive browser policy. Separate lookups enforce revocation on current and original PDF requests. The initial baseline timestamp for preexisting links is the V4 migration time.

[Manual workflow](../../docs/cloud-publishing.md)

The packaged HTTP test verified anonymous HTML, escaped note content, latest and original PDF bytes, and HTML and PDF denial after revocation. Headless Chrome rendered a synthetic copy of the template with the preview fitting at measured viewport widths of 526, 734 and 1254 CSS pixels. Those layout checks did not exercise a live PDF viewer or the external deployment. Real browser PDF rendering and external HTTPS remain pending. Nothing was staged, committed or pushed.
