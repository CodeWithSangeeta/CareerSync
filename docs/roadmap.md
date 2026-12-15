# Roadmap

- **Day 1** establishes the repository, starter apps, health endpoint, and verification evidence.
- **Day 2** adds local PostgreSQL through Docker Compose and begins backend database integration.
- **Day 3** adds Google Sign-In and backend identity provisioning. Complete physical-device backend verification after resolving PostgreSQL password authentication error `28P01`. Verify an authenticated `/api/me` request and UUID stability before implementing cloud publishing.
- **Day 4** adds the Android design system, onboarding, navigation, offline-capable workspace, and device-local profiles.
- **Day 5 completed** Hilt, Room V1, and account-scoped local PDF import. Automated verification passed, and the owner reported that all manual cases passed on Android 15 (API 35). Version replacement and history remain later work. [Day 5 evidence](../evidence/day-05/README.md)
- **Later, sequencing provisional**. Add local resume versions and application tracking, author authentication, explicit publishing and selective updates, and recruiter browser viewing. Define access controls, revocation, and retention before enabling publishing.
