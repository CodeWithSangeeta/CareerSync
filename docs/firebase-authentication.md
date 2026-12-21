# Google Sign-In and account verification

## Firebase project setup

1. Create or select a CareerSync development project in the Firebase console. Register Android package `com.sangeeta.careersync.app`.
2. From `android/`, run `.\gradlew.bat :app:signingReport`. In the Firebase Android app settings, register the SHA-1 and SHA-256 values shown for the debug variant. Use the certificate for the actual signed variant when configuring other builds.
3. Enable Google under Authentication → Sign-in method and select a support email. Check that the Android OAuth client matches the package and certificate. The refreshed Android configuration must provide the Web application OAuth client ID, which Google Services exposes as `default_web_client_id`. Add the device account as a test user if the OAuth consent configuration requires it.
4. Place the refreshed client file at `android/app/google-services.json`. It contains public client identifiers and is ignored by Git. Without it, the app still builds and displays the setup state.
5. Set backend `CAREERSYNC_FIREBASE_PROJECT_ID` to the same Firebase project ID. Provide Application Default Credentials for verifying users, with the necessary Firebase Authentication read access. Prefer keyless credentials where available. If using a local service account key, store it outside the repository and set `GOOGLE_APPLICATION_CREDENTIALS` to its path. Keep keys and tokens out of screenshots, logs and evidence. The verification adapter refuses Firebase emulator mode.

## Local device check

Start PostgreSQL and the backend using the repository README. From PowerShell with an authorized physical device connected by USB, run:

```powershell
$adb = 'E:\AndroidSdk\Sdk\platform-tools\adb.exe'
& $adb devices
& $adb reverse tcp:8080 tcp:8080
Set-Location android
.\gradlew.bat :app:installDebug
& $adb shell am start -n com.sangeeta.careersync.app/.MainActivity
```

Sign in with Google and open the Profile tab. Confirm the status reports that the CareerSync account is verified. To complete the deferred Day 3 check, confirm the same UUID is returned by the backend across separate sign-ins without recording credentials or identifiers in evidence. Remove forwarding with `& $adb reverse --remove tcp:8080` when done.

Set the Firebase project ID and ADC in the PowerShell session that invokes `backend/start-local.ps1`. Keep credentials outside the repository. The launcher inherits those settings and supplies the database configuration and JVM time zone. To test loss of the local API on Android, remove only the device's `tcp:8080` reverse rule and reopen the app so it starts account verification again. Restore the reverse rule and use **Retry verification** in Profile. Spring Boot can keep running with its original launch settings throughout this check.

The debug HTTP exception applies to `localhost` on API 24 and later. Use an HTTPS-configured release build for authentication on API 23. Release builds use the HTTPS endpoint supplied by `-PcareersyncBackendUrl=https://api.example.com/api/me`. The release manifest and network configuration deny cleartext, and the client rejects HTTP before opening a connection. Redirect following is disabled on authenticated requests.

## Endpoint and security contract

| Request | Result |
| --- | --- |
| `GET /api/health` | Public HTTP 200 with `{"status":"UP"}`. |
| `GET /api/me` | HTTP 200 with `{"accountId":"<uuid>"}` for a provisioned caller. HTTP 404 for a verified caller without a mapping. |
| `POST /api/me` | HTTP 201 when an account is provisioned. HTTP 200 with the same response shape when already provisioned. |
| Protected request with missing or rejected token | HTTP 401 with a Bearer challenge. |
| Verification service unavailable | HTTP 503. The Android client retains the Firebase session. |

Spring Security establishes a stateless authentication context from a Firebase ID token in the Authorization Bearer header. The Firebase Admin SDK verifies the token for the configured project, checks revocation and disabled-account status, and the adapter accepts only Google sign-ins. Revocation checking adds a remote lookup on authenticated requests. The account endpoints use only the resulting UID, and responses carry `Cache-Control: no-store`. CSRF protection is disabled for this bearer-header API because it uses no browser session or authentication cookie. There is no cross-origin browser access configured.

After an HTTP 401, Android refreshes the Firebase ID token and retries once. A second HTTP 401 marks backend verification as rejected. Firebase invalid-user errors end the local session. Missing backend configuration, network errors, and HTTP 503 preserve local access. Explicit sign-out clears the Firebase session and Credential Manager state.
