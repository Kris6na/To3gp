package com.example.to3gp

import android.content.Context
import java.util.Locale
import kotlin.math.abs

/**
 * Output quality presets plus the user's Custom mode.
 * Note: the H.263 encoder only allows 128x96, 176x144 and 352x288.
 */
object Presets {

    class Preset(
        val id: String,
        val name: String,
        val isDefault: Boolean = false,
        val desc: String,
        val w: Int,
        val h: Int,
        val fps: Int,
        val codec: String,          // ffmpeg video encoder: h263 or mpeg4
        val vBitrate: String,       // for ffmpeg, e.g. "128k"
        val vBps: Int,              // same, as a number (for size estimates)
        val aBitrate: String,       // AMR-NB mode or AAC-LC bitrate, e.g. "12.2k"
        val aBps: Int,
        val aCodec: String = "amr", // amr, aac (legacy: none)
        val aSampleRate: Int = 8000,
        val aChannels: Int = 1,
        val bufMult: Int = 1,            // ffmpeg -bufsize = bitrate x this (bigger = fewer blurry dips)
        val maxPct: Int = 100,           // ffmpeg -maxrate = bitrate x this / 100 (100 = strict cap)
        val sharpScale: Boolean = false, // lanczos scaling instead of the default bicubic
        val fit: String = "pad"          // pad = black bars, fill = crop to fill, stretch = ignore aspect
    ) {
        val totalBps: Int get() = vBps + aBps

        val videoCodecName: String
            get() = when (codec) {
                "mpeg4" -> "MPEG-4"
                else -> "H.263"
            }

        val audioCodecName: String
            get() = when (aCodec) {
                "aac" -> "AAC-LC"
                "none" -> "No audio"
                else -> "AMR-NB"
            }

        /** Approximate output size per minute in MiB (raw stream bitrate). */
        fun mbPerMin(): String {
            val mb = totalBps * 60.0 / 8.0 / 1048576.0
            return String.format(Locale.US, "~%.1f MB/min", mb)
        }

        /** Compact monospace technical summary shown in popups and main screen subtitle. */
        fun techLine(): String {
            val vKbps = vBps / 1000
            return if (id == "custom") {
                val ch = if (aChannels == 2) "Stereo" else "Mono"
                val aPart = when (aCodec) {
                    "none" -> "No audio"
                    else -> "$audioCodecName ${aBitrate.removeSuffix("k")}k · $ch"
                }
                "${w}×$h · $videoCodecName · $fps fps · $vKbps kbps · $aPart · ${mbPerMin()}"
            } else {
                "${w}×$h · $videoCodecName · $fps fps · $vKbps kbps · ${mbPerMin()}"
            }
        }

        /** Concise summary for per-video overrides in the queue list. */
        fun shortSummary(): String {
            val aPart = when (aCodec) {
                "none" -> "no audio"
                "aac" -> "AAC-LC ${aBitrate} ${aSampleRate}Hz ${if (aChannels == 2) "stereo" else "mono"}"
                else -> "AMR-NB ${aBitrate}"
            }
            val extras = mutableListOf<String>()
            if (bufMult > 1) extras.add("buffer ${bufMult}×")
            if (maxPct > 100) extras.add("peak ${maxPct}%")
            if (sharpScale) extras.add("sharp")
            if (fit == "fill") extras.add("crop")
            if (fit == "stretch") extras.add("stretch")
            val tuning = if (extras.isEmpty()) "" else " · ${extras.joinToString(", ")}"
            return "${w}×$h · $videoCodecName · $fps fps · ${vBps / 1000} kbps · $aPart$tuning"
        }

        /** ffmpeg -vf chain: frame-rate drop, then scale (+pad or crop), then pixel format. */
        fun videoFilter(): String {
            val flags = if (sharpScale) ":flags=lanczos" else ""
            val fitChain = when (fit) {
                "fill" -> "scale=$w:$h:force_original_aspect_ratio=increase$flags,crop=$w:$h"
                "stretch" -> "scale=$w:$h$flags"
                else -> "scale=$w:$h:force_original_aspect_ratio=decrease$flags," +
                    "pad=$w:$h:(ow-iw)/2:(oh-ih)/2"
            }
            return "fps=$fps,$fitChain,setsar=1,format=yuv420p"
        }

        /** ffmpeg -bufsize value, e.g. "640k". */
        fun bufSize(): String = "${vBps * bufMult / 1000}k"

        /** ffmpeg -maxrate value, e.g. "160k" (equal to the bitrate unless Peak limit is raised). */
        fun maxRate(): String = "${vBps * maxPct / 100 / 1000}k"

        /** ffmpeg audio options for this preset. */
        fun audioArgs(): List<String> = when (aCodec) {
            "none" -> listOf("-an")
            "aac" -> listOf(
                "-c:a", "aac",
                "-profile:a", "aac_low",
                "-ar", aSampleRate.toString(),
                "-ac", aChannels.toString(),
                "-b:a", aBitrate
            )
            else -> listOf(
                "-c:a", "libopencore_amrnb",
                "-ar", "8000",
                "-ac", "1",
                "-b:a", aBitrate
            )
        }
    }

    val all = listOf(
        Preset(
            id = "tiny",
            name = "Tiny",
            desc = "Very old phones. Smallest files.",
            w = 128, h = 96, fps = 10,
            codec = "h263", vBitrate = "48k", vBps = 48_000,
            aBitrate = "7.95k", aBps = 7_950,
            bufMult = 4, sharpScale = true
        ),
        Preset(
            id = "compact",
            name = "Compact",
            desc = "Small files that still look decent.",
            w = 176, h = 144, fps = 12,
            codec = "h263", vBitrate = "96k", vBps = 96_000,
            aBitrate = "7.95k", aBps = 7_950,
            bufMult = 4, sharpScale = true
        ),
        Preset(
            id = "strict",
            name = "Strict",
            desc = "Strict old-style settings. Try this if another preset won't play.",
            w = 176, h = 144, fps = 15,
            codec = "h263", vBitrate = "128k", vBps = 128_000,
            aBitrate = "12.2k", aBps = 12_200
            // bufMult 1, default scaling: identical to the old Standard
        ),
        Preset(
            id = "std2",
            name = "Standard",
            isDefault = true,
            desc = "Sharper picture. Works on most old phones.",
            w = 176, h = 144, fps = 15,
            codec = "h263", vBitrate = "128k", vBps = 128_000,
            aBitrate = "12.2k", aBps = 12_200,
            bufMult = 4, sharpScale = true
        ),
        Preset(
            id = "fill",
            name = "Fill screen",
            desc = "Like Standard, but crops to fill the frame (no black bars).",
            w = 176, h = 144, fps = 15,
            codec = "h263", vBitrate = "128k", vBps = 128_000,
            aBitrate = "12.2k", aBps = 12_200,
            bufMult = 4, sharpScale = true, fit = "fill"
        ),
        Preset(
            id = "cif",
            name = "Large",
            desc = "Phones with bigger screens.",
            w = 352, h = 288, fps = 15,
            codec = "h263", vBitrate = "256k", vBps = 256_000,
            aBitrate = "12.2k", aBps = 12_200,
            bufMult = 4, sharpScale = true
        ),
        Preset(
            id = "qvga",
            name = "Newer",
            desc = "Newer feature phones.",
            w = 320, h = 240, fps = 15,
            codec = "mpeg4", vBitrate = "256k", vBps = 256_000,
            aBitrate = "12.2k", aBps = 12_200,
            bufMult = 4, sharpScale = true
        )
    )

    // ---- Custom mode options (only formats the bundled ffmpeg can encode) ----
    val vCodecOpts = listOf("h263" to "H.263", "mpeg4" to "MPEG-4")
    val sizeOpts = listOf("128x96", "176x144", "320x240", "352x288")
    val h263Sizes = listOf("128x96", "176x144", "352x288")
    val fpsOpts = listOf(5, 10, 12, 15)
    val vBrOpts = listOf(48, 64, 80, 96, 128, 160, 192, 256, 320, 384) // kbps
    val aCodecOpts = listOf("amr" to "AMR-NB", "aac" to "AAC-LC")
    val amrBrOpts = listOf("4.75", "5.15", "5.9", "6.7", "7.4", "7.95", "10.2", "12.2") // kbps
    val aacBrOpts = listOf("32", "48", "64", "96", "128")                               // kbps
    val allSampleRateOpts = listOf(8000, 16000, 22050, 44100)
    val aacSampleRateOpts = listOf(16000, 22050, 44100)
    val channelOpts = listOf(1 to "Mono", 2 to "Stereo")

    // Picture-quality tuning (Custom / per-video Config)
    val bufOpts = listOf(
        1 to "Strict (1×)", 2 to "Balanced (2×)", 4 to "Smooth (4×)", 6 to "Extra smooth (6×)"
    )
    val maxOpts = listOf(
        100 to "Same as bitrate (safest)", 125 to "Slightly higher (1.25×)", 150 to "Higher (1.5×)"
    )
    val scaleOpts = listOf(false to "Standard", true to "Sharp (Lanczos)")
    val fitOpts = listOf("pad" to "Black bars", "fill" to "Crop to fill", "stretch" to "Stretch")

    fun audioBitrateOptions(aCodec: String): List<String> =
        if (aCodec == "aac") aacBrOpts else amrBrOpts

    fun defaultAudioBitrate(aCodec: String): String =
        if (aCodec == "aac") "64" else "12.2"

    fun sampleRateOptions(aCodec: String): List<Int> =
        if (aCodec == "aac") aacSampleRateOpts else listOf(8000)

    fun defaultSampleRate(aCodec: String): Int =
        if (aCodec == "aac") 44100 else 8000

    fun nearestInt(target: Int, allowed: List<Int>): Int =
        allowed.minByOrNull { abs(it - target) } ?: allowed.first()

    fun nearestAudioBitrate(current: String, allowed: List<String>): String {
        val v = current.toDoubleOrNull() ?: return allowed.first()
        return allowed.minByOrNull { abs((it.toDoubleOrNull() ?: 0.0) - v) } ?: allowed.first()
    }

    fun nearestSize(size: String, allowed: List<String>): String {
        if (size in allowed) return size
        if (size == "320x240" && "176x144" in allowed) return "176x144"
        val parts = size.split("x")
        val area = (parts.getOrNull(0)?.toIntOrNull() ?: 176) * (parts.getOrNull(1)?.toIntOrNull() ?: 144)
        return allowed.minByOrNull { s ->
            val p = s.split("x")
            abs(p[0].toInt() * p[1].toInt() - area)
        } ?: "176x144"
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    /** Builds the Custom preset from saved settings (with safe fallbacks). */
    fun custom(ctx: Context): Preset {
        val p = prefs(ctx)
        val codec = (p.getString("c_vcodec", "h263") ?: "h263")
            .let { c -> if (vCodecOpts.any { it.first == c }) c else "h263" }
        val allowedSizes = if (codec == "h263") h263Sizes else sizeOpts
        val savedSize = p.getString("c_size", "176x144") ?: "176x144"
        val size = nearestSize(savedSize, allowedSizes)

        val fps = nearestInt(p.getInt("c_fps", 15), fpsOpts)
        val vkbps = nearestInt(p.getInt("c_vbr", 128), vBrOpts)

        val aCodec = (p.getString("c_acodec", "amr") ?: "amr")
            .let { c -> if (aCodecOpts.any { it.first == c }) c else "amr" }
        val allowedAbr = audioBitrateOptions(aCodec)
        val savedAbr = p.getString("c_abr", defaultAudioBitrate(aCodec)) ?: defaultAudioBitrate(aCodec)
        val abr = if (savedAbr in allowedAbr) savedAbr else nearestAudioBitrate(savedAbr, allowedAbr)

        val allowedSr = sampleRateOptions(aCodec)
        val savedSr = p.getInt("c_ar", defaultSampleRate(aCodec))
        val sr = if (savedSr in allowedSr) savedSr else nearestInt(savedSr, allowedSr)

        val savedCh = p.getInt("c_ac", 1)
        val ch = if (aCodec == "aac" && savedCh == 2) 2 else 1

        val buf = nearestInt(p.getInt("c_buf", 4), bufOpts.map { it.first })
        val maxPct = nearestInt(p.getInt("c_max", 100), maxOpts.map { it.first })
        val sharp = p.getBoolean("c_sharp", true)
        val fit = (p.getString("c_fit", "pad") ?: "pad").let { f -> if (fitOpts.any { it.first == f }) f else "pad" }

        return build(codec, size, fps, vkbps, aCodec, abr, sr, ch, buf, maxPct, sharp, fit)
    }

    /** Makes a preset from individual settings (used by Custom mode and per-video settings). */
    fun build(
        codec: String,
        size: String,
        fps: Int,
        vkbps: Int,
        aCodec: String,
        abr: String,
        sampleRate: Int = defaultSampleRate(aCodec),
        channels: Int = 1,
        bufMult: Int = 4,
        maxPct: Int = 100,
        sharpScale: Boolean = true,
        fit: String = "pad"
    ): Preset {
        val wh = size.split("x")
        val w = wh[0].toInt()
        val h = wh[1].toInt()
        val aBps = if (aCodec == "none") 0 else (abr.toDouble() * 1000).toInt()
        val sr = if (aCodec == "aac") sampleRate else 8000
        val ch = if (aCodec == "aac" && channels == 2) 2 else 1
        return Preset(
            id = "custom",
            name = "Custom",
            desc = "",
            w = w, h = h, fps = fps,
            codec = codec, vBitrate = "${vkbps}k", vBps = vkbps * 1000,
            aBitrate = if (aCodec == "none") "0" else "${abr}k",
            aBps = aBps,
            aCodec = aCodec,
            aSampleRate = sr,
            aChannels = ch,
            bufMult = bufMult,
            maxPct = maxPct,
            sharpScale = sharpScale,
            fit = fit
        )
    }

    fun current(ctx: Context): Preset {
        val id = prefs(ctx).getString("preset", "std2")
        if (id == "custom") return custom(ctx)
        // old saved ids (std, qcif64, ...) no longer exist and fall back to the default
        return all.firstOrNull { it.id == id } ?: all.first { it.isDefault }
    }
}
