package com.example.to3gp

import android.content.Context

/** Output quality presets. Note: the H.263 encoder only allows 128x96, 176x144 and 352x288. */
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
        val aBps: Int
    ) {
        val totalBps: Int get() = vBps + aBps
    }

    val all = listOf(
        Preset("tiny", "128x96, very old phones (H.263)", 128, 96, 10, "h263", "48k", 48_000, "7.95k", 7_950),
        Preset("std", "176x144, standard (H.263)", 176, 144, 15, "h263", "128k", 128_000, "12.2k", 12_200),
        Preset("cif", "352x288, larger (H.263)", 352, 288, 15, "h263", "256k", 256_000, "12.2k", 12_200),
        Preset("qvga", "320x240, newer phones (MPEG-4)", 320, 240, 15, "mpeg4", "256k", 256_000, "12.2k", 12_200)
    )

    fun current(ctx: Context): Preset {
        val id = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).getString("preset", "std")
        return all.firstOrNull { it.id == id } ?: all[1]
    }
}
