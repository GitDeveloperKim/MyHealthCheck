# GitHub Actions Android builds

The workflow `.github/workflows/android-build.yml` runs when code is pushed to `master` (including a merge from `dev`) and can also be started manually from the Actions tab.

## Get a test APK on your phone

1. In the GitHub mobile app, open this repository and go to **Releases**.
2. Open the newest **Test build** prerelease and download `MyHealthCheck-debug.apk` from its assets.
3. Open the downloaded APK and allow installation from GitHub/the browser if Android asks.

The debug APK is installable without a signing key. Each successful workflow run creates a uniquely tagged prerelease and attaches both the APK and `MyHealthCheck-test-report.zip`. The full HTML report is inside that ZIP (including its CSS/JS assets, so open `test-report/index.html` after extracting). All build outputs are also kept under **Actions → Android build → Artifacts** for 30 days.

The HTML report is uploaded as its own Actions artifact after tests finish, even if tests fail. When tests fail, package builds and the test Release are skipped, and the workflow ends as failed after saving the report.

## Optional release signing

Without signing secrets, the workflow still builds the debug APK and unsigned release APK/AAB. Those unsigned release files are build outputs, not Play-uploadable packages. To get a signed release APK and AAB, add these repository Actions secrets:

- `ANDROID_KEYSTORE_BASE64`: base64-encoded upload keystore file
- `ANDROID_KEY_ALIAS`: key alias
- `ANDROID_KEY_PASSWORD`: private key password
- `ANDROID_STORE_PASSWORD`: keystore password

Example to encode a keystore locally (PowerShell):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('.\upload-key.jks')) | Set-Clipboard
```

Store the result as `ANDROID_KEYSTORE_BASE64`. Never commit the keystore or passwords. The workflow exposes the decoded keystore only for that build on the temporary GitHub runner.

The Gradle release signing config reads `ANDROID_KEYSTORE_PATH`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, and `ANDROID_STORE_PASSWORD`. When signing secrets are present, the release APK and AAB are signed with the upload key. Keep a secure backup of the keystore: losing the Play upload key complicates app updates.

## Google Play automation later

This workflow prepares the signed AAB but does not upload it to Google Play. To enable deployment later, add a Google Play service-account JSON as a GitHub Actions secret, grant that service account access to the Play Console app, then add a protected deployment job (for example, using `r0adkll/upload-google-play`) after the build. Keep deployment behind a GitHub Environment approval until the release process is ready. The AAB output is already available at `build-output/MyHealthCheck-release.aab`.

> Before the first Play release, replace the current example `applicationId` (`com.example.myapplication01`) with the permanent application ID. Play treats that ID as the app's identity.


