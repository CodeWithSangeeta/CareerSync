# Architecture

## Android

Kotlin and Compose provide the native UI. Planned ViewModels expose UI state through Flow. Coroutines handle asynchronous work, Room holds local records, and Hilt provides injection as the app grows. Private documents belong in app-private storage. The starter disables Android backup and declares no network permission.

## Publication services

The planned Spring Boot API accepts a specific resume version after an explicit publish action. The backend will store the authorized document in S3-compatible object storage and use PostgreSQL for necessary publication metadata. Firebase Authentication is planned for account-holder operations. Private job records, job descriptions, notes, and unpublished resume versions stay on the device by default.

The recruiter web interface will resolve an authorized publication and display the published resume through a responsive browser page. The current API exposes only GET /api/health and binds to loopback.

## PostgreSQL foundation

Compose runs the development database on a loopback-only port with a named volume. The bootstrap administrator initializes the database and the dedicated schema. The non-superuser application login has CONNECT on the CareerSync database and owns the `careersync` schema. In development, Flyway and JPA share this login. Before production, use a separate schema-owning migration role and grant the runtime role usage and only the required table permissions.

Flyway owns the application schema history, and Hibernate validates the mappings at startup. The first migration creates `careersync.account_identity` with a UUID primary key. The UUID is an internal owner reference, independent of identity providers. The primary key enforces non-null uniqueness and creates the only index. Firebase identity mapping is planned as a separate Day 3 migration.

Integration tests run on disposable PostgreSQL and explicitly set both JDBC and Flyway connection settings from the test container.

## Open decisions

- Link authorization, revocation, and rotation.
- Publication version history, retention, and deletion.
- Metadata schema and the minimum fields required for a publication.
- Backup and recovery options consistent with device-local privacy.
