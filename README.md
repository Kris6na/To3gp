# To 3GP

Converts videos (select several, they run one by one as a queue) to 3GP for old feature phones: H.263, 176x144, 15 fps, AMR-NB mono 8 kHz.
Output goes to Movies/3GP.

## Build
1. Create a GitHub repo and push this folder to the `main` branch.
2. Open the Actions tab, wait for "Build APK" (first run ~10-15 min, ffmpeg is compiled; later runs are cached).
3. Download the `To3gp-apk` artifact, unzip, install `app-debug.apk` (arm64 phones, Android 10+).

## Change ffmpeg version
Edit `FFMPEG_TAG` in `scripts/build_ffmpeg.sh` (a tag from github.com/FFmpeg/FFmpeg), push, rebuild.

## Permissions
- `MANAGE_EXTERNAL_STORAGE` (All files access): requested on first launch (Android 11+).
  If granted, output is written directly to Movies/3GP. If denied, the app falls back to MediaStore.
- Note: Google Play only allows this permission for apps that qualify in its policy declaration form.

## Signing key (Play Store)
Never commit your keystore. Create it once on your own computer:

    keytool -genkeypair -v -keystore upload-key.jks -alias upload \
      -keyalg RSA -keysize 2048 -validity 10000

Convert it to base64:
- Linux/Termux: `base64 -w0 upload-key.jks`
- macOS: `base64 -i upload-key.jks`
- Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("upload-key.jks"))`

Add 4 repository secrets (Settings > Secrets and variables > Actions):
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` (e.g. upload), `KEY_PASSWORD`.

Re-run the workflow. It prints the key's SHA-1/SHA-256 fingerprint and uploads
`To3gp-signed-release` (an .aab for Play Console and a signed .apk).
Back up the .jks and passwords somewhere safe.

## Before publishing
Set a unique `applicationId` in `app/build.gradle.kts` (Play rejects `com.example.*`).

## Updating without uninstalling
Every build is signed with the same static key (`keystore/to3gp-static.p12`, committed in the repo),
and the version number increases with each GitHub run. Install each new APK over the old one.
- Keep the repo PRIVATE: anyone with this keystore can sign apps that update yours.
- Never delete or replace the keystore file, or updates will need an uninstall again.
- If you installed an earlier build (signed with a random debug key), uninstall it once.
- For Play Store uploads use your own secret key (see above); an APK signed with the static key
  can't update a copy installed from Play, and vice versa.

## License
App code: MIT (see `LICENSE`; put your name in the copyright line).
Bundled ffmpeg: LGPL v3. See `THIRD_PARTY_NOTICES.md` and `licenses/`.
If you distribute the APK, keep these files with it (for example, link to the repo).

## Stopping
- **Stop all** (the Start button while running) halts the current video and the rest of the queue.
- Each video has its own button: **Stop** (current one, queue carries on), **Skip** (waiting one),
  or **Remove** (when the queue is idle). Stopped/failed items can be retried with Start queue.
