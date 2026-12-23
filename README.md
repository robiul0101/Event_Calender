# EVENT CALENDAR Android WebView

## Build APK with GitHub Actions

1. Create a new GitHub repository (for example `event-calendar-android`).
2. Extract this ZIP and upload all files/folders to the repository root.
3. Commit to `main` (or `master`). The workflow starts automatically.
4. Or open **Actions → Build EVENT CALENDAR APK → Run workflow**.
5. Open the completed workflow run → **Artifacts** → download `EVENT-CALENDAR-debug-apk`.
6. Extract the artifact ZIP to get `app-debug.apk` and install it on Android.

## App details

- App label: EVENT CALENDAR
- Application ID: `com.eventcalendar.app`
- Start URL: Google Apps Script URL supplied in the request
- Min Android: Android 6.0 (API 23)
- Target SDK: 35

## Important notes about sharing

The app adds a native Android share fallback for pages that call `navigator.share()` with `File` objects. It writes the shared file to app cache and shares it through Android's chooser using a `FileProvider` content URI.

For this bridge to work, the website must call `navigator.share({files: [...]})` with actual browser `File` objects. If the website's PDF share button uses a different custom flow, the exact site-side implementation may need a small adjustment after testing the APK.

`CALL_PHONE` is declared, but phone links use `ACTION_DIAL` so the user confirms the call in the phone app; this avoids requesting a dangerous runtime permission unnecessarily.

No broad storage permission is requested. Android's system file picker and DownloadManager handle file selection/downloads.

## Troubleshooting

- If the web app itself blocks embedding or requires a browser-only API, that behavior must be corrected in the Apps Script web app.
- Test PDF share on a real Android device with WhatsApp/Messenger installed.
- Debug APK is not Play Store signed. For public distribution, configure a release signing key securely using GitHub Secrets.
