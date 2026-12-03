# To 3GP

An Android app that converts videos to 3GP for old feature phones. Select several videos
(or share them from Gallery, WhatsApp, etc.) and they run one by one as a queue.
Output goes to `Movies/3GP`.

**Presets** (tap "Quality"):

| Preset | Size | FPS | Video codec |
|---|---|---|---|
| Tiny (very old phones) | 128x96 | 10 | H.263 |
| Standard (default) | 176x144 | 15 | H.263 |
| Strict (if Standard won't play) | 176x144 | 15 | H.263, total under 64 kbps |
| Large | 352x288 | 15 | H.263 |
| Newer (newer feature phones) | 320x240 | 15 | MPEG-4 |

Audio is AMR-NB, mono, 8 kHz in the built-in presets. The **CPU** button switches between Auto (gentle while
you use the phone), Gentle and Full speed.

The app follows your phone's light or dark mode.

Requires an arm64 phone with Android 10 or newer.

The **?** button at the top opens a help guide that explains the presets, the codec terms and what to try when a video won't play.

**Custom mode:** tap "Quality" and choose "Custom settings..." to pick the video codec
(H.263 or MPEG-4), size, frame rate, video bitrate, and the audio codec (AMR-NB, AAC or no audio)
with its bitrate. H.263 only supports 128x96, 176x144 and 352x288. H.264 and AMR-WB are not
included in the bundled ffmpeg.

**Per-video settings:** every waiting video has a **Config** button. There you can pick its
audio track (for example Japanese or English, when the file has several) and give it its own
codec, size, frame rate and bitrate. Videos you don't change follow the main Quality setting;
"Use default" in the dialog goes back to it. Subtitles are always dropped.

## Build (no computer setup needed)
1. Push this folder to the `main` branch of a GitHub repo.
2. Add your signing key as secrets (next section). Do this once.
3. Open the **Actions** tab, choose **Build APK**, press **Run workflow**.
   The first run takes ~10-15 minutes because ffmpeg is compiled; later runs are cached.
4. Download the APK from **Releases** (or the `To3gp-apk` artifact) and install it.

## Versions and releases
- The version is `MAJOR.MINOR` from the `VERSION` file (default `1.0`) plus the workflow run number,
  e.g. `1.0.12`. The run number goes up on every build, so each build is newer than the last.
  To start a new release line (say 1.1), edit `VERSION` and push.
- When you run the workflow with **Publish** ticked (the default) and your signing secrets are set,
  it creates a GitHub Release tagged `v1.0.12` with the signed APK and a `.sha256` checksum.
  Find it under **Releases** on the repo page. Without signing secrets nothing is published.
- To only test a build without publishing, untick **Publish** when you press Run workflow.

## Signing key (do this once, keep it safe)
Every update must be signed with the same key, otherwise Android asks you to uninstall first.
**Never put the key file in the repo** (`.gitignore` blocks common key file types).

Create the key on your own computer:

    keytool -genkeypair -v -keystore upload-key.jks -alias upload \
      -keyalg RSA -keysize 2048 -validity 10000

Convert it to base64:
- Linux/Termux: `base64 -w0 upload-key.jks`
- macOS: `base64 -i upload-key.jks`
- Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("upload-key.jks"))`

Add 4 repository secrets (Settings > Secrets and variables > Actions):
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` (e.g. `upload`), `KEY_PASSWORD`.

Run the workflow again. It prints the key's fingerprint and also uploads `To3gp-aab`
(for Play Console). **Back up the .jks file and the passwords somewhere safe.** If you lose
them, you can't publish updates to the same app.

If you run the workflow without the secrets, it still builds, but signs with a temporary key.
Such an APK can be installed for testing, but can't update an app signed with your real key.

## Change ffmpeg version
Edit `FFMPEG_TAG` in `scripts/build_ffmpeg.sh` (a tag from github.com/FFmpeg/FFmpeg), push, rebuild.

## Permissions
- `MANAGE_EXTERNAL_STORAGE` (All files access): requested on first launch (Android 11+).
  If granted, videos are read directly from storage and output is written to Movies/3GP.
  If denied, the app copies each video to temporary storage first and saves via MediaStore
  (needs extra free space for large videos).
- Notifications: shows conversion progress. Conversion runs as a foreground service.
- Note: Google Play only allows All files access for apps that qualify in its policy declaration form.

## Stopping
- **Stop all** (the Start button while running) halts the current video and the rest of the queue.
- Each video has its own button: **Stop** (current one, queue carries on), **Skip** (waiting one),
  or **Remove** (when the queue is idle). Stopped/failed items can be retried with Start queue.

## License
The app's code is under GPL-3.0 (see `LICENSE`). It bundles FFmpeg (LGPL v3) and opencore-amr
(Apache 2.0); see `THIRD_PARTY_NOTICES.md`.
