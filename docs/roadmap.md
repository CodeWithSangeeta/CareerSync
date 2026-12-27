# Roadmap

- **Day 1** establishes the repository, starter apps, health endpoint, and verification evidence.
- **Day 2** adds local PostgreSQL through Docker Compose and begins backend database integration.
- **Day 3** adds Google Sign-In and backend identity provisioning. Complete physical-device backend verification after resolving PostgreSQL password authentication error `28P01`. Verify an authenticated `/api/me` request and UUID stability before implementing cloud publishing.
- **Day 4** adds the Android design system, onboarding, navigation, offline-capable workspace, and device-local profiles.
- **Day 5 completed** Hilt, Room V1, and account-scoped local PDF import. Automated verification passed, and the owner reported that all manual cases passed on Android 15 (API 35). Version replacement and history remain later work. [Day 5 evidence](../evidence/day-05/README.md)
- **Day 6 completed** local PDF preview, immutable versions, resume metadata editing, sharing and export. The owner confirmed the preview fix. Manual in-place upgrade against the existing Day 5 library remains unverified. [Day 6 evidence](../evidence/day-06/README.md)
- **Day 7 completed** the local job tracker, exact submitted-version records, status history, archive and reactive dashboard counts. Automated verification passed, and the owner reported 50 manual checks passed, including the in-place Day 6 upgrade. [Day 7 evidence](../evidence/day-07/README.md)
- **Days 8–9 completed** explicit publishing, private storage, general and application-specific links, and anonymous browser viewing. The owner confirmed the manual device checklist passed. [Publishing and device checks](cloud-publishing.md)
- **Days 10–11 completed** selective updates, rollback, publication history and a responsive recruiter browser page. Retention controls remain future work.
- **Day 13 completed** public HTTPS deployment and all 11 owner-run production tests on the signed demo APK. [Deployment guide](deployment.md) · [Evidence](../evidence/day-13/README.md)
- **Day 14 completed** Android presentation refinement and automated regression checks. Final manual production verification remains open. [Evidence](../evidence/day-14/README.md)
- **Day 15** submission evidence and repository preparation. Dedicated demo signing, testing and publication await owner action. [Release plan](demo-release.md)
