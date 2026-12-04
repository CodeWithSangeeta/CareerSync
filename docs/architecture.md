# Architecture

## Android

Kotlin and Compose provide the native UI. Planned ViewModels expose UI state through Flow. Coroutines handle asynchronous work, Room holds local records, and Hilt provides injection as the app grows. Private documents belong in app-private storage. The starter disables Android backup and declares no network permission.

## Publication services

The planned Spring Boot API accepts a specific resume version after an explicit publish action. The backend stores the authorized document in S3-compatible object storage and uses PostgreSQL for necessary publication metadata. Firebase Authentication is planned for account-holder operations. PostgreSQL will run locally through Docker Compose, with integration scheduled for Day 2.

The recruiter web interface will resolve an authorized publication and display the published resume through a responsive browser page. The Day 1 API exposes only GET /api/health and binds to loopback.

## Open decisions

- Link authorization, revocation, and rotation.
- Publication version history, retention, and deletion.
- Metadata schema and the minimum fields required for a publication.
- Backup and recovery options consistent with device-local privacy.
