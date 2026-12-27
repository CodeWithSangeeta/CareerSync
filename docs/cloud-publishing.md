# Cloud publishing and permanent links

CareerSync uploads a PDF only after the account holder confirms publication of a selected version. The backend requires an authenticated, provisioned Firebase user. Android never receives Supabase S3 credentials. Private job records, application details, notes, and unpublished versions remain local.

## Local storage setup

Use the existing Supabase Free project. Configure a private `careersync-resumes` bucket to accept `application/pdf` and cap it at 25 MB. Keep anonymous storage policies disabled. Use the endpoint and region shown in the Supabase S3 settings. [Supabase S3 configuration](https://supabase.com/docs/guides/storage/s3/authentication)

Put server credentials outside the repository. The local launcher reads the sibling `CareerSyncSecrets/supabase-storage.env` by default. Use one `NAME=value` assignment per line. Use the supplied example as a list of names. The loader treats values as literal text and does not execute the file. An alternate location can be passed as `-StorageConfig <path>`. The configured backend Firebase environment is inherited from the same PowerShell session as before.

From `backend/`:

```powershell
.\gradlew.bat bootJar
.\start-local.ps1
```

During the owner’s manual run, direct Gradle `bootRun` returned PostgreSQL SQLSTATE `28P01`. Starting through `start-local.ps1` from the PowerShell session with the required Firebase environment resolved it. The owner verified database schema version 3 and HTTP 200 from `/api/health`. [Startup evidence](../evidence/day-08/README.md#owner-confirmed-backend-startup)

For a real storage check using a synthetic PDF:

```powershell
.\start-local.ps1 -StorageSmokeTest
```

The test uploads a single random test key, compares the original bytes with the retrieved bytes, checks that the anonymous public object URL denies access, and attempts to delete that exact key in a `finally` block.

The launcher supplies a loopback public base for machine-local checks only. Set `CAREERSYNC_PUBLIC_BASE_URL` to a reachable external HTTPS origin for recruiter testing on a separate device and for any deployment. The Spring service itself requires an explicit base setting. A deployed reverse proxy must pass `/p/` through and exclude capability paths from logs, analytics and shared caches. The public deployment followed on Day 13.

## Publication API

### Selected updates and rollback

On mobile and desktop, tap the first-page thumbnail or **View full resume** to open the current PDF. **Download latest resume** saves the original bytes. Application links also offer **View originally submitted resume**. The page displays update times in UTC.

The same permanent link authorizes `GET /p/{capability}/thumbnail`. Each request resolves the current version before consulting the in-memory cache. Revoked and unknown links return 404. The server renders one first page at a time with a 1,000-pixel maximum edge. It caches up to 16 JPEGs of at most 512 KiB each by immutable storage key. If rendering is busy or fails, the page shows a PDF illustration. Browser responses use no-store.

Open **Resumes → resume → Version history → target version → General permanent link → Load live update and rollback options**. Select the individual links, optionally enter a recruiter-visible note, and confirm **Publish update**. Application labels come from jobs on the device. The note is public to anyone with a selected link. Existing application notes and local version notes stay private.

To restore the general link, use the history in that same panel. For an application link, open **Applications → application → Application permanent link → Load live update and rollback options**. Choose **Restore Version …** and confirm. Only versions previously shared by that link qualify. The application’s original submitted version stays fixed.

Authenticated management endpoints include `GET /api/publications/resume/{resume}/links`, `GET /api/publications/{kind}/{scope}/history`, and `POST /api/publications/resume/{resume}/change`. A change includes the target version and selected link scopes with their expected current versions. Send an exact PDF when the version needs storage. A bodyless request can reuse an already stored version. A rollback has one explicit target and uses previously published bytes. The backend locks the owner row and commits mapping and history changes together. A stale conflicting selection is rejected.

Permanent URLs open a recruiter page when the browser requests HTML. Its inline PDF, download and original-submission actions use separate private-storage proxy routes. Existing direct PDF clients can still request the original link with a PDF or generic accept header. An invalid or revoked browser link displays an unavailable page. A temporary database failure returns a service-unavailable page.

| Method and route | Behavior |
| --- | --- |
| `POST /api/publications/{kind}/{scope}?resumeId=…&versionId=…` | Accepts a raw `application/pdf` body from a verified owner. Returns the link for a successful publication or identical retry. |
| `GET /api/publications/{kind}/{scope}` | Reads the caller's link state. |
| `DELETE /api/publications/{kind}/{scope}` | Revokes the caller's link. |
| `GET /p/{capability}` | Opens the PDF inline in a browser without authentication. |
| `GET /p/{capability}/download` | Downloads that PDF with a safe generic filename. |

A general scope is the resume UUID. An application scope is its local application UUID. The client uses the application’s original submitted version. The backend records that reported version separately from the currently published version. A link is independent of the stored object and later selective updates can change only the current version mapping. Changing a link’s selected version or reopening a revoked link is deferred. Invalid and revoked links return the same 404. The browser receives the PDF from Spring Boot with no-store and no-referrer headers. An already-downloaded copy remains outside CareerSync’s control.

A durable reservation holds a unique storage key and content digest before any object write. An identical retry reconciles the original key. An ambiguous database commit retains the object for reconciliation. A definite storage failure attempts to clean up the unpublished object while it is locked against competing operations. Pending records stay private and can be retried. Automated sweeping of abandoned pending records and retention rules for revoked versions are deferred. Backend PDF checks cover size, media type, PDF structure, at least one readable page and password protection. They do not semantically inspect every page or sanitize the published bytes.

## Consolidated manual check

The owner confirmed this checklist passed on a physical Android device after the updated APK was installed in place. Day 13 subsequently verified public HTTPS access. [Production results](../evidence/day-13/README.md) [Manual verification results](../evidence/day-09/README.md#owner-confirmed-device-results)

For a general link, open **Resumes → resume → Version history → selected version → General permanent link**. For an application link, open **Applications → application → Originally submitted → Application permanent link**. In either panel, choose **Publish PDF and generate permanent link**, then confirm **Publish PDF**. An active link offers **Copy link**, **Share link**, and **Revoke link**. If verification is unavailable, check **Profile**. An application needs a confirmed submission with an accessible original PDF.

1. Keep the private bucket restricted. Restart the new backend from the PowerShell session that already supplies the Firebase project and ADC. Keep the existing PostgreSQL volume. For device verification on Windows, set ADB reverse with `adb -d reverse tcp:8080 tcp:8080`.
2. Install the new debug APK in place. Verify account A in Profile, select a synthetic PDF in a resume's version history, and confirm **Publish PDF**. Copy the general link, then open it in a private browser window on the backend host. Verify it displays the intended PDF and `/download` retrieves the same bytes.
3. From an application with an original submitted PDF, confirm application-specific publishing. Verify its link is distinct and shows the submitted version even when a newer local version exists. Refresh and confirm the stable link.
4. Switch to account B and confirm B cannot manage A’s links. Open the copied link anonymously to distinguish possession-based viewing from account-scoped management. Return to A, revoke the general link, and verify it returns 404 while the application link continues to work.
5. Remove the device's reverse rule temporarily. Confirm private resume and application workflows remain usable and publishing shows an error. Restore the rule and retry. Avoid real resume content in logs, screenshots, and published artifacts.
