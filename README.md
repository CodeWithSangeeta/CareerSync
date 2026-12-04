# CareerSync

CareerSync helps students and professionals keep track of the resume version sent to each company. Resume versions, applications, and job descriptions stay on the device by default. Users can explicitly publish a resume version and choose which company links receive an update. Recruiters can open an authorized resume in a browser without an account.

## Stack

- Android uses Kotlin and Jetpack Compose. MVVM, Hilt, Room, Coroutines, and Flow are planned for feature development.
- The API uses Kotlin, Spring Boot, and Gradle Kotlin DSL. Local PostgreSQL will run through Docker Compose. Database integration starts on Day 2.
- Firebase Authentication and S3-compatible document storage are planned. The recruiter interface will be a lightweight responsive website.

## Run locally

Use JDK 17 for both builds. Android requires SDK Platform 35 and Build Tools 34.0.0 for the host operating system. Set `ANDROID_HOME` to your SDK directory or configure `sdk.dir` in the ignored `android/local.properties` file. On the Day 1 Windows machine, that file contains `sdk.dir=E:/AndroidSdk/Sdk`.

With `adb` on your PATH and a connected device or running emulator, run these commands from the repository root in PowerShell.

```powershell
Set-Location android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:installDebug
adb shell am start -n com.careersync.app/.MainActivity
```

From the repository root in a separate terminal, start the API with:

```powershell
Set-Location backend
.\gradlew.bat build
.\gradlew.bat bootRun
```

Check the running API from another terminal:

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health
```

See [requirements](docs/product-requirements.md), [architecture](docs/architecture.md), [roadmap](docs/roadmap.md), and [Day 1 evidence](evidence/day-01/README.md).
