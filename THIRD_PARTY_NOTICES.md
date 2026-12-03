# Third-party notices

## FFmpeg (bundled as `libffmpeg.so`)
- Project: https://ffmpeg.org  |  Source: https://github.com/FFmpeg/FFmpeg
- Version: tag set by `FFMPEG_TAG` in `scripts/build_ffmpeg.sh` (default `n6.1.1`)
- License: GNU LGPL v3 (built with `--enable-version3`, without `--enable-gpl`).
  Full text: `licenses/COPYING.LGPLv3` (which refers to `licenses/COPYING.GPLv3`).
- Build configuration: see `scripts/build_ffmpeg.sh`. The complete build recipe and the
  unmodified upstream source are public, so the library can be rebuilt and replaced.
- ffmpeg runs as a separate process (`libffmpeg.so` in the app's native library folder);
  the app does not link against it.

## opencore-amr (AMR-NB encoder, linked into ffmpeg)
- Source: https://sourceforge.net/projects/opencore-amr/
- License: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0)

FFmpeg is a trademark of Fabrice Bellard, originator of the FFmpeg project.
This app is not affiliated with or endorsed by the FFmpeg project.

## Plus Jakarta Sans (UI font, fetched during build)
- Source: https://github.com/tokotype/PlusJakartaSans
- Copyright 2020 The Plus Jakarta Sans Project Authors
- License: SIL Open Font License 1.1 (https://scripts.sil.org/OFL)

## JetBrains Mono (monospace font, fetched during build)
- Source: https://github.com/JetBrains/JetBrainsMono
- Copyright 2020 JetBrains s.r.o.
- License: SIL Open Font License 1.1 (https://scripts.sil.org/OFL)
