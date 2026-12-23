# Day 9 permanent links

Day 9 was implemented alongside Day 8 at the owner's direction. The brief explicitly required recruiter access without a CareerSync installation, an account or a Firebase token.

- A public link uses an opaque 256-bit random bearer capability. The link row retains it so verified owners can retrieve the same URL. The database and its backups are therefore sensitive. Firebase tokens are never persisted. Public routes do not include account IDs, object keys or job metadata.
- General and application-specific scopes are independent. For an application the Android integration uses the originally submitted version. The table keeps both original and current mappings for later selective operations. Revocation denies new anonymous requests and leaves the immutable object available to other active links.
- Spring Boot streams the PDF from the private bucket to the browser. Viewing and downloading require only the link. No-store, no-referrer and no-index headers accompany valid responses. Raw PDF viewing uses the browser PDF viewer for this phase.

[Storage design and device checklist](../../docs/cloud-publishing.md) · [Day 8 evidence](../day-08/README.md)

The owner reported difficulty finding permanent links on the phone. Inspection confirmed that the installed APK contained the publication API route and both screens were wired. The previous generic collapsed label and verification and submission prerequisites obscured generation. The UI now names each link type, explains blocked prerequisites and shows the generation action while status is loading, with execution disabled until the checks pass.

The follow-up `gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest` built the APK and passed all 19 JVM tests. ADB installed the new debug APK in place, preserving application data, and restored the port 8080 reverse rule. The updated controls identify each type of permanent link and offer **Publish PDF and generate permanent link**.

The real PostgreSQL HTTP integration test used a Firebase verifier double and in-memory storage. It verified missing and invalid credentials, PDF rejection and size limits, a failed upload with cleanup and no published link, idempotent retry, rejection of different bytes for the same version, cross-account management denial, independent link types, anonymous viewing and downloads with identical bytes, and revoked-link 404. The migration test exercised V1 through V3 and preserved existing identity data.

## Owner-confirmed device results

The owner reported that every consolidated manual check passed on a physical Android device, including the retest with the clearer permanent link controls.

- Firebase verification, explicit PDF version publishing, general and application-specific link generation, and copying and sharing links.
- Anonymous browser access without Google Sign-In, PDF viewing and download, and application-specific resolution to the original submitted version.
- General link revocation, HTTP 404 for the revoked link, and continued access through the application-specific link.
- Account isolation, offline access to local resumes and applications, and successful retry after connectivity was restored.

External public HTTPS deployment remains pending. The Days 8–9 instrumentation APK was built and on-device instrumentation remains unverified. Git inspection found the implementation at `ef919f2`. The evidence closeout awaits the owner’s commit.
