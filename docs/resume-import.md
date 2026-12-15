# Local PDF import

Sign in with Google, open **Resumes**, and choose **Import resume**. The Android document picker opens a PDF through its content provider. Review the filename and reported size, enter a resume name and optional target role, and choose **Save**. The Home resume count and Resumes library update from Room.

Each imported PDF is copied unchanged into app-private persistent storage under the active Firebase account. The app accepts up to **25 MiB** measured during the copy. It checks the PDF signature at the start of the file and requires Android's isolated PDF parser to open it with at least one page. A password-required PDF or unsupported security scheme may be rejected by the Android parser. Some encryption modes can open without a password. The check does not inspect the content of every page, detect every damaged object or identify embedded actions. The UI presents a generic error for a timeout or parser process failure.

A provider may retrieve its own remote document when selected through the system picker. CareerSync does not upload the file or its metadata. It uses the picker grant for the copy and does not take a persistable grant. Signing out preserves account-scoped local files. Clearing app data or uninstalling can remove them.

## Physical device checklist

Use the Vivo T2x 5G on Android 15 with a configured Firebase app and two test Google accounts. Leave Spring Boot stopped. Use synthetic PDFs that contain no personal resume data.

| Check | Expected observation |
| --- | --- |
| Cancel picker | Import opens Android's PDF picker. Back returns to Resumes without a new entry or error. |
| Local and remote providers | Select a valid synthetic PDF from Downloads and a readable PDF from a compatible document provider. The form displays the filename and size when available. |
| Save and form cancellation | Enter a name and optional role. Save produces one row and increments the Home count. Cancel on a separate selection leaves both unchanged. |
| Reject invalid input | Try a mislabeled file, a truncated PDF, an empty file, a password-required PDF and a PDF over 25 MiB. The app reports an error and leaves the library unchanged. |
| Repeated actions | Tap Save rapidly. One import completes. Try backing out during the copy and verify no incomplete row appears. |
| Restart and interrupted copy | Relaunch after a successful import and check the record. In a separate test, interrupt a large import before completion, reopen the app and check for incomplete rows. |
| Account isolation | Save under account A, sign out, then sign into B. B's library and count exclude A's resumes. Sign back into A and confirm its resumes remain. |
| Switch during import | Start an import and sign out or switch accounts while it is active. The next account must never see the prior draft or its imported row. An already committed import belongs to the initiating account. |

The release APK continues to disable backup and deny cleartext. The picker needs no broad storage permission.
