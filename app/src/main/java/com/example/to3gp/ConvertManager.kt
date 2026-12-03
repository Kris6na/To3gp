package com.example.to3gp

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** Shared state between the UI and the background service (same process). */
object ConvertManager {

    class Item(val uri: Uri, val name: String) {
        @Volatile var status = "waiting"   // waiting, converting, done, failed, stopped
        @Volatile var error: String? = null
        @Volatile var progress = 0
        @Volatile var cancel = false
        @Volatile var sizeBytes = -1L
        @Volatile var durationMs = -1L
        @Volatile var own: Presets.Preset? = null      // own settings; null = follow the main preset
        @Volatile var audioTrack = 0                        // which audio stream to keep (0 = first)
        @Volatile var audioInfo: List<String> = emptyList() // one label per audio stream
        @Volatile var path: String? = null                 // real file path, if known
        @Volatile var pfd: ParcelFileDescriptor? = null    // kept open for shared videos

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

    fun isLarge(item: Item): Boolean =
        item.sizeBytes > (1L shl 30) || item.durationMs > 3_600_000L

    /** Reads file size, duration and real path (blocking; call from a background thread). */
    fun loadInfo(ctx: Context, item: Item) {
        val fd = item.pfd
        if (fd != null && fd.statSize > 0) {
            item.sizeBytes = fd.statSize
        } else {
            try {
                ctx.contentResolver.query(item.uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            val i = c.getColumnIndex(OpenableColumns.SIZE)
                            if (i >= 0 && !c.isNull(i)) item.sizeBytes = c.getLong(i)
                        }
                    }
            } catch (e: Exception) { }
        }
        val r = MediaMetadataRetriever()
        try {
            if (fd != null) r.setDataSource(fd.fileDescriptor) else r.setDataSource(ctx, item.uri)
            item.durationMs =
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
        } catch (e: Exception) {
        } finally {
            try { r.release() } catch (e: Exception) { }
        }
        // List the audio streams so the user can choose one (for example Japanese or English)
        val ex = MediaExtractor()
        try {
            if (fd != null) ex.setDataSource(fd.fileDescriptor) else ex.setDataSource(ctx, item.uri, null)
            val labels = ArrayList<String>()
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("audio/")) continue
                var label = "Track " + (labels.size + 1)
                if (f.containsKey(MediaFormat.KEY_LANGUAGE)) {
                    val lang = f.getString(MediaFormat.KEY_LANGUAGE)
                    if (lang != null && lang != "und" && lang.isNotBlank()) label += " ($lang)"
                }
                label += " " + mime.removePrefix("audio/")
                if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    label += ", " + f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) + "ch"
                }
                labels.add(label)
            }
            item.audioInfo = labels
        } catch (e: Exception) {
        } finally {
            try { ex.release() } catch (e: Exception) { }
        }
        // Resolve the real path now, while the app still has access to the URI
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) {
            item.path = resolvePath(ctx, item.uri)
        }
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
                        )
                    }
                    "com.android.providers.downloads.documents" -> {
                        if (docId.startsWith("raw:")) path = docId.removePrefix("raw:")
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
