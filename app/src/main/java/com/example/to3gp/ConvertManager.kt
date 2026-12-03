package com.example.to3gp

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** Shared state between the UI and the background service (same process). */
object ConvertManager {

    data class VideoStreamInfo(
        val index: Int,
        val lang: String,
        val codec: String,
        val profile: String,
        val pixelFormat: String,
        val resolution: String,
        val fps: String,
        val bitrate: String,
        val title: String,
        val attachedPic: Boolean = false
    ) {
        /** Short label used in the Video stream picker in Config. */
        fun pickerLabel(): String {
            val sb = StringBuilder("Stream ").append(index + 1)
            if (lang.isNotEmpty() && !lang.equals("und", ignoreCase = true)) {
                sb.append(" (").append(lang).append(")")
            }
            if (codec.isNotEmpty()) sb.append(" ").append(codec)
            if (resolution.isNotEmpty()) sb.append(", ").append(resolution)
            if (title.isNotEmpty()) {
                val ttl = if (title.length > 28) title.take(28) + "…" else title
                sb.append(" · ").append(ttl)
            }
            return sb.toString()
        }
    }

    data class AudioStreamInfo(
        val index: Int,
        val lang: String,
        val codec: String,
        val sampleRate: String,
        val channels: String,
        val sampleFormat: String,
        val bitrate: String,
        val title: String
    ) {
        /** Short label used in the Audio track picker in Config. */
        fun pickerLabel(): String {
            val sb = StringBuilder("Track ").append(index + 1)
            if (lang.isNotEmpty() && !lang.equals("und", ignoreCase = true)) {
                sb.append(" (").append(lang).append(")")
            }
            if (codec.isNotEmpty()) sb.append(" ").append(codec)
            if (channels.isNotEmpty()) sb.append(", ").append(channels)
            if (title.isNotEmpty()) {
                val ttl = if (title.length > 28) title.take(28) + "…" else title
                sb.append(" · ").append(ttl)
            }
            return sb.toString()
        }
    }

    data class MediaInfo(
        val container: String,
        val sizeBytes: Long,
        val durationMs: Long,
        val overallBitrate: String,
        val displayPath: String,
        val videoStreams: List<VideoStreamInfo>,
        val audioStreams: List<AudioStreamInfo>,
        val readable: Boolean = true
    )

    class Item(val uri: Uri, val name: String) {
        @Volatile var status = "waiting"   // waiting, converting, done, failed, stopped, skipped
        @Volatile var error: String? = null
        @Volatile var progress = 0
        @Volatile var cancel = false
        @Volatile var sizeBytes = -1L
        @Volatile var durationMs = -1L
        @Volatile var own: Presets.Preset? = null           // own settings; null = follow the main preset
        @Volatile var videoStream = 0                       // which playable video stream to keep (0 = first)
        @Volatile var videoInfo: List<String> = emptyList() // populated by MediaExtractor on add (or Info probe)
        @Volatile var audioTrack = 0                        // which audio stream to keep (0 = first)
        @Volatile var audioInfo: List<String> = emptyList() // populated by MediaExtractor on add (or Info probe)
        @Volatile var streamsProbed = false                 // true once streams/tracks have been scanned
        @Volatile var path: String? = null                  // real source file path, if known
        @Volatile var pfd: ParcelFileDescriptor? = null     // kept open for shared videos

        // Converted 3GP output details (populated when conversion finishes)
        @Volatile var outputPath: String? = null
        @Volatile var outputUri: Uri? = null
        @Volatile var outputDisplayPath: String? = null
        @Volatile var outputSizeBytes = -1L

        // Lazy cached diagnostic metadata (populated only when Info is tapped)
        @Volatile var sourceMeta: MediaInfo? = null
        @Volatile var outputMeta: MediaInfo? = null

        fun clearOutput() {
            outputPath = null
            outputUri = null
            outputDisplayPath = null
            outputSizeBytes = -1L
            outputMeta = null
        }

        fun closeFd() {
            try { pfd?.close() } catch (e: Exception) { }
            pfd = null
        }
    }

    interface Listener {
        fun onQueueChanged()
        fun onProgress(item: Item)
        fun onLog(text: String)
    }

    // Thread-safe: the UI adds/removes items while the service is working through the queue.
    val queue = CopyOnWriteArrayList<Item>()

    @Volatile var listener: Listener? = null
    @Volatile var running = false
    @Volatile var cancelAll = false
    @Volatile var currentProc: Process? = null
    @Volatile var logText = ""

    private val inputRe = Regex("""^\s*Input #0,\s*(.+?),\s*from\s""")
    private val brandRe = Regex("""^\s*major_brand\s*:\s*(\S+)""", RegexOption.IGNORE_CASE)
    private val durRe = Regex("""Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)""")
    private val overallBrRe = Regex("""bitrate:\s*(\d+)\s*kb/s""", RegexOption.IGNORE_CASE)
    private val streamRe = Regex("""^\s*Stream #0:\d+(?:\[[^\]]*])?(?:\(([^)]+)\))?:\s*(\w+):\s*(.+)$""")
    private val titleRe = Regex("""^\s*title\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val fourccRe = Regex("""\([^)]*/\s*0x[0-9a-fA-F]+\)""")
    private val codecProfRe = Regex("""^([^\s(]+)(?:\s*\(([^)]+)\))?""")
    private val resRe = Regex("""\b(\d{2,5})x(\d{2,5})\b""")
    private val fpsRe = Regex("""\b([\d.]+)\s*fps\b""", RegexOption.IGNORE_CASE)
    private val brRe = Regex("""\b(\d+)\s*kb/s\b""", RegexOption.IGNORE_CASE)
    private val srRe = Regex("""\b(\d+)\s*Hz\b""", RegexOption.IGNORE_CASE)
    private val sampleFmtRe = Regex("""^(u8|s16|s32|s64|flt|dbl)p?$""", RegexOption.IGNORE_CASE)

    /** Asks ffmpeg to stop; force-kills it if it is still alive after 3 seconds. */
    fun killCurrent() {
        val p = currentProc ?: return
        p.destroy()
        Thread {
            try { Thread.sleep(3000) } catch (e: InterruptedException) { }
            if (p.isAlive) p.destroyForcibly()
        }.start()
    }

    fun changed() { listener?.onQueueChanged() }
    fun progress(item: Item, p: Int) { item.progress = p; listener?.onProgress(item) }
    fun log(s: String) { logText = s; listener?.onLog(s) }

    /** Estimated output size from the preset's total bitrate, +5% container overhead. */
    fun estimateOutputBytes(durationMs: Long, totalBps: Int): Long =
        if (durationMs <= 0) 0L
        else (durationMs / 1000.0 * totalBps / 8.0 * 1.05).toLong()

    fun fmtSize(b: Long): String = when {
        b >= (1L shl 30) -> String.format(Locale.US, "%.1f GB", b / 1073741824.0)
        b >= (1L shl 20) -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
        else -> "${b / 1024} KB"
    }

    fun fmtDuration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    const val LARGE_BYTES = 300L * 1024 * 1024      // 300 MB
    const val TOO_LARGE_BYTES = 500L * 1024 * 1024  // 500 MB
    const val TOO_LARGE_REASON = "Over 500 MB — skipped automatically."

    const val THERMAL_WARN_C = 42.0f                // warn user before starting
    const val THERMAL_STOP_C = 45.0f                // auto-stop conversion to protect phone
    const val THERMAL_IMMEDIATE_C = 47.0f           // stop immediately without debounce

    /** Current battery temperature in °C, or -1f if unavailable. */
    fun batteryTempC(ctx: Context): Float = try {
        val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        if (tenths > 0) tenths / 10f else -1f
    } catch (e: Exception) { -1f }

    /** OS thermal throttling level (API 29+). */
    fun thermalStatus(ctx: Context): Int = try {
        ctx.getSystemService(PowerManager::class.java).currentThermalStatus
    } catch (e: Exception) { PowerManager.THERMAL_STATUS_NONE }

    /**
     * Trust the real battery temperature when available so OEMs that report
     * THERMAL_STATUS_SEVERE early (e.g. ~38°C on ColorOS/OxygenOS) don't false-trigger.
     * Still respect OS CRITICAL/EMERGENCY states as a hard safety backstop.
     */
    fun isOverheating(ctx: Context): Boolean {
        val temp = batteryTempC(ctx)
        if (temp > 0f) {
            return temp >= THERMAL_STOP_C || thermalStatus(ctx) >= PowerManager.THERMAL_STATUS_CRITICAL
        }
        return thermalStatus(ctx) >= PowerManager.THERMAL_STATUS_SEVERE
    }

    fun isCriticalHeat(ctx: Context): Boolean {
        val temp = batteryTempC(ctx)
        if (temp > 0f) {
            return temp >= THERMAL_IMMEDIATE_C || thermalStatus(ctx) >= PowerManager.THERMAL_STATUS_EMERGENCY
        }
        return thermalStatus(ctx) >= PowerManager.THERMAL_STATUS_CRITICAL
    }

    fun isWarm(ctx: Context): Boolean {
        val temp = batteryTempC(ctx)
        if (temp > 0f) return temp >= THERMAL_WARN_C
        return thermalStatus(ctx) >= PowerManager.THERMAL_STATUS_SEVERE
    }

    fun formatTemp(tempC: Float): String = String.format(Locale.US, "%.1f°C", tempC)

    fun thermalReason(ctx: Context): String {
        val temp = batteryTempC(ctx)
        return when {
            temp >= THERMAL_STOP_C -> "phone too hot (${formatTemp(temp)})"
            temp > 0f -> "device critical thermal limit (${formatTemp(temp)})"
            else -> "device thermal throttling"
        }
    }

    fun isTooLarge(item: Item): Boolean =
        item.sizeBytes >= TOO_LARGE_BYTES

    fun isLarge(item: Item): Boolean =
        item.sizeBytes in LARGE_BYTES until TOO_LARGE_BYTES

    /** Resolves file size if not already known. */
    fun ensureSize(ctx: Context, item: Item) {
        if (item.sizeBytes > 0) return
        val fd = item.pfd
        if (fd != null && fd.statSize > 0) {
            item.sizeBytes = fd.statSize
            return
        }
        try {
            ctx.contentResolver.query(item.uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val i = c.getColumnIndex(OpenableColumns.SIZE)
                        if (i >= 0 && !c.isNull(i)) item.sizeBytes = c.getLong(i)
                    }
                }
        } catch (e: Exception) { }
        if (item.sizeBytes <= 0 && item.path != null) {
            try {
                val len = File(item.path!!).length()
                if (len > 0) item.sizeBytes = len
            } catch (e: Exception) { }
        }
    }

    /**
     * Default MediaExtractor pre-scan on queue add: resolves path, file size, duration,
     * playable video streams, and audio tracks in a single in-process pass.
     * Videos 500 MB+ are flagged as skipped automatically.
     */
    fun loadInfo(ctx: Context, item: Item) {
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            item.path = resolvePath(ctx, item.uri)
        }

        ensureSize(ctx, item)

        if (isTooLarge(item) && item.status == "waiting") {
            item.status = "skipped"
            item.error = TOO_LARGE_REASON
            return
        }

        ensureStreamsScanned(ctx, item)
    }

    /** Ensures duration, playable video streams, and audio tracks are scanned via MediaExtractor if not yet probed. */
    fun ensureStreamsScanned(ctx: Context, item: Item) {
        if (item.streamsProbed) return
        val directPath = item.path?.takeIf { File(it).canRead() }
        val displayPath = directPath ?: item.name
        val extracted = probeWithMediaExtractor(
            ctx = ctx,
            directPath = directPath,
            uri = item.uri,
            pfd = item.pfd,
            sizeBytes = item.sizeBytes,
            fallbackDurationMs = item.durationMs,
            displayPath = displayPath
        )
        if (extracted.durationMs > 0) {
            item.durationMs = extracted.durationMs
        }
        item.videoInfo = extracted.videoStreams.filterNot { it.attachedPic }.map { it.pickerLabel() }
        item.audioInfo = extracted.audioStreams.map { it.pickerLabel() }
        item.streamsProbed = true
    }

    /** Full FFmpeg diagnostic scan triggered only when the user opens File info (cached on item.sourceMeta). */
    fun loadSourceInfo(ctx: Context, item: Item): MediaInfo {
        item.sourceMeta?.let { return it }

        if (item.path == null && Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            item.path = resolvePath(ctx, item.uri)
        }

        val directPath = item.path?.takeIf { File(it).canRead() }
        val displayPath = directPath ?: item.name
        val parsed = probeTargetWithFfmpeg(
            ctx = ctx,
            directPath = directPath,
            uri = item.uri,
            pfd = item.pfd,
            sizeBytes = item.sizeBytes,
            fallbackDurationMs = item.durationMs,
            displayPath = displayPath,
            is3gpOutput = false
        )

        val finalMeta = if (parsed.readable) {
            parsed
        } else {
            probeWithMediaExtractor(ctx, directPath, item.uri, item.pfd, item.sizeBytes, item.durationMs, displayPath)
        }

        if (item.durationMs <= 0 && finalMeta.durationMs > 0) {
            item.durationMs = finalMeta.durationMs
        }
        if (finalMeta.videoStreams.isNotEmpty()) {
            item.videoInfo = finalMeta.videoStreams.filterNot { it.attachedPic }.map { it.pickerLabel() }
        }
        if (finalMeta.audioStreams.isNotEmpty()) {
            item.audioInfo = finalMeta.audioStreams.map { it.pickerLabel() }
        }
        item.streamsProbed = true
        if (finalMeta.readable) {
            item.sourceMeta = finalMeta
        }
        return finalMeta
    }

    /** Lazily probes full diagnostic metadata for the converted 3GP output (cached on item.outputMeta). */
    fun loadOutputInfo(ctx: Context, item: Item): MediaInfo {
        item.outputMeta?.let { return it }

        val directPath = item.outputPath?.takeIf { File(it).canRead() }
        val displayPath = item.outputDisplayPath ?: directPath ?: "Movies/3GP"
        val sizeBytes = when {
            directPath != null -> File(directPath).length().takeIf { it > 0 } ?: item.outputSizeBytes
            else -> item.outputSizeBytes
        }

        val parsed = probeTargetWithFfmpeg(
            ctx = ctx,
            directPath = directPath,
            uri = item.outputUri,
            pfd = null,
            sizeBytes = sizeBytes,
            fallbackDurationMs = item.durationMs,
            displayPath = displayPath,
            is3gpOutput = true
        )

        val finalMeta = if (parsed.readable) {
            parsed
        } else if (directPath != null || item.outputUri != null) {
            probeWithMediaExtractor(ctx, directPath, item.outputUri, null, sizeBytes, item.durationMs, displayPath)
        } else {
            parsed
        }

        if (finalMeta.readable) {
            item.outputMeta = finalMeta
        }
        return finalMeta
    }

    /** Plain-text diagnostic report for copying to clipboard from the Info dialog. */
    fun formatReport(itemName: String, whichLabel: String, info: MediaInfo): String {
        val sb = StringBuilder()
        sb.append(itemName).append(" [").append(whichLabel).append("]\n")
        sb.append("FILE\n")
        if (info.container.isNotEmpty()) sb.append("  Format: ").append(info.container).append('\n')
        if (info.sizeBytes > 0) sb.append("  Size: ").append(fmtSize(info.sizeBytes)).append('\n')
        if (info.durationMs > 0) sb.append("  Duration: ").append(fmtDuration(info.durationMs)).append('\n')
        if (info.overallBitrate.isNotEmpty()) sb.append("  Overall bitrate: ").append(info.overallBitrate).append('\n')
        if (info.displayPath.isNotEmpty()) sb.append("  Path: ").append(info.displayPath).append('\n')

        sb.append("VIDEO\n")
        if (info.videoStreams.isEmpty()) {
            sb.append("  None\n")
        } else {
            val multiVideo = info.videoStreams.size > 1
            val vIndent = if (multiVideo) "    " else "  "
            info.videoStreams.forEach { v ->
                if (multiVideo) {
                    sb.append("  Stream ").append(v.index + 1)
                    if (v.attachedPic) sb.append(" (attached picture)")
                    sb.append('\n')
                }
                val codecTxt = if (v.profile.isNotEmpty()) "${v.codec} (${v.profile})" else v.codec
                if (codecTxt.isNotEmpty()) sb.append(vIndent).append("Codec: ").append(codecTxt).append('\n')
                if (v.resolution.isNotEmpty()) sb.append(vIndent).append("Resolution: ").append(v.resolution).append('\n')
                if (v.fps.isNotEmpty()) sb.append(vIndent).append("Frame rate: ").append(v.fps).append('\n')
                if (v.bitrate.isNotEmpty()) sb.append(vIndent).append("Bitrate: ").append(v.bitrate).append('\n')
                if (v.pixelFormat.isNotEmpty()) sb.append(vIndent).append("Pixel format: ").append(v.pixelFormat).append('\n')
                if (v.lang.isNotEmpty() && !v.lang.equals("und", ignoreCase = true)) {
                    sb.append(vIndent).append("Language: ").append(v.lang).append('\n')
                }
                if (v.title.isNotEmpty()) sb.append(vIndent).append("Title: ").append(v.title).append('\n')
            }
        }

        sb.append("AUDIO\n")
        if (info.audioStreams.isEmpty()) {
            sb.append("  None\n")
        } else {
            val multiTrack = info.audioStreams.size > 1
            val aIndent = if (multiTrack) "    " else "  "
            info.audioStreams.forEach { a ->
                if (multiTrack) sb.append("  Track ").append(a.index + 1).append('\n')
                if (a.codec.isNotEmpty()) sb.append(aIndent).append("Codec: ").append(a.codec).append('\n')
                if (a.sampleRate.isNotEmpty()) sb.append(aIndent).append("Sample rate: ").append(a.sampleRate).append('\n')
                if (a.channels.isNotEmpty()) sb.append(aIndent).append("Channel layout: ").append(a.channels).append('\n')
                if (a.sampleFormat.isNotEmpty()) sb.append(aIndent).append("Sample format: ").append(a.sampleFormat).append('\n')
                if (a.bitrate.isNotEmpty()) sb.append(aIndent).append("Bitrate: ").append(a.bitrate).append('\n')
                if (a.lang.isNotEmpty() && !a.lang.equals("und", ignoreCase = true)) {
                    sb.append(aIndent).append("Language: ").append(a.lang).append('\n')
                }
                if (a.title.isNotEmpty()) sb.append(aIndent).append("Title: ").append(a.title).append('\n')
            }
        }
        return sb.toString().trimEnd()
    }

    private fun probeWithMediaExtractor(
        ctx: Context,
        directPath: String?,
        uri: Uri?,
        pfd: ParcelFileDescriptor?,
        sizeBytes: Long,
        fallbackDurationMs: Long,
        displayPath: String
    ): MediaInfo {
        val ex = MediaExtractor()
        return try {
            when {
                pfd != null -> ex.setDataSource(pfd.fileDescriptor)
                directPath != null -> ex.setDataSource(directPath)
                uri != null -> ex.setDataSource(ctx, uri, null)
                else -> return MediaInfo("", sizeBytes, fallbackDurationMs, "", displayPath, emptyList(), emptyList(), readable = false)
            }
            val videos = ArrayList<VideoStreamInfo>()
            val audios = ArrayList<AudioStreamInfo>()
            var durMs = fallbackDurationMs

            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (durMs <= 0 && f.containsKey(MediaFormat.KEY_DURATION)) {
                    durMs = f.getLong(MediaFormat.KEY_DURATION) / 1000L
                }
                if (mime.startsWith("video/")) {
                    val lang = if (f.containsKey(MediaFormat.KEY_LANGUAGE)) (f.getString(MediaFormat.KEY_LANGUAGE) ?: "") else ""
                    val w = if (f.containsKey(MediaFormat.KEY_WIDTH)) f.getInteger(MediaFormat.KEY_WIDTH) else 0
                    val h = if (f.containsKey(MediaFormat.KEY_HEIGHT)) f.getInteger(MediaFormat.KEY_HEIGHT) else 0
                    val fps = if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) "${f.getInteger(MediaFormat.KEY_FRAME_RATE)} fps" else ""
                    val br = if (f.containsKey(MediaFormat.KEY_BIT_RATE)) "${f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000} kbps" else ""
                    videos.add(
                        VideoStreamInfo(
                            index = videos.size,
                            lang = lang,
                            codec = prettyMime(mime),
                            profile = "",
                            pixelFormat = "",
                            resolution = if (w > 0 && h > 0) "${w}×$h" else "",
                            fps = fps,
                            bitrate = br,
                            title = ""
                        )
                    )
                } else if (mime.startsWith("audio/")) {
                    val lang = if (f.containsKey(MediaFormat.KEY_LANGUAGE)) (f.getString(MediaFormat.KEY_LANGUAGE) ?: "") else ""
                    val sr = if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) "${f.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz" else ""
                    val ch = if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        when (val c = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) {
                            1 -> "mono"
                            2 -> "stereo"
                            else -> "${c} channels"
                        }
                    } else ""
                    val br = if (f.containsKey(MediaFormat.KEY_BIT_RATE)) "${f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000} kbps" else ""
                    audios.add(AudioStreamInfo(audios.size, lang, prettyMime(mime), sr, ch, "", br, ""))
                }
            }
            val ok = videos.isNotEmpty() || audios.isNotEmpty()
            MediaInfo("", sizeBytes, durMs, "", displayPath, videos, audios, readable = ok)
        } catch (e: Exception) {
            MediaInfo("", sizeBytes, fallbackDurationMs, "", displayPath, emptyList(), emptyList(), readable = false)
        } finally {
            try { ex.release() } catch (e: Exception) { }
        }
    }

    private fun prettyMime(mime: String): String = when (mime.lowercase(Locale.US)) {
        "video/3gpp" -> "H.263"
        "video/mp4v-es" -> "MPEG-4"
        "video/avc" -> "H.264"
        "video/hevc" -> "HEVC (H.265)"
        "audio/3gpp" -> "AMR-NB"
        "audio/amr-wb" -> "AMR-WB"
        "audio/mp4a-latm" -> "AAC"
        else -> mime.substringAfter('/')
    }

    /** Uses bundled libffmpeg.so to inspect container and stream headers without decoding. */
    private fun probeTargetWithFfmpeg(
        ctx: Context,
        directPath: String?,
        uri: Uri?,
        pfd: ParcelFileDescriptor?,
        sizeBytes: Long,
        fallbackDurationMs: Long,
        displayPath: String,
        is3gpOutput: Boolean
    ): MediaInfo {
        val ffmpeg = File(ctx.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpeg.exists()) {
            return MediaInfo("", sizeBytes, fallbackDurationMs, "", displayPath, emptyList(), emptyList(), readable = false)
        }

        val lines = if (directPath != null) {
            runFfmpegLines(listOf(ffmpeg.absolutePath, "-hide_banner", "-nostdin", "-i", directPath), null)
        } else {
            val src: InputStream? = try {
                when {
                    pfd != null -> {
                        val s = ParcelFileDescriptor.AutoCloseInputStream(pfd.dup())
                        try { s.channel.position(0) } catch (_: Exception) { }
                        s
                    }
                    uri != null -> ctx.contentResolver.openInputStream(uri)
                    else -> null
                }
            } catch (e: Exception) { null }

            if (src == null) emptyList()
            else runFfmpegLines(
                listOf(
                    ffmpeg.absolutePath, "-hide_banner",
                    "-analyzeduration", "10M", "-probesize", "10M",
                    "-i", "pipe:0"
                ),
                src
            )
        }

        if (lines.isEmpty()) {
            return MediaInfo("", sizeBytes, fallbackDurationMs, "", displayPath, emptyList(), emptyList(), readable = false)
        }
        return parseFfmpegMediaInfo(lines, sizeBytes, fallbackDurationMs, displayPath, is3gpOutput)
    }

    private fun runFfmpegLines(cmd: List<String>, pipeInput: InputStream?): List<String> {
        var proc: Process? = null
        try {
            proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val p = proc

            if (pipeInput != null) {
                Thread {
                    try {
                        pipeInput.use { i ->
                            p.outputStream.use { o ->
                                val buf = ByteArray(64 * 1024)
                                var sent = 0
                                val maxBytes = 4 * 1024 * 1024
                                while (sent < maxBytes && p.isAlive) {
                                    val r = i.read(buf)
                                    if (r < 0) break
                                    o.write(buf, 0, r)
                                    sent += r
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Expected when ffmpeg closes stdin after parsing the header
                    }
                }.start()
            }

            val lines = ArrayList<String>()
            val reader = Thread {
                try {
                    p.inputStream.bufferedReader().forEachLine { line ->
                        if (lines.size < 400) lines.add(line)
                    }
                } catch (_: Exception) { }
            }
            reader.start()

            if (!p.waitFor(6, TimeUnit.SECONDS)) {
                p.destroyForcibly()
            }
            reader.join(1000)
            return lines
        } catch (e: Exception) {
            try { pipeInput?.close() } catch (_: Exception) { }
            return emptyList()
        } finally {
            try { proc?.let { if (it.isAlive) it.destroyForcibly() } } catch (_: Exception) { }
        }
    }

    private fun splitOutsideParens(s: String): List<String> {
        val parts = ArrayList<String>()
        val buf = StringBuilder()
        var depth = 0
        for (ch in s) {
            when (ch) {
                '(' -> { depth++; buf.append(ch) }
                ')' -> { if (depth > 0) depth--; buf.append(ch) }
                ',' -> if (depth == 0) {
                    parts.add(buf.toString().trim())
                    buf.setLength(0)
                } else {
                    buf.append(ch)
                }
                else -> buf.append(ch)
            }
        }
        if (buf.isNotEmpty()) parts.add(buf.toString().trim())
        return parts
    }

    private fun formatCodecAndProfile(rawCodec: String): Pair<String, String> {
        val cleaned = fourccRe.replace(rawCodec, "").trim()
        val m = codecProfRe.find(cleaned) ?: return cleaned to ""
        val c = m.groupValues[1].lowercase(Locale.US)
        val prof = m.groupValues[2].trim()
        val pretty = when (c) {
            "h263" -> "H.263"
            "mpeg4" -> "MPEG-4"
            "h264" -> "H.264"
            "hevc" -> "HEVC (H.265)"
            "vp9" -> "VP9"
            "vp8" -> "VP8"
            "av1" -> "AV1"
            "amr_nb" -> "AMR-NB"
            "amr_wb" -> "AMR-WB"
            "aac" -> "AAC"
            "ac3" -> "AC-3"
            "eac3" -> "E-AC-3"
            "dts" -> "DTS"
            "opus" -> "Opus"
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "truehd" -> "TrueHD"
            "vorbis" -> "Vorbis"
            else -> c.uppercase(Locale.US)
        }
        if (c == "aac" && prof.equals("LC", ignoreCase = true)) return "AAC-LC" to ""
        return pretty to prof
    }

    private fun formatContainer(rawFmt: String, majorBrand: String, displayPath: String, is3gpOutput: Boolean): String {
        val lower = rawFmt.lowercase(Locale.US)
        if (is3gpOutput || majorBrand.startsWith("3gp", ignoreCase = true) ||
            displayPath.endsWith(".3gp", ignoreCase = true)
        ) {
            return if (majorBrand.isNotEmpty()) "3GP ($majorBrand)" else "3GP"
        }
        return when {
            lower.contains("matroska") -> "Matroska (MKV)"
            lower.contains("mp4") || lower.contains("mov") -> {
                if (majorBrand.isNotEmpty()) "MP4 / MOV ($majorBrand)" else "MP4 / MOV"
            }
            lower == "avi" -> "AVI"
            lower == "mpegts" -> "MPEG-TS"
            lower == "flv" -> "FLV"
            lower == "asf" -> "ASF / WMV"
            else -> rawFmt.uppercase(Locale.US)
        }
    }

    private fun parseFfmpegMediaInfo(
        lines: List<String>,
        sizeBytes: Long,
        fallbackDurationMs: Long,
        displayPath: String,
        is3gpOutput: Boolean
    ): MediaInfo {
        var rawContainer = ""
        var majorBrand = ""
        var durationMs = -1L
        var overallBitrate = ""
        val videos = ArrayList<VideoStreamInfo>()
        val audios = ArrayList<AudioStreamInfo>()

        var seenInput = false
        var seenAnyStream = false
        var curVideoIdx = -1
        var curAudioIdx = -1
        var inStreamMeta = false

        for (line in lines) {
            if (!seenInput) {
                inputRe.find(line)?.let { m ->
                    rawContainer = m.groupValues[1].trim()
                    seenInput = true
                }
            }
            if (!seenAnyStream && majorBrand.isEmpty()) {
                brandRe.find(line)?.let { m -> majorBrand = m.groupValues[1].trim() }
            }
            if (durationMs < 0) {
                durRe.find(line)?.let { m ->
                    val secs = m.groupValues[1].toDouble() * 3600 +
                            m.groupValues[2].toDouble() * 60 +
                            m.groupValues[3].toDouble()
                    durationMs = (secs * 1000).toLong()
                }
            }
            if (overallBitrate.isEmpty()) {
                overallBrRe.find(line)?.let { m ->
                    overallBitrate = "${m.groupValues[1]} kbps"
                }
            }

            val sm = streamRe.matchEntire(line)
            if (sm != null) {
                seenAnyStream = true
                val lang = sm.groupValues[1].trim()
                val kind = sm.groupValues[2]
                val rest = sm.groupValues[3].trim()
                val parts = splitOutsideParens(rest)
                inStreamMeta = false

                if (kind == "Video") {
                    val (codec, prof) = formatCodecAndProfile(parts.firstOrNull() ?: "")
                    val pix = parts.getOrNull(1)?.substringBefore('(')?.trim() ?: ""
                    val res = resRe.find(rest)?.let { "${it.groupValues[1]}×${it.groupValues[2]}" } ?: ""
                    val fps = fpsRe.find(rest)?.let { "${it.groupValues[1]} fps" } ?: ""
                    val vbr = brRe.find(rest)?.let { "${it.groupValues[1]} kbps" } ?: ""
                    val attached = rest.contains("(attached pic)", ignoreCase = true)
                    curVideoIdx = videos.size
                    curAudioIdx = -1
                    videos.add(VideoStreamInfo(curVideoIdx, lang, codec, prof, pix, res, fps, vbr, "", attached))
                } else if (kind == "Audio") {
                    val (codec, prof) = formatCodecAndProfile(parts.firstOrNull() ?: "")
                    val fullCodec = if (prof.isNotEmpty()) "$codec ($prof)" else codec
                    val sr = srRe.find(rest)?.let { "${it.groupValues[1]} Hz" } ?: ""
                    val abr = brRe.find(rest)?.let { "${it.groupValues[1]} kbps" } ?: ""
                    var ch = ""
                    var sfmt = ""
                    for (part in parts.drop(1)) {
                        val cleanPart = part.substringBefore('(').trim()
                        val pl = cleanPart.lowercase(Locale.US)
                        if (ch.isEmpty() && (
                                pl.contains("mono") || pl.contains("stereo") || pl.contains("5.1") ||
                                pl.contains("7.1") || pl.contains("2.1") || pl.contains("4.0") ||
                                pl.contains("quad") || pl.contains("channels")
                            )
                        ) {
                            ch = cleanPart
                        } else if (sfmt.isEmpty() && sampleFmtRe.matches(cleanPart)) {
                            sfmt = cleanPart
                        }
                    }
                    curAudioIdx = audios.size
                    curVideoIdx = -1
                    audios.add(AudioStreamInfo(curAudioIdx, lang, fullCodec, sr, ch, sfmt, abr, ""))
                } else {
                    curVideoIdx = -1
                    curAudioIdx = -1
                }
                continue
            }

            if (curVideoIdx >= 0 || curAudioIdx >= 0) {
                val trimmed = line.trim()
                if (trimmed.startsWith("Metadata:")) {
                    inStreamMeta = true
                    continue
                }
                if (inStreamMeta) {
                    titleRe.matchEntire(line)?.let { tm ->
                        val ttl = tm.groupValues[1].trim()
                        if (curVideoIdx >= 0 && videos[curVideoIdx].title.isEmpty()) {
                            videos[curVideoIdx] = videos[curVideoIdx].copy(title = ttl)
                        } else if (curAudioIdx >= 0 && audios[curAudioIdx].title.isEmpty()) {
                            audios[curAudioIdx] = audios[curAudioIdx].copy(title = ttl)
                        }
                    }
                }
            }
        }

        val finalDur = if (durationMs > 0) durationMs else fallbackDurationMs
        val container = if (rawContainer.isNotEmpty()) {
            formatContainer(rawContainer, majorBrand, displayPath, is3gpOutput)
        } else ""
        val readable = seenInput && (videos.isNotEmpty() || audios.isNotEmpty() || container.isNotEmpty())
        return MediaInfo(container, sizeBytes, finalDur, overallBitrate, displayPath, videos, audios, readable)
    }

    /**
     * Turns a picker URI into a real file path so ffmpeg can read the original directly
     * (needs all-files access). Returns null if it can't be resolved or read.
     */
    fun resolvePath(ctx: Context, uri: Uri): String? {
        try {
            var path: String? = null
            if (uri.scheme == "file") {
                path = uri.path
            } else if (DocumentsContract.isDocumentUri(ctx, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val parts = docId.split(":", limit = 2)
                        if (parts.size == 2) {
                            path = if (parts[0].equals("primary", ignoreCase = true))
                                Environment.getExternalStorageDirectory().absolutePath + "/" + parts[1]
                            else "/storage/${parts[0]}/${parts[1]}"
                        }
                    }
                    "com.android.providers.media.documents" -> {
                        val id = docId.substringAfter(":")
                        path = queryData(
                            ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            MediaStore.MediaColumns._ID + "=?", arrayOf(id)
                        ) ?: queryData(
                            ctx, MediaStore.Files.getContentUri("external"),
                            MediaStore.MediaColumns._ID + "=?", arrayOf(id)
                        )
                    }
                    "com.android.providers.downloads.documents" -> {
                        path = when {
                            docId.startsWith("raw:") -> docId.removePrefix("raw:")
                            docId.startsWith("msf:") || docId.startsWith("msd:") -> {
                                val id = docId.substringAfter(":")
                                queryData(
                                    ctx, MediaStore.Files.getContentUri("external"),
                                    MediaStore.MediaColumns._ID + "=?", arrayOf(id)
                                )
                            }
                            docId.toLongOrNull() != null -> {
                                queryData(
                                    ctx, MediaStore.Files.getContentUri("external"),
                                    MediaStore.MediaColumns._ID + "=?", arrayOf(docId)
                                )
                            }
                            else -> null
                        }
                    }
                }
            } else if (uri.scheme == "content") {
                path = queryData(ctx, uri, null, null)
            }
            val f = if (path != null) File(path) else null
            return if (f != null && f.isFile && f.canRead()) f.absolutePath else null
        } catch (e: Exception) {
            return null
        }
    }

    @Suppress("DEPRECATION")
    private fun queryData(ctx: Context, uri: Uri, sel: String?, args: Array<String>?): String? =
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), sel, args, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}
