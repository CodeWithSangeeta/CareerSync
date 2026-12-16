# Local job applications

Open Applications to create a record, search by company or title, filter by status, and switch between active and archived records. The tracker works on the device after sign-in, including when Spring Boot is stopped. Job descriptions, notes and application records remain local to this installation. Signing into another device with the same Google account does not transfer this data.

A Saved draft can have a planned version. Confirm the actual version sent when recording a submission, or leave the version and date unknown. Once confirmed, the original reference is permanent in the current workflow. Status changes, including returning to Saved, preserve it. A future auditable correction workflow is deferred. Latest local version is derived from the associated resume and has no effect on what was originally sent. Selective publishing is separate future work. A submission record reflects the user's account of what was sent.

Home counts all non-archived applications. In progress includes Applied, Assessment, Interviewing and Offer received. Newer local resume available counts non-archived confirmed applications with a known submitted version and a later local version. The parent-resume count is independent.

## Physical-device checklist

Use synthetic records and PDFs, two test Google accounts and an existing Day 6 installation signed by the same key. Leave Spring Boot stopped.

1. Note a Day 6 resume, an older version, its version notes, and the expected preview. Install the Day 7 APK in place with `adb -d install -r app/build/outputs/apk/debug/app-debug.apk` from `android/`. Keep the existing app data. Reopen the library and verify both versions and notes.
2. Create a Saved record with a planned older version. Change the plan before submission. Cancel a separate form and verify the list and count stay unchanged.
3. Confirm a submission with the older PDF and an optional date. Create another submitted application with no PDF and no date. Try an invalid date and posting URL, and correct each before saving.
4. Edit the company, title, location, posting URL, description and notes. Test valid posting links in the browser. Confirm metadata changes appear in search and details.
5. Switch the first record through multiple statuses, choose the same status twice, and return to Saved. Check deterministic status history and the unchanged original version.
6. Import a later resume version. Check the indicator and Home counts. Preview, share and download the originally submitted PDF and compare exports with its synthetic fixture. Cancel a download and verify no success message.
7. Archive and restore a record. Check filters, search, empty states, and Home counts. Confirm the resume count stays unchanged.
8. Leave a document save picker pending, return without saving, sign out and switch to a second account. Verify its library and tracker are isolated. Return to the first account and verify persistence after restart.
9. Recheck rapid PDF scrolling and zoom using the existing preview. Use synthetic data for any evidence screenshots.
