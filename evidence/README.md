# CareerSync competition evidence

Days 1–4 were audited on 2026-12-10. Day 5 was finalized on 2026-12-16 (Asia/Calcutta). The project implements a privacy-first Android career workspace. The index tracks what was built, how it was verified, and what remains open.

## Days and Git checkpoints

| Day | Work and verification | Checkpoint |
| --- | --- | --- |
| [1 · Project foundation](day-01/README.md) | Android and backend starters, privacy rules, two Android tests, one backend test, and a live health response. The owner later reported device installation and visual verification. | [`a9a6146`](https://github.com/CodeWithSangeeta/CareerSync/commit/a9a6146690dcb7ff414ed204baae3e84eee08e65) |
| [2 · PostgreSQL](day-02/README.md) | Isolated PostgreSQL, JPA, and Flyway V1. Tests covered live health, repository persistence, and named-volume durability with synthetic-row cleanup. | [`99380ff`](https://github.com/CodeWithSangeeta/CareerSync/commit/99380ffafd878f3226be7b24cb8a586e11debccd) |
| [3 · Authentication](day-03/README.md) | Firebase and protected account provisioning. The owner reported real Google Sign-In in Firebase. Integration tests used a verifier double. Real authenticated backend access remains deferred. | [`9d9a787`](https://github.com/CodeWithSangeeta/CareerSync/commit/9d9a7871dce4afbbd9177403e87b5d73aaa4c703) and [`58a0418`](https://github.com/CodeWithSangeeta/CareerSync/commit/58a04181128f5048d24aea6d521876516fd6a6f1) |
| [4 · Android workspace](day-04/README.md) | Both variants built with 10 JVM tests each, and four phone instrumentation tests passed using synthetic accounts. The owner also reported successful manual splash, Google Sign-In, profile setup, navigation, account switching, and onboarding persistence checks on a Vivo T2x 5G running Android 15. | [`5d6820f`](https://github.com/CodeWithSangeeta/CareerSync/commit/5d6820fb9fda94d794bcf84393125786867f1ba2), verified on remote `main` |
| [5 · Local PDF import](day-05/README.md) | Implementation and testing completed. Debug and release builds passed, with 17 JVM tests per variant and seven phone instrumentation tests. The owner reported that all manual cases passed on a Vivo T2x 5G running Android 15 (API 35). | `acc1957`, matched local `origin/main`. The owner reported the push. |
| [6 · PDF preview and resume versions](day-06/README.md) | All 14 instrumentation cases passed before the preview fix. Four targeted cases and the owner’s manual retest passed afterward. Manual in-place upgrade remains unverified. | `cfd5481`, matched local `origin/main`. The owner reported the push. |
| [7 · Local job applications](day-07/README.md) | Implementation and testing complete. Debug and unsigned release builds, 19 JVM tests per variant, and 16 Vivo instrumentation tests passed. The owner reported 50 manual checks passed, including the in-place Day 6 upgrade. | `d9751b0`. The owner reported the push. |
| [7.5 · Backend recovery](day-07-5/README.md) | Spring Boot, Firebase Admin setup, and four backend regressions passed. The owner reported device isolation and outage recovery passed. PostgreSQL confirmed two distinct account mappings and A’s unchanged original mapping. | `7c600d4` |
| [8 · Cloud publishing](day-08/README.md) | Private Supabase upload, byte-for-byte retrieval, anonymous access denial and cleanup passed. The owner confirmed backend startup at schema version 3 and publishing on a physical device. | Implementation `ef919f2` |
| [9 · Permanent links](day-09/README.md) | Five backend integration tests and 19 Android JVM tests passed. Debug and instrumentation APKs built. The owner confirmed all device checklist cases passed. On-device instrumentation remained open at this checkpoint. | Implementation `ef919f2` |
| [10 · Selective publication updates](day-10/README.md) | Owner confirmed selective updates, stable URLs, rollback and persistence. Initial checklist recorded 45/53. Day 13 added a concurrent-update regression test. | Working tree |
| [11 · Recruiter page](day-11/README.md) | Owner confirmed local anonymous access, latest and original PDFs and revocation. Desktop walkthrough remains unverified. | Working tree |
| [13 · HTTPS readiness](day-13/README.md) | Owner deployed the TLS fix. Public health 200 and unauthenticated 401 independently verified. Signed Android demo and 20 JVM tests passed. The owner passed all 11 manual production checks after correcting the public origin and redeploying. | eaf8f09 and working tree |
| [14 · Android visual refinement](day-14/README.md) | Final compact controls passed 20 JVM and 16 instrumentation tests in a single device run. Release lint had zero errors. Installed HTTPS APK hash matched. Manual production checks pending. | 519d155 |
| [15 · Submission preparation](day-15/README.md) | Recovered session records for the separate evidence PDF, reviewed repository history and documented dedicated demo signing. Public APK release pending approval. | Working tree |

[Planning and implementation prompt excerpts](prompts.md) preserve selected verbatim messages. The daily pages distinguish Codex-observed results from owner reports and pending checks.

## Competition evidence map

The organizer's public page describes building a real working project with Codex, a live repository, and developer-led decisions. The exact scoring rubric was unavailable there. This is a provisional evidence map pending the organizer's judging criteria. [GeeksforGeeks × OpenAI challenge page](https://www.geeksforgeeks.org/build-with-codex)

| Public challenge emphasis | Supporting evidence | Remaining gap |
| --- | --- | --- |
| Build a real project | [Product requirements](../docs/product-requirements.md), [architecture](../docs/architecture.md), and [Day 4 workspace](day-04/README.md) | Demonstrate the supported flow with a shareable build or recording. Publishing is later work. |
| Use Codex through the development process | [Prompt excerpts](prompts.md) and the daily implementation, debugging, and test records | Day 15 recovered one project session with 50 turn contexts recording gpt-6.2-sol and low effort. Selection rationale remains unavailable. |
| Exercise developer judgment and review | Daily owner approvals, platform and identity decisions, manual SDK and Firebase work, package rename, Day 4 and Day 5 manual device results, and commits | Archive redacted manual verification artifacts where available. |
| Show a working build and repository | Commit links, build commands, recorded HTTP checks, test results, and [local Day 4 artifact hashes](day-04/README.md#available-artifacts) | Local outputs are ignored. No submission-ready demo or redacted screenshot set is archived. |

## Submission gaps

- Obtain the official scoring criteria or participant instructions. Update the map when confirmed.
- Recover historical Codex metadata and reasons for selections where supported by an actual session record. Capture them during each new day.
- Record the owner's Day 1 device details. Day 4 manual scenarios, device/OS, and observations are recorded. Redacted screenshots or recordings are not archived for that run. Day 3 Firebase Console confirmation is owner-reported and has no archived capture.
- Resolve PostgreSQL SQLSTATE `28P01` and verify a real authenticated `/api/me` request and UUID stability before cloud publishing. Preserve a redacted trace without account identifiers or tokens.
- Preserve reproducible, sanitized verification outputs. Day 1 and Day 2 historical reports are available as summaries. The current local backend and Android reports are mutable and ignored.

Daily evidence maintenance is required under [AGENTS.md](../AGENTS.md).
