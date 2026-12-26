# Architecture

## Android

Kotlin and Compose provide the native UI. An activity-scoped session ViewModel observes the Firebase session and tracks backend verification independently. A workspace ViewModel observes Preferences DataStore for onboarding and the current account's local profile. Screen composables collect state with lifecycle awareness. Navigation Compose drops the previous account's destinations when the Firebase UID changes. Hilt provides the session, preferences, and resume persistence dependencies. Room observes the active account's library and counter. Android backup remains disabled. Internet permission supports Google Sign-In and authenticated account requests.

### Local PDF import

The resume ViewModel owns the picker and form state for the current Firebase UID. The repository streams the selected content into app-private persistent storage, validates it through the isolated Android PDF parser, and uses a Room transaction to expose the resume and its initial version. Each file path uses a hash of the owner UID and two generated UUIDs. Startup reconciliation and imports share a lock. Reconciliation compares managed file paths with all committed version references before removing orphaned files. [Room schema](../android/app/schemas/com.sangeeta.careersync.app.data.resume.ResumeDatabase/1.json) · [Local import lifecycle and checks](resume-import.md)

### Local PDF preview, versions, and export

Room V2 adds nullable version notes through a non-destructive migration. The existing owner-qualified version key and unique ordinal index remain. A single Room transaction allocates the next ordinal, inserts the new version and updates its parent timestamp. The shared import lock coordinates file finalization and recovery. Library and details queries resolve the latest committed version for the active Firebase UID.

An account generation and visit identity scope details, picker callbacks, rendering, and exports. The non-exported preview service holds a read-only descriptor for one selected version. It renders off the main thread and streams a single bounded pixel frame through a pipe while the client reads concurrently. Binder carries only descriptors and small control messages. Closing, timeout and disconnect release resources. Rendered pages stay in a memory-only cache. The provider exposes only temporary share copies in the dedicated cache directory. User-directed downloads stream through SAF. [Resume versions and device checks](resume-versions.md)

### Local job applications

Room V3 adds job applications and ordered status history through an additive migration. Owner-qualified resume-version foreign keys keep a planned version and a confirmed original version separate. SQLite triggers guard reference completeness and prohibit changes to a confirmed submission reference. Transactional writes update the current status and history together. Hilt provides the job repository, and the account generation scopes the tracker, dashboard and PDF callbacks.

The latest local version is derived from the resume history. The tracker opens the original version through the existing isolated renderer and export flow. Applications and their private fields stay on the device. [Application workflow and device checklist](job-applications.md)

## Publication services

Spring Boot accepts a specific PDF after an explicit publish action by a verified account. Flyway V3 separates immutable published versions from their link mappings. Durable pending reservations allow retries after interrupted S3 operations. The storage adapter keeps the Supabase bucket private. Private job records, job descriptions, notes, and unpublished resume versions stay on the device.

A browser can open the opaque link directly. Spring Boot resolves the active mapping and streams the PDF, and revoked links return 404. Public HTTPS origins are configurable. [Publishing and permanent link design](cloud-publishing.md)

Flyway V4 adds append-only publication history and seeds a baseline event for each existing link at migration time. An owner-scoped transaction validates the expected versions of the selected links, stores or reuses the immutable PDF, and updates the selected mappings and history together. The browser template is packaged from `web/`. It escapes public notes and links only to same-origin PDF endpoints.

## PostgreSQL foundation

Compose runs the development database on a loopback-only port with a named volume. The bootstrap administrator initializes the database and the dedicated schema. The non-superuser application login has CONNECT on the CareerSync database and owns the `careersync` schema. In development, Flyway and JPA share this login. Before production, use a separate schema-owning migration role and grant the runtime role usage and only the required table permissions.

Flyway owns the application schema history, and Hibernate validates the mappings at startup. V1 creates `careersync.account_identity` with an internal UUID primary key. V2 adds a unique Firebase UID. Existing UUID-only rows remain unmapped and inaccessible through the account API. PostgreSQL's unique constraint arbitrates concurrent provisioning. The backend and database are configured for a single Firebase project.

Integration tests run on disposable PostgreSQL and explicitly set both JDBC and Flyway connection settings from the test container.

## Open decisions

- Link authorization, revocation, and rotation.
- Publication version history, retention, and deletion.
- Metadata schema and the minimum fields required for a publication.
- Backup and recovery options consistent with device-local privacy.
