# CareerSync — Your Resume, Always Up to Date.

**Send one permanent link. Decide which recruiters see each update.**

CareerSync is a local-first Android app for students and professionals managing multiple job applications. Recruiters open a shared resume in a browser without installing an app or signing in.

[How it works](#how-it-works) · [Architecture](#privacy-and-architecture) · [Run locally](#run-locally) · [Verification](#verification) · [Codex evidence](#codex-assisted-development) · [Demo release plan](docs/demo-release.md)

## The problem

A PDF attachment is a snapshot. When a candidate improves their resume, they must either resend it or leave the recruiter with an older copy. A single shared document creates a different problem. An edit intended for one company can reach every recipient.

CareerSync keeps the **original submission**, **latest local version** and **currently shared version** separate. A new import changes only the local library. The candidate chooses which links to update, and each link keeps its URL.

## How it works

### Candidate

1. Sign in with Google and import a PDF from **Resumes**. CareerSync keeps the original bytes in private app storage. Preview, share or download a specific version.
2. Record a job application and its status. Select a planned resume, then confirm the version actually submitted. Unknown versions and dates can remain blank. Search, filter, archive or restore applications.
3. Open a version or application and choose **Publish PDF and create permanent link**. Confirm the upload. A general link and an application-specific link can point to different versions.
4. Add V2. Under **Manage live resume**, select the recipients who should receive it and optionally add a public note. Review history, roll back a link or revoke it individually.

**Example** — A candidate sends V1 to two companies. They publish V2 to one company only. The other company still sees V1, and both application records retain the original submission. Neither URL changes.

### Recruiter

Open the authorized link to see the latest shared version, its first-page thumbnail, update time and any public note. View or download the PDF. Eligible application links also offer the originally submitted PDF. Revocation blocks subsequent access through that link. Previously downloaded copies remain with the recipient.

## Privacy and architecture

Android is the source of truth for private resumes, drafts, job descriptions, application records and notes. Google Sign-In and backend verification have separate states. An existing Firebase session can keep using the local workspace while the backend is unavailable. Cloud actions require backend verification.

Only explicitly published PDFs and necessary publication metadata leave the device. The backend checks ownership for management actions and validates the link for anonymous access. Treat a permanent URL as sensitive because anyone holding it can open the publication until revocation.

```mermaid
flowchart LR
    subgraph Device["Android device"]
        App["Compose workspace"]
        Local["Room, DataStore and private PDFs"]
        App <--> Local
    end
    Auth["Firebase Authentication"]
    API["Spring Boot on Render"]
    DB["Supabase PostgreSQL"]
    Store["Private Supabase Storage"]
    Browser["Recruiter browser"]
    App -->|Google sign-in| Auth
    App -->|Verified account and explicit publication| API
    API -->|Verify ID token| Auth
    API -->|Identity, version, link and history| DB
    API -->|Published PDF only| Store
    Browser -->|Permanent link over HTTPS| API
    API -->|Page, thumbnail and authorized PDF| Browser
```

[Architecture](docs/architecture.md) · [Publishing rules](docs/cloud-publishing.md) · [Resume versions](docs/resume-versions.md) · [Job tracking](docs/job-applications.md)

## Technology stack

| Area | Implementation |
| --- | --- |
| Android | Kotlin, Jetpack Compose, Material 3, Navigation Compose, MVVM, Hilt, Coroutines and Flow |
| Local data | Room, Preferences DataStore, Storage Access Framework, app-private files and isolated PDF rendering |
| Backend | Java 17, Kotlin, Spring Boot, Spring Security, Spring Data JPA, HikariCP and Flyway |
| Identity | Firebase Authentication with Google Sign-In and Firebase Admin verification |
| Cloud | Render Free, Supabase PostgreSQL over verified TLS and private S3-compatible storage |
| Recruiter page | Responsive HTML, CSS and JavaScript served by Spring Boot, with PDFBox thumbnails |
| Verification | Gradle Kotlin DSL, JUnit, Compose instrumentation and PostgreSQL Testcontainers |

## Project structure

| Path | Purpose |
| --- | --- |
| [android/](android/) | Android application, Room schemas and tests |
| [backend/](backend/) | Spring Boot API, Flyway migrations, integration tests and local launcher |
| [web/](web/) | Recruiter interface packaged into the backend JAR |
| [docs/](docs/) | Product, architecture, setup and verification guides |
| [evidence/](evidence/) | Development records, decisions, debugging and test results |
| [compose.yaml](compose.yaml) | Local PostgreSQL service |
| [Dockerfile](Dockerfile) | Java 17 build and runtime for Render |

## Production demo

The backend and recruiter portal run at [careersync-2c6w.onrender.com](https://careersync-2c6w.onrender.com). Check [API health](https://careersync-2c6w.onrender.com/api/health) before testing. The expected response is `{"status":"UP"}`. A recruiter page requires a real link generated in the app. No candidate link is published here.

Render Free can take about a minute to wake after 15 idle minutes. Wait for health to return `UP`, then use **Profile → Retry verification** if necessary. The [deployment guide](docs/deployment.md) describes the production configuration and the [demo release plan](docs/demo-release.md) covers signing and distribution.

## Run locally

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, ADB and Docker with Compose. The commands below use PowerShell. Start each block from the repository root. Set `ANDROID_HOME` or configure the ignored `android/local.properties`.

### Android

For Google Sign-In, register the local signing certificate and place the refreshed Firebase client configuration in `android/app/google-services.json`. Without it, the app builds and displays its setup state. Follow the [Firebase setup guide](docs/firebase-authentication.md).

```powershell
Set-Location android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:installDebug
adb shell am start -n com.sangeeta.careersync.app/.MainActivity
```

### Backend

On first setup, copy `.env.example` to `.env` and supply distinct random database passwords. Keep this file local. The PostgreSQL service listens on loopback port 55432 by default. The launcher reads the Compose credentials and sets the JVM timezone.

```powershell
Copy-Item .env.example .env   # First setup only
# Fill in the two password fields locally before continuing.
docker compose up -d --wait postgres
Set-Location backend
.\gradlew.bat bootJar
.\start-local.ps1
```

In another terminal, check health and forward the debug app's localhost traffic on a connected device running API 24 or later.

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/health
adb reverse tcp:8080 tcp:8080
```

For authenticated calls, supply the matching Firebase project ID and Admin credential path in the launcher session. For publishing, configure the private storage credentials outside Git and set the public base URL. See [Firebase setup](docs/firebase-authentication.md) and [cloud publishing](docs/cloud-publishing.md). The HTTPS demo needs no ADB forwarding.

Run `.\gradlew.bat build` from `backend/` with Docker running. Testcontainers uses a separate disposable database. From the root, `docker compose down` stops the development database and preserves the named volume.

## Verification

| Evidence | Recorded result |
| --- | --- |
| Backend automation | Six PostgreSQL integration tests and two production configuration tests passed. Competing updates produced one success, one conflict and one history entry. |
| Public HTTP checks | Health returned HTTP 200. Unauthenticated `/api/me` returned HTTP 401. |
| Owner-confirmed production checks | All 11 Day 13 checks passed, covering local data preservation, sign-in, publishing, both link types, anonymous access, PDF viewing and download, selective updates, rollback and revocation. |
| Final Day 14 Android build | 20 JVM tests and all 16 instrumentation tests passed. Release lint recorded zero errors, 22 warnings and two hints. The installed HTTPS demo matched the signed build by SHA-256. |
| Pending | Manual production regression on the final compact controls and verification of a separately signed public demo APK. |

[Day 13 deployment and smoke tests](evidence/day-13/README.md) · [Day 14 regression results](evidence/day-14/README.md)

## Codex-assisted development

The developer set privacy boundaries, approved plans, configured external services and tested the application on a physical device. Codex inspected the repository, implemented changes, investigated failures, ran tests and documented the results. Feedback led to clearer publishing controls, smoother PDF scrolling and compact accessible actions.

| Phase | Daily evidence |
| --- | --- |
| Foundation | [1 · Scaffold](evidence/day-01/README.md) · [2 · PostgreSQL](evidence/day-02/README.md) · [3 · Firebase](evidence/day-03/README.md) · [4 · Android workspace](evidence/day-04/README.md) |
| Local-first features | [5 · Private import](evidence/day-05/README.md) · [6 · Version history](evidence/day-06/README.md) · [7 · Job tracking](evidence/day-07/README.md) · [7.5 · Backend recovery](evidence/day-07-5/README.md) |
| Publication | [8 · Cloud publishing](evidence/day-08/README.md) · [9 · Permanent links](evidence/day-09/README.md) · [10 · Selective updates](evidence/day-10/README.md) · [11 · Recruiter portal](evidence/day-11/README.md) |
| Submission | [13 · HTTPS deployment](evidence/day-13/README.md) · [14 · UI refinement](evidence/day-14/README.md) · [15 · Repository review](evidence/day-15/README.md) |

[Evidence index](evidence/README.md) · [Prompt excerpts](evidence/prompts.md) · [Product requirements](docs/product-requirements.md) · [Roadmap](docs/roadmap.md)

## Limitations and future scope

- Private libraries stay on their original device. Signing in elsewhere does not synchronize local records.
- Confirmed submission references are preserved. An auditable correction workflow and publication retention controls remain future work.
- PDF previews and thumbnails have bounded rendering resources. Complex files can fail to render. A valid preview does not guarantee every PDF object is valid.
- Free hosting can pause or wake slowly. This is a demonstration deployment. Use synthetic resumes for public testing.
