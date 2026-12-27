# CareerSync HTTPS demo

**Deployed and tested.** The owner confirmed all 11 production checks on the signed HTTPS demo APK. The initial publishing attempt failed because Render used `https://careersync.onrender.com` for CAREERSYNC_PUBLIC_BASE_URL. The owner changed it to `https://careersync-2c6w.onrender.com`, redeployed and completed the checks. Match this value to the actual service origin and the APK host. The release client checks the host of returned links. [Production results](../evidence/day-13/README.md)

Use **Render Free Web Service + the existing Supabase project for PostgreSQL and private PDF storage + Firebase Authentication**. This is a demonstration setup. Stop if any dashboard requests a card, payment method, paid plan or upgrade. The owner controls deployment.

## Free limits and alternatives

- Render offers 512 MB, 0.1 CPU and 750 free instance hours per workspace per month. After 15 minutes idle, the first request can take about a minute. Without a payment method, exhausted bandwidth or build quotas suspend service or builds. The filesystem is ephemeral. Render's own free PostgreSQL expires after 30 days. [Free limits](https://render.com/docs/free) · [Compute](https://render.com/docs/compute-plans)
- Supabase Free includes 500 MB database space, shared CPU, 500 MB RAM, 1 GB file storage, 5 GB egress and 5 GB cached egress. Free projects pause after a week of inactivity. Check existing usage and resume the project before the demo. A pause affects both storage and PostgreSQL. [Pricing](https://supabase.com/pricing)
- Koyeb's pricing FAQ requires a card. Skip it. [Koyeb](https://www.koyeb.com/docs/faqs/pricing)

## Supabase setup after approval

1. Open the existing project. In **Connect → Session pooler** copy the exact hostname, database name (normally postgres) and project reference. Use the shared IPv4 endpoint on port 5432. Render supports outbound connections. If database network restrictions are active, check the service's **Connect → Outbound** ranges against the allowlist. Keep restrictions in place. The free direct endpoint uses IPv6. Session mode supports prepared statements and keeps a session for Flyway and Hikari. Avoid transaction mode on 6543. [Supabase connections](https://supabase.com/docs/guides/database/connecting-to-postgres) · [Render outbound](https://render.com/docs/outbound-ip-addresses)
2. In **Data API settings** confirm careersync is absent from Exposed schemas and Extra search path. Preserve existing settings. In **SQL Editor** check for conflicts with `SELECT to_regnamespace('careersync'), to_regrole('careersync_app');`. Both must be null for first setup. If either exists, stop and inspect ownership and Flyway history before proceeding.
3. In **Database → Roles** create a login named careersync_app with a new password from a password manager. Disable elevated privileges and role memberships. Store the password only in the manager and Render. Use the administrative SQL Editor for this one-time setup, substituting the actual database name if different.

```sql
GRANT CONNECT ON DATABASE postgres TO careersync_app;
CREATE SCHEMA careersync AUTHORIZATION careersync_app;
REVOKE ALL ON SCHEMA careersync FROM PUBLIC, anon, authenticated, service_role;
ALTER ROLE careersync_app IN DATABASE postgres SET search_path = careersync, pg_catalog;
SELECT rolname, has_schema_privilege(rolname, 'careersync', 'USAGE') AS can_use
FROM pg_roles WHERE rolname IN ('anon', 'authenticated', 'service_role', 'careersync_app');
```

Only careersync_app should have usage in that result. Repeat the check after migration. Keep the schema unexposed and avoid public views or functions that proxy its tables. No grants on storage, changes to bucket policies, or changes to the public schema are needed. [Custom schemas](https://supabase.com/docs/guides/api/using-custom-schemas)

The login owns this schema for Flyway and runtime writes. It needs no database-wide CREATE grant because the schema already exists. Flyway's create-schemas setting is harmless here. V1–V4 use ordinary PostgreSQL tables, UUIDs, constraints, identity columns and an index within careersync. Flyway manages its history there and Hibernate validates the mappings. Keep the existing three-connection pool. Separate migration and runtime privileges before a production launch.

## Owner setup

1. Review the changes, manually commit and push the intended GitHub branch. Keep the repository root as the Docker build context so the build includes web/resume.html. The local launcher remains backend/start-local.ps1.
2. Complete the Supabase setup above. Keep the existing private bucket and S3 configuration. No local database copy or manual migration import is needed.
3. In [Render](https://dashboard.render.com/) select New → Web Service → Git Provider → GitHub. Grant access to this repository only. Choose the reviewed branch, Docker, Free, root directory blank, Dockerfile path ./Dockerfile, context ., and leave Docker Command blank. Disable automatic deploys for the demo. Set Health Check Path to /api/health. Use the assigned service hostname, checking the actual URL before publishing. [Docker](https://render.com/docs/docker) · [Web services](https://render.com/docs/web-services)
4. Under Environment add the settings below. Use **Secret Files** for the existing Firebase Admin JSON under the name firebase-admin.json. Paste it directly from its protected location into the dashboard. Keep the JSON outside Git and Android. Use the same Firebase project as the Android app. [Secret files](https://render.com/docs/configure-environment-variables)

| Setting | Source |
| --- | --- |
| CAREERSYNC_DATABASE_URL | `jdbc:postgresql://HOST:5432/postgres?sslmode=verify-full&sslrootcert=/app/supabase-root.crt` using the exact Session pooler hostname and database from Connect |
| CAREERSYNC_DB_USER | `careersync_app.PROJECT_REF` with the project reference from Connect |
| CAREERSYNC_DB_PASSWORD | Dedicated role password, stored as a Render secret |
| CAREERSYNC_FIREBASE_PROJECT_ID | Firebase Console → Project settings → Project ID |
| GOOGLE_APPLICATION_CREDENTIALS | `/etc/secrets/firebase-admin.json` |
| CAREERSYNC_PUBLIC_BASE_URL | Actual `https://SERVICE.onrender.com` origin without trailing slash or path |
| CAREERSYNC_STORAGE_ENDPOINT | Supabase Storage → Settings → S3 endpoint, including /storage/v1/s3 |
| CAREERSYNC_STORAGE_REGION | Supabase S3 region |
| CAREERSYNC_STORAGE_ACCESS_KEY | Existing S3 access key ID from the protected local configuration |
| CAREERSYNC_STORAGE_SECRET_KEY | Corresponding S3 secret from the protected local configuration |
| CAREERSYNC_STORAGE_BUCKET | Existing private bucket name |
| CAREERSYNC_STORAGE_MAX_BYTES | Optional, defaults to 25000000 |

5. Keep the bucket private. Leave PORT to Render and the production profile to Docker. Review Free and zero payment details before selecting Deploy Web Service. If the exact hostname differs, correct the origin and redeploy before publishing. Check the build for Maven downloads and the runtime for Flyway V4, Hikari, Hibernate validation and Tomcat. Never paste unredacted logs into evidence.
6. The image runs Java 17 as a non-root user with headless AWT, fonts, a 256 MB heap, Serial GC, 16 Tomcat threads and a three-connection pool. The remaining memory must cover native allocations, threads and class metadata. PDFBox renders one thumbnail at a time with a 1000-pixel longest edge and a bounded cache. Test a small synthetic PDF first. Watch memory during upload and rendering. A large or complex PDF can still exceed the tier. Application access logging is disabled. Check provider request logs for sensitive paths before using any personal document. Use synthetic data for the demo.

The image includes only the public Supabase Root 2021 CA at /app/supabase-root.crt. pgJDBC's default LibPQFactory reads this file for PostgreSQL. Keep verify-full for chain and hostname checks. Remove the old sslfactory parameter entirely. Java's default trust store remains in use for Firebase and storage. No additional Render secret file or Supabase setting is needed. [JDBC TLS](https://jdbc.postgresql.org/documentation/ssl/) · [Supabase TLS](https://supabase.com/docs/guides/platform/ssl-enforcement)

For certificate rotation, download the CA from Supabase Database settings and compare the SHA-256 fingerprint with `openssl x509 -in backend/docker/supabase-root.crt -noout -fingerprint -sha256`. The current fingerprint is `80:70:25:AD:50:D4:ED:21:9D:2C:9C:7D:29:9C:00:4F:82:4E:B0:0C:F7:F6:5A:FE:F6:07:D0:7B:72:E6:CA:FA`. Verify any replacement with the provider before rebuilding. Never install a certificate solely because the remote server presented it.

For the first deployment retry, push the reviewed fix manually, then use Render → Environment → CAREERSYNC_DATABASE_URL → Save, rebuild and deploy. Confirm the new revision is selected. If a push already started a build with the old URL, redeploy the latest commit after saving. Keep the existing database role, password, Firebase and S3 settings.

After deployment, check `SELECT version, success FROM careersync.flyway_schema_history ORDER BY installed_rank;` for successful V1–V4. Verify the Data API rejects a request selecting the careersync schema with a publishable key. Check that the existing bucket remains private and the synthetic upload works. Live Render connectivity and certificate trust require the deployed service.

## Android and smoke test

The owner deployed eaf8f09 at https://careersync-2c6w.onrender.com. For an in-place demo over the same machine's debug installation, run from android/:

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest :app:assembleRelease "-PcareersyncBackendUrl=https://careersync-2c6w.onrender.com/api/me" -PcareersyncDemoSigning=true
& E:\AndroidSdk\Sdk\platform-tools\adb.exe install -r app\build\outputs\apk\release\app-release.apk
```

This opt-in uses the existing debug signing certificate with the non-debuggable, HTTPS-only release variant for local demonstration. Keep this APK private. If signing differs, stop and preserve the existing installation. No ADB reverse is needed. The normal debug build retains localhost. Use the standard signing procedure below for distribution.

During a cold start, allow up to 90 seconds for HTTPS reads. The local workspace remains usable while checking the account. If verification fails, open /api/health in a browser, wait for UP, then choose Profile → Retry verification. After a publication timeout, refresh link status and history before retrying. Release accepts returned links only on the configured HTTPS host under /p/.

From android/ after the host is healthy, substitute the real hostname.

```powershell
.\gradlew.bat :app:assembleRelease "-PcareersyncBackendUrl=https://SERVICE.onrender.com/api/me"
```

Sign app/build/outputs/apk/release/app-release-unsigned.apk with an existing trusted key outside Git using Android Studio → Build → Generate Signed App Bundle or APK → APK → release, or SDK apksigner. For Android Studio use the same Gradle property in the user Gradle properties file. Register the actual signing certificate SHA-1 and SHA-256 in Firebase Project settings → Android app, then refresh the local google-services.json if needed. Verify the signature before installing. Use a separate test device if the installed app uses a different signing key. Never uninstall or clear existing data to bypass a signature mismatch.

1. Open HTTPS /api/health and check 200 with `{"status":"UP"}`. Check /api/me without credentials returns 401. Allow for cold startup and retry after health is green.
2. Sign in on the device, verify backend account status and explicitly publish a synthetic PDF. Generate a general and an application link. Confirm the host is public HTTPS and no ADB forwarding is needed.
3. From a separate network in a private browser, check anonymous recruiter access, thumbnail, latest view/download and original application PDF. Verify direct anonymous storage access is denied.
4. Upload a second version locally, verify neither link changes, selectively update one, check its thumbnail and unchanged URL, then roll back. Revoke one link and confirm 404 for its page and PDF/thumbnail endpoints while the other remains usable.
5. Repeat after idle sleep. Check memory and logs, and record only redacted results. Local links remain tied to the local server and database. The new database has no matching capabilities. Explicitly publish a synthetic version and share the new URL. No personal test data is migrated.
