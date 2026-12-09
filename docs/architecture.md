# Architecture

## Android

Kotlin and Compose provide the native UI. An activity-scoped session ViewModel observes the Firebase session and tracks backend verification independently. A workspace ViewModel observes Preferences DataStore for onboarding and the current account's local profile. Screen composables collect state with lifecycle awareness. Navigation Compose drops the previous account's destinations when the Firebase UID changes. The activity uses ViewModel factories for dependency injection. Private documents belong in app-private storage. Android backup remains disabled. Internet permission supports Google Sign-In and authenticated account requests.

## Publication services

The planned Spring Boot API accepts a specific resume version after an explicit publish action. The backend will store the authorized document in S3-compatible object storage and use PostgreSQL for necessary publication metadata. Firebase Authentication is planned for account-holder operations. Private job records, job descriptions, notes, and unpublished resume versions stay on the device by default.

The recruiter web interface will resolve an authorized publication and display the published resume through a responsive browser page. The current API binds to loopback and exposes public health and authenticated account endpoints.

## PostgreSQL foundation

Compose runs the development database on a loopback-only port with a named volume. The bootstrap administrator initializes the database and the dedicated schema. The non-superuser application login has CONNECT on the CareerSync database and owns the `careersync` schema. In development, Flyway and JPA share this login. Before production, use a separate schema-owning migration role and grant the runtime role usage and only the required table permissions.

Flyway owns the application schema history, and Hibernate validates the mappings at startup. V1 creates `careersync.account_identity` with an internal UUID primary key. V2 adds a unique Firebase UID. Existing UUID-only rows remain unmapped and inaccessible through the account API. PostgreSQL's unique constraint arbitrates concurrent provisioning. The backend and database are configured for a single Firebase project.

Integration tests run on disposable PostgreSQL and explicitly set both JDBC and Flyway connection settings from the test container.

## Open decisions

- Link authorization, revocation, and rotation.
- Publication version history, retention, and deletion.
- Metadata schema and the minimum fields required for a publication.
- Backup and recovery options consistent with device-local privacy.
