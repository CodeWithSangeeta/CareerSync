# Day 15 · Submission preparation

The owner requested a “professional, judge-friendly project landing page” and a “dedicated demo signing configuration” without changing product behavior or publishing a release.

The local main and origin/main references matched at 519d155. Reviewed the Day 13 deployment record and Day 14 final checks. The standalone competition PDF is a separate submission artifact. Its session snapshot ends at the initial Day 15 request. The repository review took place afterward.

## Repository audit

Used `git status -sb`, `git log`, `git ls-files`, `git rev-list --objects --all` and `git cat-file --batch` to inspect tracked files and reachable local history. Checked 129 tracked paths at the baseline and 282 named history entries with file extensions. Pattern checks for private keys, known token formats, embedded credentials, secret assignments, capability URLs and email addresses returned no matches. This is a pattern-based review. The two wrapper JARs are build inputs, Room JSON files are schemas and the Supabase CA is public. No tracked personal PDFs, signing keys or generated APKs were found.

## Release decision

The README now guides reviewers through the candidate and recruiter workflows. The [demo plan](../../docs/demo-release.md) uses the existing unsigned release build and a dedicated external key. This avoids embedding passwords or changing the private debug-signed workflow. The default public release URL is a proposed version-specific address until publication.

The previous Day 14 run passed 20 JVM tests and 16 device tests. The owner confirmed 11 production checks on Day 13. No application tests were rerun for this documentation pass. Manual testing of the final controls and the new signer remains pending. Key generation, Firebase registration, public release and download verification require owner action. No deployment, staging, commit or push.

The evidence pack recovered the recorded model and effort for the initial 50 turns from the local session log. Selection rationale and this follow-up's completed usage and timing are unavailable at writing.
