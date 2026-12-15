# CareerSync

CareerSync helps students and professionals keep track of the resume version sent to each company. Resume versions, applications, and job descriptions stay on the device by default. Users can explicitly publish a resume version and choose which company links receive an update. Recruiters can open an authorized resume in a browser without an account.

## Stack

- Android uses Kotlin, Jetpack Compose, Navigation Compose, ViewModels, Coroutines, Flow, Preferences DataStore, Hilt, and Room.
- The API uses Kotlin, Spring Boot, Spring Data JPA, Flyway, and Gradle Kotlin DSL. Docker Compose runs PostgreSQL locally.
- Android uses Firebase Authentication for Google Sign-In. S3-compatible document storage and the recruiter website are planned.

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

PostgreSQL listens on `127.0.0.1:55432` by default. To change the port, set `CAREERSYNC_DB_PORT` in `.env` and export the same value to the backend process. Compose reads `.env` automatically. Spring Boot reads the process environment. Set the application password in that environment before starting the API. This PowerShell example assumes the hexadecimal values described above.

```powershell
$env:CAREERSYNC_DB_PASSWORD = (Select-String -Path .env -Pattern '^CAREERSYNC_DB_PASSWORD=').Line.Split('=', 2)[1]
$env:CAREERSYNC_DB_PORT = (Select-String -Path .env -Pattern '^CAREERSYNC_DB_PORT=').Line.Split('=', 2)[1]
Set-Location backend
.\gradlew.bat bootRun
```

Check the running API from another terminal:

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health
```

Run `.\gradlew.bat build` from `backend/` to compile and test. Docker must be running. Testcontainers starts a separate PostgreSQL instance with generated credentials and an ephemeral loopback port. The development database may be stopped during tests.

See the [Firebase setup and device verification guide](docs/firebase-authentication.md) to enable the protected account endpoints and Google Sign-In.

Run `docker compose down` from the repository root to remove the development container and keep the named PostgreSQL volume. Initialization runs only for an empty volume. If you change a password in `.env` after initialization, rotate the matching PostgreSQL role password too.

See [requirements](docs/product-requirements.md), [architecture](docs/architecture.md), [roadmap](docs/roadmap.md), and the verification evidence for [Day 1](evidence/day-01/README.md), [Day 2](evidence/day-02/README.md), [Day 3](evidence/day-03/README.md), and [Day 4](evidence/day-04/README.md).
