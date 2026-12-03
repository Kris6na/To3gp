package com.example.to3gp

import android.content.Context

/**
 * Output quality presets plus the user's Custom mode.
 * Note: the H.263 encoder only allows 128x96, 176x144 and 352x288.
 */
object Presets {

    class Preset(
        val id: String,
        val label: String,
        val w: Int,
        val h: Int,
        val fps: Int,
        val codec: String,      // ffmpeg video encoder
        val vBitrate: String,   // for ffmpeg
        val vBps: Int,          // same, as a number (for size estimates)
        val aBitrate: String,   // AMR-NB mode: 4.75k 5.15k 5.9k 6.7k 7.4k 7.95k 10.2k 12.2k
        val aBps: Int,
        val aCodec: String = "amr"   // amr, aac or none
    ) {
        val totalBps: Int get() = vBps + aBps

        /** ffmpeg audio options for this preset. */
        fun audioArgs(): List<String> = when (aCodec) {
            "none" -> listOf("-an")
            "aac" -> listOf("-c:a", "aac", "-ar", "44100", "-ac", "1", "-b:a", aBitrate)
            else -> listOf("-c:a", "libopencore_amrnb", "-ar", "8000", "-ac", "1", "-b:a", aBitrate)
        }
    }

    val all = listOf(
        Preset("tiny", "Tiny: 128x96, very old phones", 128, 96, 10, "h263", "48k", 48_000, "7.95k", 7_950),
        Preset("std", "Standard: 176x144, most old phones", 176, 144, 15, "h263", "128k", 128_000, "12.2k", 12_200),
        Preset("qcif64", "Strict: 176x144, low bitrate, if Standard won't play", 176, 144, 15, "h263", "48k", 48_000, "7.95k", 7_950),
        Preset("cif", "Large: 352x288, bigger screens", 352, 288, 15, "h263", "256k", 256_000, "12.2k", 12_200),
        Preset("qvga", "Newer: 320x240, newer feature phones", 320, 240, 15, "mpeg4", "256k", 256_000, "12.2k", 12_200)
    )

    // ---- Custom mode options (only things the bundled ffmpeg can really do) ----
    val vCodecOpts = listOf("h263" to "H.263 (oldest phones)", "mpeg4" to "MPEG-4 (newer phones)")
    val sizeOpts = listOf("128x96", "160x120", "176x144", "240x180", "320x240", "352x288", "480x360", "640x480")
    val h263Sizes = listOf("128x96", "176x144", "352x288")
    val fpsOpts = listOf(10, 12, 15, 20, 24, 25, 30)
    val vBrOpts = listOf(32, 48, 64, 96, 128, 192, 256, 384, 512, 768, 1000)   // kbps
    val aCodecOpts = listOf(
        "amr" to "AMR-NB (8 kHz mono, oldest phones)",
        "aac" to "AAC (mono, newer phones)",
        "none" to "No audio"
    )
    val amrBrOpts = listOf("4.75", "5.15", "5.9", "6.7", "7.4", "7.95", "10.2", "12.2")   // kbps
    val aacBrOpts = listOf("24", "32", "48", "64", "96", "128")                          // kbps

    fun audioBitrateOptions(aCodec: String): List<String> =
        if (aCodec == "aac") aacBrOpts else amrBrOpts

    fun defaultAudioBitrate(aCodec: String): String = if (aCodec == "aac") "64" else "12.2"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    /** Builds the Custom preset from the saved settings (with safe fallbacks). */
    fun custom(ctx: Context): Preset {
        val p = prefs(ctx)
        val codec = (p.getString("c_vcodec", "h263") ?: "h263").let { c -> if (vCodecOpts.any { it.first == c }) c else "h263" }
        var size = p.getString("c_size", "176x144") ?: "176x144"
        if (size !in sizeOpts) size = "176x144"
        if (codec == "h263" && size !in h263Sizes) size = "176x144"
        val fps = p.getInt("c_fps", 15).let { if (it in fpsOpts) it else 15 }
        val vkbps = p.getInt("c_vbr", 128).let { if (it in vBrOpts) it else 128 }
        val aCodec = (p.getString("c_acodec", "amr") ?: "amr").let { c -> if (aCodecOpts.any { it.first == c }) c else "amr" }
        var abr = p.getString("c_abr", defaultAudioBitrate(aCodec)) ?: defaultAudioBitrate(aCodec)
        if (abr !in audioBitrateOptions(aCodec)) abr = defaultAudioBitrate(aCodec)

        return build(codec, size, fps, vkbps, aCodec, abr)
    }

    /** Makes a preset from individual settings (used by Custom mode and per-video settings). */
    fun build(codec: String, size: String, fps: Int, vkbps: Int, aCodec: String, abr: String): Preset {
        val wh = size.split("x")
        val w = wh[0].toInt()
        val h = wh[1].toInt()
        val aBps = if (aCodec == "none") 0 else (abr.toDouble() * 1000).toInt()
        val audioTxt = when (aCodec) {
            "none" -> "no audio"
            "aac" -> "AAC ${abr}k"
            else -> "AMR-NB ${abr}k"
        }
        return Preset(
            "custom",
            "Custom: ${w}x$h, $fps fps, ${codec.uppercase()} ${vkbps}k + $audioTxt",
            w, h, fps, codec, "${vkbps}k", vkbps * 1000,
            if (aCodec == "none") "0" else "${abr}k", aBps, aCodec
        )
    }

    fun current(ctx: Context): Preset {
        val id = prefs(ctx).getString("preset", "std")
        if (id == "custom") return custom(ctx)
        return all.firstOrNull { it.id == id } ?: all[1]
    }
}
