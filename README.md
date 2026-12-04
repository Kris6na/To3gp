# To 3GP

An Android app that converts videos to 3GP for old feature phones. Select several videos
(or share them from Gallery, WhatsApp, etc.) and they run one by one as a queue.
Output goes to `Movies/3GP`.

**Quality presets** (tap "Quality preset"):

| Preset | Resolution | FPS | Video codec | Video bitrate | Approx. size |
|---|---|---|---|---|---|
| Tiny (very old phones) | 128x96 | 10 | H.263 | 48 kbps | ~0.4 MB/min |
| Compact (small files) | 176x144 | 12 | H.263 | 96 kbps | ~0.8 MB/min |
| Strict (if another preset won't play) | 176x144 | 15 | H.263 | 128 kbps, strict | ~1.0 MB/min |
| Standard (default) | 176x144 | 15 | H.263 | 128 kbps | ~1.0-1.2 MB/min |
| Fill screen (crops, no black bars) | 176x144 | 15 | H.263 | 128 kbps | ~1.0-1.2 MB/min |
| Large (bigger screens) | 352x288 | 15 | H.263 | 256 kbps | ~2 MB/min |
| Newer (newer feature phones) | 320x240 | 15 | MPEG-4 | 256 kbps | ~2 MB/min |

All presets except Strict use sharper (Lanczos) scaling and a 4x rate-control buffer, which keeps busy
scenes from turning blurry. Strict keeps the old strict 1x buffer.

Audio is AMR-NB, mono, 8000 Hz in all built-in presets, and output files are written with
`faststart` (`moov` atom at the start) for better compatibility on old phones.

**Processing mode** (tap "Processing mode"):
- **Gentle (default):** 1 thread, lowest priority. Phone stays cool and responsive.
- **Balanced:** 2 threads, normal priority.
- **Fast:** 4 threads, normal priority.
- **Maximum:** All cores, high priority.
Thread counts are automatically capped at the device's available CPU cores.

Styled with Material 3 (including Material You dynamic colors on Android 12+), bundled **Plus Jakarta Sans** & **JetBrains Mono** typography, and automatic light/dark mode.

Requires an arm64 phone with Android 10 or newer.

The **?** button at the top opens a full-screen help guide explaining the presets, codecs,
processing modes, and troubleshooting tips.

**Custom settings:** tap "Quality preset" and choose "Custom settings..." to pick the video codec
(H.263 or MPEG-4), resolution (128x96, 176x144, 320x240, 352x288), frame rate (5, 10, 12, 15 fps),
video bitrate (48–384 kbps), audio codec (AMR-NB or AAC-LC), audio bitrate, sample rate, and
channels. Options unsupported by the selected codec are grayed out and auto-snap to valid values.
H.264 and AMR-WB are not included in the bundled ffmpeg.

**File size, thermal & stall protection:** videos **300 MB+** are labeled **Large** (with a heads-up before starting),
and videos **500 MB+** are labeled **Too large** and skipped automatically to avoid unnecessary load
on Android devices. Conversion monitors device temperature (even in the background) and stops
automatically at **45°C** or critical OS thermal throttling—just tap **Start queue** again once cool
to retry stopped items. A watchdog also fails a stuck FFmpeg job if no progress is made (90s, or 150s
in Gentle mode) so the rest of the queue can keep moving. Tap **Info** on any queued video to inspect
its source or converted 3GP metadata.

**Per-video settings:** every waiting video has a **Config** button. There you can pick its
video stream or audio track (for example Japanese or English, when the file has several) and give it
its own custom encoding settings. Videos you don't change follow the main Quality preset;
"Use default" in the dialog goes back to it. Subtitles are always dropped.

## Build (no computer setup needed)
1. Push this folder to the `main` branch of a GitHub repo.
2. Add your signing key as secrets (next section). Do this once.
3. Open the **Actions** tab, choose **Build APK**, press **Run workflow**.
   `libffmpeg.so` and the font assets are bundled directly in the repo, so builds skip external
   downloads and compile the APK immediately.
4. Download the APK from **Releases** (or the `To3gp-apk` artifact) and install it.

## Versions and releases
- The version is `MAJOR.MINOR` from the `VERSION` file (currently `3.0`) plus the workflow run number,
  e.g. `3.0.12`. The run number goes up on every build, so each build is newer than the last.
  To start a new release line (say `3.1`), edit `VERSION` and push.
- When you run the workflow with **Publish** ticked (the default) and your signing secrets are set,
  it creates a GitHub Release tagged `v3.0.12` with the signed APK and a `.sha256` checksum.
  Find it under **Releases** on the repo page. Without signing secrets nothing is published.
- To only test a build without publishing, untick **Publish** when you press Run workflow.
- **Cleanup** is unticked by default. Tick it when running the workflow to prune older releases,
  tags, and workflow runs (keeping the latest 3).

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
Edit `FFMPEG_TAG` in `scripts/build_ffmpeg.sh` (a tag from github.com/FFmpeg/FFmpeg), run
`scripts/build_ffmpeg.sh` (or `scripts/save_assets_in_repo.sh`) to rebuild
`app/src/main/jniLibs/arm64-v8a/libffmpeg.so`, commit the updated binary, and push.

## Permissions
- `MANAGE_EXTERNAL_STORAGE` (All files access): requested on first launch (Android 11+).
  If granted, videos are read directly from storage and output is written to Movies/3GP.
  If denied, the app copies each video to temporary storage first and saves via MediaStore
  (needs extra free space for large videos).
- Notifications: requested on first launch (Android 13+) to show conversion progress. Conversion runs as a foreground service.
- Note: Google Play only allows All files access for apps that qualify in its policy declaration form.

## Stopping
- **Stop all** (the Start button while running) halts the current video and the rest of the queue.
- Each video has its own button: **Stop** (current one, queue carries on), **Skip** (waiting one),
  or **Remove** (when the queue is idle). Stopped/failed items can be retried with Start queue.

## License
The app's code is under GPL-3.0 (see `LICENSE`). It bundles FFmpeg (LGPL v3) and opencore-amr
(Apache 2.0); see `THIRD_PARTY_NOTICES.md`.
