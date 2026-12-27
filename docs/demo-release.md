# Publish a dedicated CareerSync demo APK

**Owner approval required.** Use a fresh demo signing key with the existing non-debuggable release build. The private debug-signed APK is for local testing only. The public demo should be tested on a separate device or Android profile. An installation signed by another key cannot be upgraded in place. Preserve existing data and stop if Android reports a signing conflict.

## 1. Create the demo key once

Run PowerShell from the repository root with JDK 17. Use a protected directory outside the repository. Keep a secure backup of the key and its password in separate protected locations. Reuse the same key for future demo updates.

```powershell
$demo = Join-Path $env:LOCALAPPDATA 'CareerSyncDemo'
New-Item -ItemType Directory -Force -Path $demo | Out-Null
$key = Join-Path $demo 'careersync-demo.p12'
if (Test-Path $key) { throw 'Existing demo key found. Reuse it instead of generating another.' }
keytool -genkeypair -keystore $key -storetype PKCS12 -alias careersync-demo -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=CareerSync Demo"
```

Enter the password at the secure prompt. Never put passwords in arguments, source files, screenshots or release notes. In future sessions set `$demo` and `$key` as above and skip generation.

## 2. Register the certificate with Firebase

Run `keytool -list -v -keystore $key -alias careersync-demo` locally. In the Firebase project used by the deployed backend, select **Project settings → General → Your apps → Android** and verify package `com.sangeeta.careersync.app`. Add both SHA-1 and SHA-256 certificate fingerprints. Retain the existing debug fingerprints. Confirm Google Sign-In is enabled and the intended testers can use the OAuth consent configuration. Download the refreshed client file to the ignored `android/app/google-services.json`. Never include an Admin service account file in the APK. [Firebase Android sign-in](https://firebase.google.com/docs/auth/android/google-signin)

## 3. Build and sign

Use the exact reviewed revision intended for the GitHub tag. From the repository root in the same PowerShell session, adjust the SDK path if needed. The Gradle property explicitly disables local debug signing. Use only the unsigned release output as the signing input.

```powershell
$tools = 'E:\AndroidSdk\Sdk\build-tools\35.0.0'
$apk = Join-Path $demo 'CareerSync-demo-v0.3.0.apk'
Set-Location android
.\gradlew.bat :app:assembleRelease :app:lintRelease :app:testDebugUnitTest "-PcareersyncBackendUrl=https://careersync-2c6w.onrender.com/api/me" -PcareersyncDemoSigning=false
if ($LASTEXITCODE -ne 0) { throw 'Build or verification failed' }
$unsigned = 'app\build\outputs\apk\release\app-release-unsigned.apk'
if (!(Test-Path $unsigned)) { throw 'Unsigned release APK missing' }
& "$tools\zipalign.exe" -c -v 4 $unsigned
if ($LASTEXITCODE -ne 0) { throw 'Alignment check failed' }
& "$tools\apksigner.bat" sign --ks $key --ks-key-alias careersync-demo --out $apk $unsigned
if ($LASTEXITCODE -ne 0) { throw 'Signing failed' }
& "$tools\apksigner.bat" verify --verbose --print-certs $apk
if ($LASTEXITCODE -ne 0) { throw 'Signature verification failed' }
& "$tools\aapt.exe" dump badging $apk | Select-String '^package:|application-debuggable'
Get-FileHash $apk -Algorithm SHA256
```

Verify the signer SHA-256 matches the new Firebase certificate, the package is correct and there is no `application-debuggable` entry. Confirm the packaged DEX contains the production endpoint and excludes the local endpoint using Python 3.

```powershell
python -c "import zipfile,sys; z=zipfile.ZipFile(sys.argv[1]); d=b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex')); assert b'https://careersync-2c6w.onrender.com/api/me' in d and b'http://localhost:8080/api/me' not in d" $apk
if ($LASTEXITCODE -ne 0) { throw 'Endpoint verification failed' }
```

On a clean test device, install with `adb install $apk` and confirm Google Sign-In and backend verification without ADB reverse. Use synthetic data for the [11 production checks](../evidence/day-14/README.md#manual-regression-checklist). Confirm the HTTPS link opens anonymously on another network. Stop if the new signer fails authentication. [Android signing tools](https://developer.android.com/tools/apksigner)

## 4. Publish the reviewed asset

1. After approval, commit and push the reviewed source changes. Confirm the public repository contains the intended commit and the proposed tag is unused.
2. Open [CareerSync releases](https://github.com/CodeWithSangeeta/CareerSync/releases) → **Draft a new release** → **Choose a tag**. Enter `v0.3.0-demo`, select **Create new tag** and choose the exact tested commit as the target.
3. Title it **CareerSync 0.3.0 — Competition demo**. Add Android 6.0+ (API 23), Google account requirement, Render cold-start guidance, synthetic-data instructions and the APK SHA-256. Mark it as a pre-release. Upload only `CareerSync-demo-v0.3.0.apk` from the protected output directory. Exclude the key, passwords, unsigned and debug APKs, configuration files, evidence PDF and any signature sidecar.
4. Save the draft and verify the attachment and target. With explicit publication approval, select **Publish release**. Copy the APK asset link. The expected versioned URL is

   `https://github.com/CodeWithSangeeta/CareerSync/releases/download/v0.3.0-demo/CareerSync-demo-v0.3.0.apk`

5. Test that URL in a signed-out browser on another network. Compare the downloaded file's SHA-256 to the locally signed asset. Only then add the verified link to the README and submission form. The URL above is a planned address until publication. Use the versioned link because a pre-release may not be the latest stable release. [GitHub release instructions](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository) · [Release links](https://docs.github.com/en/repositories/releasing-projects-on-github/linking-to-releases)
