package com.example.to3gp

object Help {

    data class Item(val name: String, val desc: String)

    data class Section(
        val title: String,
        val intro: String? = null,
        val items: List<Item> = emptyList()
    )

    /** Concise 1-line decision tips shown inside the Config / Custom option pickers. */
    val configTips = mapOf(
        "preset" to "Load any preset's values as a starting point, then fine-tune below.",
        "video_stream" to "Choose which video stream to convert when the file has more than one.",
        "v_codec" to "H.263 works on almost every old phone; MPEG-4 looks better on newer ones.",
        "resolution" to "Match the phone's screen. Bigger looks sharper but is harder to decode.",
        "fps" to "15 fps is safest for old phones. Lower saves space; higher can stutter.",
        "v_bitrate" to "Higher looks sharper with larger files. Some old phones struggle above 128 kbps.",
        "buffer" to "Lets busy scenes borrow bits from easy ones. Strict (1×) is safest for very old phones.",
        "peak" to "Highest momentary bitrate allowed. Same as bitrate is safest; higher can be rejected.",
        "scaling" to "Sharp (Lanczos) keeps more fine detail when shrinking the picture.",
        "fit" to "Black bars shows the whole frame; Crop fills the screen (great for vertical videos).",
        "audio_track" to "Choose which audio language or track to keep.",
        "a_codec" to "AMR-NB works on every 3GP phone; AAC-LC sounds better but only on newer phones.",
        "a_bitrate" to "Higher sounds clearer. 12.2 kbps is best for AMR-NB; 64 kbps is balanced for AAC-LC.",
        "sample_rate" to "Higher keeps more detail. AMR-NB is fixed at 8000 Hz; try 22050 Hz if 44100 Hz fails.",
        "channels" to "Mono is required for AMR-NB and single-speaker phones; Stereo is AAC-LC only."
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
                    "Compact (176x144, 12 fps)",
                    "Smaller files that still look decent. About 0.8 MB per minute."
                ),
                Item(
                    "Strict (176x144)",
                    "Strict, old-style settings. Use it if a phone plays another preset with stutter, a green screen or no picture."
                ),
                Item(
                    "Standard (176x144)",
                    "The best starting point: sharper picture, works on most old phones. About 1.0 to 1.2 MB per minute."
                ),
                Item(
                    "Fill screen (176x144)",
                    "Like Standard, but the video is cropped to fill the whole frame instead of showing black bars. Good for phone videos filmed upright."
                ),
                Item(
                    "Large (352x288)",
                    "For phones with bigger screens. Sharper picture, but older phones may refuse to play it. About 2 MB per minute."
                ),
                Item(
                    "Newer (320x240)",
                    "For feature phones from the late 2000s and later. About 2 MB per minute."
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
            intro = "How much data is used for each second of video, in kilobits per second. Higher means better quality and bigger files. Lower means smaller files but blocky video. Some old phones struggle above 128 kbps. If a phone rejects Standard, try Strict."
        ),
        Section(
            title = "QUALITY BUFFER",
            intro = "Lets busy scenes borrow data from easy ones, so the picture doesn't turn blurry when the action picks up. Bigger is smoother but makes files a little larger. Strict (1×) is the old behaviour and the safest for very old phones."
        ),
        Section(
            title = "PEAK LIMIT",
            intro = "The highest data rate allowed for a moment of video. Same as bitrate is the safest. Raising it can look better but some phones refuse files with spikes."
        ),
        Section(
            title = "SCALING",
            intro = "How the picture is shrunk to the phone's size. Sharp (Lanczos) keeps more fine detail than Standard and is on by default."
        ),
        Section(
            title = "PICTURE FIT",
            items = listOf(
                Item("Black bars", "Shows the whole picture and fills the leftover space with black. Upright phone videos will look small."),
                Item("Crop to fill", "Fills the whole frame and cuts off the edges. Best for videos filmed upright."),
                Item("Stretch", "Fills the frame by squashing or stretching the picture. People will look distorted unless the video is already 4:3 or 11:9.")
            )
        ),
        Section(
            title = "START FROM",
            intro = "In Custom settings and per-video Config, load any preset's values and then change only what you need."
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
            title = "PERMISSIONS & BACKGROUND",
            intro = "Tap the shield button next to ? in the top bar anytime to review permissions and background settings.",
            items = listOf(
                Item("Notifications", "Shows live conversion progress and keeps Android from treating the active conversion as a low-priority background task."),
                Item("All-files access", "Reads videos directly and saves to Movies/3GP without making temporary copies that eat up storage."),
                Item("Unrestricted background activity", "Exempts To 3GP from Android battery optimization so conversions keep running when the screen turns off."),
                Item("Keep screen on while converting", "Optional toggle in the Permissions & background screen. Keeps the screen awake only while a queue is actively running, as a fallback on phones with aggressive background killers.")
            )
        ),
        Section(
            title = "TROUBLESHOOTING",
            items = listOf(
                Item("Video won't play", "Try Strict. If that fails, try Tiny."),
                Item("Picture but no sound", "Set the audio codec to AMR-NB."),
                Item("Picture is too blurry", "Try Fill screen for upright videos, or Large or Newer, or raise the video bitrate."),
                Item("Conversion is too slow", "Raise the processing mode."),
                Item("Conversion stops when screen turns off", "Open the Permissions & background screen (shield icon next to ?), allow Unrestricted background activity, or enable Keep screen on while converting."),
                Item("Phone gets hot or lags while converting", "Lower the processing mode. Conversion also stops automatically if the phone reaches 45°C or triggers severe thermal throttling, and can be resumed once cool."),
                Item("Video marked Too large / skipped", "Videos 300 MB or larger are labeled Large. Videos 500 MB or larger are skipped automatically to prevent excessive load on Android.")
            )
        )
    )
}
