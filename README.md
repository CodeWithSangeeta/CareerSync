# CareerSync

CareerSync helps students and professionals keep track of the resume version sent to each company. Resume versions, applications, and job descriptions stay on the device by default. Users can explicitly publish a resume version and choose which company links receive an update. Recruiters can open an authorized resume in a browser without an account.

## Stack

- Android uses Kotlin, Jetpack Compose, Navigation Compose, ViewModels, Coroutines, Flow, Preferences DataStore, Hilt, and Room.
- The API uses Kotlin, Spring Boot, Spring Data JPA, Flyway, and Gradle Kotlin DSL. Docker Compose runs PostgreSQL locally.
- Android uses Firebase Authentication for Google Sign-In. Render serves the API and recruiter website over HTTPS. Supabase provides PostgreSQL and private S3-compatible PDF storage.

The project owner passed all 11 production checks on the private signed demo APK. Render Free can take about a minute to wake after 15 minutes idle. [Deployment guide](docs/deployment.md) · [Day 13 results](evidence/day-13/README.md)

## Run locally

Use JDK 17 for both builds. Android requires SDK Platform 35 and Build Tools 35.0.0 for the host operating system. Set `ANDROID_HOME` to your SDK directory or configure `sdk.dir` in the ignored `android/local.properties` file. On the Windows development machine, that file contains `sdk.dir=E:/AndroidSdk/Sdk`.

With `adb` on your PATH and a connected device or running emulator, run these commands from the repository root in PowerShell.

```powershell
Set-Location android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:installDebug
adb shell am start -n com.sangeeta.careersync.app/.MainActivity
```

The Android workspace opens after Google Sign-In even when the backend is offline. See the [Android workspace guide](docs/android-workspace.md) for the navigation flow and device checks.

Import PDFs from the Resumes tab. The account-scoped library works without a backend, and imported files stay in app-private storage. [Local PDF import and device checklist](docs/resume-import.md)

### Backend and PostgreSQL

Use Docker with Compose and JDK 17. From the repository root, copy `.env.example` to `.env` on first setup. Fill in both password fields with distinct random values, such as separate 32-character hexadecimal strings. Keep the file local. The application role and administrator use separate credentials.

```powershell
docker compose up -d --wait postgres
docker compose ps postgres
```

PostgreSQL listens on `127.0.0.1:55432` by default. If needed, set `CAREERSYNC_DB_PORT` in `.env`. Use the PowerShell launcher to pass the effective Compose password and loopback port to Spring Boot without displaying them. It sets `-Duser.timezone=Asia/Kolkata` for the Java process so PostgreSQL accepts the JDBC startup time zone. Build once and rebuild after backend code changes.

```powershell
Set-Location backend
.\gradlew.bat bootJar
.\start-local.ps1
```

Keep the launcher terminal open and use Ctrl+C to stop the backend. Check the running API from another terminal.

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health
```

The health endpoint returns `{"status":"UP"}`. Requests to `/api/me` without a bearer token return HTTP 401. For an IDE launch, set the equivalent VM option and supply `CAREERSYNC_DB_PASSWORD` and, if customized, `CAREERSYNC_DB_PORT` through the IDE's local run environment. Keep credentials out of shared run configurations.

Run `.\gradlew.bat build` from `backend/` to compile and test. Docker must be running. Testcontainers starts a separate PostgreSQL instance with generated credentials and an ephemeral loopback port. The development database may be stopped during tests.

See the [Firebase setup and device verification guide](docs/firebase-authentication.md) to enable the protected account endpoints and Google Sign-In.

See the [cloud publishing guide](docs/cloud-publishing.md) to configure private storage, test the S3 round-trip, and verify recruiter links.

Run `docker compose down` from the repository root to remove the development container and keep the named PostgreSQL volume. Initialization runs only for an empty volume. If you change a password in `.env` after initialization, rotate the matching PostgreSQL role password too.

See [requirements](docs/product-requirements.md), [architecture](docs/architecture.md), [roadmap](docs/roadmap.md), and the verification evidence for [Day 1](evidence/day-01/README.md), [Day 2](evidence/day-02/README.md), [Day 3](evidence/day-03/README.md), and [Day 4](evidence/day-04/README.md).
