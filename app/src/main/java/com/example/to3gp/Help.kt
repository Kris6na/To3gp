package com.example.to3gp

/** Structured content for the Help full-screen dialog (the ? button). */
object Help {

    data class Item(val name: String, val desc: String)

    data class Section(
        val title: String,
        val intro: String? = null,
        val items: List<Item> = emptyList()
    )

    val sections = listOf(
        Section(
            title = "QUALITY PRESETS",
            items = listOf(
                Item(
                    "Tiny (128x96)",
                    "For very old phones with tiny screens. Files are the smallest, about 0.4 MB per minute, but the picture is very blurry."
                ),
                Item(
                    "Standard (176x144)",
                    "The best starting point. Works on most old phones. About 1 MB per minute."
                ),
                Item(
                    "Compatibility (176x144, low bitrate)",
                    "Same size as Standard, but the video data rate is lowered. Use it if a phone plays Standard with stutter, a green screen or no picture."
                ),
                Item(
                    "Large (352x288)",
                    "For phones with bigger screens. Sharper picture, but older phones may refuse to play it. About 1.9 MB per minute."
                ),
                Item(
                    "Newer (320x240)",
                    "For feature phones from the late 2000s and later. About 1.9 MB per minute."
                ),
                Item(
                    "Custom",
                    "Choose every value yourself. Options that the chosen codec can't use are grayed out."
                )
            )
        ),
        Section(
            title = "VIDEO CODEC",
            items = listOf(
                Item(
                    "H.263",
                    "The oldest and most widely supported video format in 3GP files. Almost every old phone can play it. It only allows fixed sizes: 128x96, 176x144 and 352x288."
                ),
                Item(
                    "MPEG-4",
                    "A newer format with better quality at the same file size. It allows more sizes (like 320x240) and frame rates, but very old phones may not play it."
                )
            )
        ),
        Section(
            title = "RESOLUTION",
            intro = "The width and height of the picture in pixels. Match it to the phone's screen. A bigger size looks sharper but makes a larger file and is harder for old phones to decode."
        ),
        Section(
            title = "FRAME RATE",
            intro = "How many pictures are shown per second. 15 fps is the safe choice for old phones. Higher gives smoother motion but can cause stutter on weak phones. Lower saves space, but motion looks choppy."
        ),
        Section(
            title = "VIDEO BITRATE",
            intro = "How much data is used for each second of video, in kilobits per second. Higher means better quality and bigger files. Lower means smaller files but blocky video. Old phones often fail above 128 kbps."
        ),
        Section(
            title = "AUDIO CODEC",
            items = listOf(
                Item(
                    "AMR-NB",
                    "A voice-quality format made for phones. Mono, 8000 Hz only. Supported by every 3GP phone. Music sounds thin, but speech is clear."
                ),
                Item(
                    "AAC-LC",
                    "Better sound quality, good for music and dialogue. Newer feature phones only. Many old phones will play the video with no sound."
                )
            )
        ),
        Section(
            title = "AUDIO BITRATE",
            intro = "How much data is used for each second of audio, in kilobits per second. Higher means clearer sound and larger files. AMR-NB uses 4.75 to 12.2 kbps (12.2 kbps gives the clearest voice and is the safest choice). AAC-LC uses 32 to 128 kbps; 64 kbps is a good balance for feature phones."
        ),
        Section(
            title = "SAMPLE RATE",
            intro = "How many times per second the audio is measured, in Hertz (Hz). Higher rates keep more high-frequency detail for cleaner music, while lower rates sound muffled like a phone call. AMR-NB is fixed at 8000 Hz. With AAC-LC you can pick 16000, 22050 or 44100 Hz — try 22050 Hz if an older phone rejects 44100 Hz."
        ),
        Section(
            title = "CHANNELS",
            intro = "How many separate audio streams are stored in the file.",
            items = listOf(
                Item(
                    "Mono",
                    "A single audio channel. Required by AMR-NB, produces smaller files, and matches the single speaker on most old phones."
                ),
                Item(
                    "Stereo",
                    "Separate left and right channels for headphones or dual-speaker phones. Available with AAC-LC only, and works best at 64 kbps or higher."
                )
            )
        ),
        Section(
            title = "PROCESSING MODE",
            intro = "Controls how hard your phone works during conversion.",
            items = listOf(
                Item(
                    "Gentle",
                    "1 thread, lowest priority. Slowest, but the phone stays cool and usable."
                ),
                Item(
                    "Balanced",
                    "2 threads, normal priority. A good middle choice."
                ),
                Item(
                    "Fast",
                    "4 threads. Quicker, but the phone may warm up."
                ),
                Item(
                    "Maximum",
                    "all cores, high priority. Fastest, but the phone may lag, heat up or drain the battery quickly."
                )
            )
        ),
        Section(
            title = "TROUBLESHOOTING",
            items = listOf(
                Item("Video won't play", "Try Compatibility. If that fails, try Tiny."),
                Item("Picture but no sound", "Set the audio codec to AMR-NB."),
                Item("Picture is too blurry", "Try Large or Newer, or raise the video bitrate."),
                Item("Conversion is too slow", "Raise the processing mode."),
                Item("Phone gets hot or lags while converting", "Lower the processing mode. Conversion also stops automatically if the phone reaches 45°C or triggers severe thermal throttling, and can be resumed once cool."),
                Item("Video marked Too large / skipped", "Videos 300 MB or larger are labeled Large. Videos 500 MB or larger are skipped automatically to prevent excessive load on Android.")
            )
        )
    )
}
