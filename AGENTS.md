# CareerSync repository instructions

## Architecture and privacy

- Android is the system of record for private resumes, resume versions, job descriptions, and application records. Keep private files in app-private storage and local records in Room when those features are implemented.
- Upload a resume version only after an explicit publication action. Limit the backend payload and persistence to that version and the metadata required to serve and manage the publication.
- Keep private content out of network requests, analytics, logs, crash reports, backups, and test fixtures. Use synthetic data in tests and competition evidence.
- Recruiters access authorized publications through a responsive browser interface without an app install or account. Treat publication links as sensitive and avoid logging them.
- Keep Android, backend, and web independently runnable. Use narrowly scoped APIs at their boundaries.

## Coding and testing

- Use Kotlin and Gradle Kotlin DSL for Android and backend. Use Compose for UI, ViewModels with immutable state and Flow for screen logic, and Hilt when dependency injection becomes useful.
- Keep business rules out of composables and controllers. Use descriptive names and favor clear code over premature abstractions.
- Run the affected component's build and tests. Verify endpoint behavior over HTTP when relevant. Add targeted regression tests for new behavior and privacy boundaries.
- Use checked-in wrappers and keep machine-local settings, credentials, and personal documents out of Git.

## Project scope

- Use Flyway for backend schema changes and Hibernate for validation. Run database integration tests on disposable PostgreSQL instances with isolated credentials.
- Follow the approved scope for each day. CareerSync V1 uses Google Sign-In only. Store the verified Firebase UID and its internal account UUID on the backend. Keep tokens and credentials out of logs and CareerSync-managed persistence.
- Record actual commands, outcomes, and blockers. Create commits or push only with explicit user approval.

## Build with Codex evidence

- Maintaining evidence is part of every development day. Create or update the day's evidence during planning, implementation, and verification, and update the [evidence index](evidence/README.md) before closing the day.
- Record the actual planning and implementation prompts or attributable excerpts, decisions and alternatives, implementation and debugging, commands and observed results, human contributions, commit and push status, artifacts, and remaining gaps.
- Record the Codex model, reasoning effort, and reason for each selection when supported by the session record or confirmed by the project owner. Mark unavailable information explicitly. Distinguish automated checks, human-reported results, and pending checks.
- Store only redacted evidence and use synthetic data in published artifacts. Keep credentials, tokens, account identifiers, private documents, and unredacted logs out of evidence.
