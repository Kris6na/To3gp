package com.example.to3gp

/** Text of the Help popup (the ? button). Written as "if this happens, try that". */
object Help {
    val TEXT = """
QUICK START
1. Tap "Add videos" (or share videos to this app from Gallery or WhatsApp).
2. Check the Quality button. Standard is a good start.
3. Tap "Start queue". Finished files are in Movies/3GP.
Tip: always convert one short clip first and play it on the phone before doing a whole series.

WHICH QUALITY?
- Tiny (128x96): very old phones with tiny screens. Smallest files.
- Standard (176x144): works on most old phones. Start here.
- Strict (176x144, low bitrate): use it when Standard files will not play on the phone. Same picture size, but with a stricter limit that suits fussy phones.
- Large (352x288): phones with bigger screens that play bigger videos.
- Newer (320x240): newer feature phones. Uses a more flexible video format.
- Custom: choose every setting yourself.

A VIDEO WON'T PLAY ON THE PHONE
1. Try Strict.
2. Still no? Try Tiny.
3. No sound? Use AMR-NB audio (the default). It is the safest for old phones.
4. Phone says "format not supported"? Use H.263 video with AMR-NB audio and a size of 176x144.
5. Plays but jerky? Lower the frame rate or bitrate in Custom or in the video's Config.

WORDS EXPLAINED
- H.263: the old video format almost every 3GP phone understands. Only 3 sizes are allowed: 128x96, 176x144, 352x288.
- MPEG-4: a newer video format. Any size, better quality, but needs a newer phone.
- AMR-NB: voice-quality audio, mono. Works on practically every 3GP phone. Music sounds thin.
- AAC: better sound for music. Newer phones only.
- Bitrate (kbps): how much data per second. Higher = better picture and bigger file, but old phones refuse bitrates that are too high.
- FPS (frames per second): fewer frames = smaller file and less smooth.
- Not included: H.264 video and AMR-WB audio.

PER-VIDEO SETTINGS (Config button on each video)
- Audio track: pick the language when a file has several (for example Japanese or English). Tracks are in the order of the file. If a language is not shown, convert a short test clip to find out.
- Own settings: give one video its own codec, size and bitrate.
- "Use default" goes back to the main Quality setting.
- Videos without changes follow the main Quality button.

SUBTITLES
Subtitles that are separate tracks are removed (3GP phones cannot show them). For subtitles, use a file with the subtitles burned into the picture, or use an English dub.

BUTTONS
- Stop all: stops the current video and the rest of the queue.
- Stop / Skip / Remove (on a video): stop the current one, skip a waiting one, or remove it when idle.
- CPU: Auto is gentle while you use the phone and faster when the screen is off. Gentle is slowest but lightest. Full is fastest.
- All files access: lets the app read videos directly. Without it, each video is copied to temporary space first, which needs extra free space.

FILE SIZE
Roughly 1 MB per minute with Standard. Tiny is about half. Large is about twice. The estimate is shown under each video.
""".trimIndent()
}
