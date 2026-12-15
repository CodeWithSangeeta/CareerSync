# Android workspace

## Startup and navigation

The system splash waits for the initial Firebase session and local startup preferences. First launch goes through onboarding, Google Sign-In, optional profile setup, and Home. Returning users enter the first incomplete step. A restored Firebase session opens the local workspace even while the backend is offline. The workspace includes Home, Resumes, Applications, and Profile. System Back from another workspace tab returns to Home. The Profile editor returns to Profile. Signing out or changing accounts discards the previous account's navigation state.

Preferences DataStore stores one installation-wide onboarding flag. Name, career stage, target role, and profile completion are keyed by a hash of the Firebase UID and stored only on the device. The active profile loads anew on account change. Firebase and Credential Manager retain responsibility for sign-in state. The app sends only the Firebase ID token to the configured account endpoint. Profile fields stay local.

Profile shows the Firebase session and one of the backend states. Missing configuration, an outage, or a rejected refreshed token leaves the local workspace available. Retry triggers a new verification. Only a confirmed backend account can authorize future cloud features. The Home action opens the local resume library, where users can import a PDF. Application tracking remains planned. [Local PDF import](resume-import.md)

## Physical-device checklist

Build and install the debug APK against the configured Firebase project. Use a fresh test installation for first-launch checks. Keep the Spring Boot backend stopped for the offline flow.

| Screen | Check |
| --- | --- |
| Splash | Cold-launch and reopen. Check for a brief navy splash, no intermediate screen flash, and the correct first route. |
| Onboarding | Use Next through all three pages. Press system Back to return to the previous page. Rotate mid-flow, then complete onboarding. Test Skip on a fresh installation and confirm reopening does not repeat onboarding. |
| Google Sign-In | Cancel the Google chooser, retry, and sign in. Confirm a successful Firebase session reaches profile setup or Home with Spring Boot stopped. Confirm errors are readable and there is one sign-in action. |
| Profile setup | Confirm the optional prefill, choose a career stage, and enter a target role. Check that the keyboard does not cover the role field or save control. Test Skip on a fresh test account. |
| Home | Confirm the welcome uses only the current local profile, counts are zero, and activity and update cards explain the empty state. Tap View resumes. |
| Resumes and Applications | Select each tab. Confirm the empty state describes planned functionality. Press system Back to return to Home. Rotate while on a non-Home tab and verify the selection is restored. |
| Profile | Edit and save details, reopen the app, and verify the saved values. Cancel an edit and confirm the prior values remain. Check backend unavailable and use Retry. Sign out, then sign in with a second test account and verify the first profile is never shown. |
| Accessibility | Repeat the form and navigation checks at a larger font size on a compact screen. Verify scrolling, focus order, action labels, contrast, and status announcements with TalkBack. |
| Release privacy | Verify release cleartext denial and Android backup restrictions. Keep any Firebase or account details out of screenshots and evidence. |

For backend troubleshooting and the deferred real authentication check, see [Firebase setup and device verification](firebase-authentication.md) and the [roadmap](roadmap.md).
