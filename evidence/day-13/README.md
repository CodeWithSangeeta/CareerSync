# Day 13 · Public HTTPS readiness

Owner request excerpts — “Strictly free hosting for demonstration and testing.” “Include a dedicated concurrent-update regression test if feasible.” “Do not stage, commit or push automatically.” The owner confirmed the earlier functionality and requested deployment guidance before approving external actions.

Starting point was clean main at a192545. The existing local launcher, private Supabase storage, Firebase verifier and Android release endpoint configuration were retained. [Deployment guide](../../docs/deployment.md) records official provider terms, setup, alternatives and smoke checks. Chose Render Docker and a fresh Neon database for isolation and to avoid a 30-day database expiry. Koyeb requires a card. Account-specific payment checks remain pending.

## Implementation

Root Dockerfile and allowlisted .dockerignore package the backend and recruiter page. The production profile binds the host port, creates the Flyway schema, restricts the pool and disables Tomcat access logs. ProductionSettings checks the HTTPS origin, PostgreSQL TLS URL, credential file readability and required settings. The runtime uses Java 17, a 256 MB heap and headless fonts. No dependency changes or local data transfer.

## Observed checks

- From backend, `./gradlew.bat --offline bootJar test --rerun-tasks` passed six PostgreSQL integration tests. The new synchronized HTTP update test asserted one 204, one 409, one winning version and one update event. Existing tests cover health, authentication, publication, rollback, PDF access, thumbnail changes and revocation. The opt-in live storage test was skipped.
- `./gradlew.bat --offline test --tests "*ProductionSettingsTest"` passed two checks. The first attempt used unavailable Spring MockEnvironment. Switched to StandardEnvironment with synthetic properties instead of adding a dependency.
- From android, `./gradlew.bat --offline :app:assembleRelease "-PcareersyncBackendUrl=https://demo.example.invalid/api/me"` produced an unsigned APK. The reserved hostname was a build input only.
- Python zipfile inspection confirmed the JAR recruiter page matches web/resume.html byte for byte. It contains the production profile, V1–V4 migrations, PdfThumbnails and PDFBox 3.0.6.
- Docker Desktop 29.8.1 required authorized access. Two attempts at `docker build -t careersync-day13-local .` failed during Maven Central downloads, including a terminated TLS handshake. A separate local build of the runtime stage using only the verified JAR and runtime instructions succeeded as careersync-day13-runtime. This is partial verification.

- An offline disposable runtime container with `--memory 512m --cpus 0.1` returned UID 10001, Temurin 17.0.21.1 and a DejaVu font via `id -u; java -version; fc-list | head -1`. This checked the runtime tools only.

## Supabase plan revision

The owner requested “reuse our existing Supabase project for both PostgreSQL and private PDF storage”. This supersedes the original database recommendation. Reviewed the four migration scripts, production JDBC validation, Supabase session pooler and schema documentation, Render outbound networking and pgJDBC TLS guidance. The revised guide uses a dedicated schema owner and IPv4 session pooling with verified TLS. No code, storage policy or external configuration changes were needed. The existing PostgreSQL tests are local evidence only. Live access, schema grants and Data API denial remain pending.

## First Render startup failure and TLS fix

Owner request excerpt — “Preserve SSL encryption, certificate verification and hostname verification.” The owner supplied Frankfurt Render logs for 3b6dd5b. The Docker build completed. Flyway's first Hikari connection failed in pgJDBC 42.7.13 with PKIX path building failure before database authentication. The previous trust assumption was incorrect.

OpenSSL `s_client -starttls postgres -connect HOST:5432 -servername HOST -verify_hostname HOST` returned code 19 for the pooler's Supabase Root 2021 CA chain. Downloaded the public [Supabase CA](https://supabase-downloads.s3-ap-southeast-1.amazonaws.com/prod/ssl/prod-ca-2021.crt) and repeated with `-CAfile backend/docker/supabase-root.crt -verify_return_error`. Result 0, verified. The guide records the fingerprint.

A temporary Java 17 probe using the packaged pgJDBC driver sent only a PostgreSQL SSLRequest. Splitting the packet into two writes initially produced an invalid startup reply. Sending the complete eight bytes together reproduced PKIX with DefaultJavaSSLFactory. LibPQFactory with the CA verified TLS 1.3 and the real hostname, and rejected a deliberately incorrect hostname. No login or SQL was sent.

Bundled the public CA in the runtime image and restricted the production URL to verify-full with its fixed path. From backend, `./gradlew.bat --offline bootJar test --tests "*ProductionSettingsTest"` passed both tests. Docker Desktop's Linux engine pipe was unavailable for this revision. No deployment or Git publication performed.

## Pending

Full source image build, live cloud JDBC and Flyway, secret file permissions, memory under real traffic, signed Android installation, public HTTPS and the owner smoke checklist remain pending. No deployment, external resource creation, staging, commit or push. No screenshots or personal documents added. Exact model, reasoning effort and selection reasons unavailable.
