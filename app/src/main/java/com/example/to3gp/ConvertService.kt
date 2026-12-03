package com.example.to3gp

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import com.example.to3gp.ConvertManager.Item
import java.io.File
import java.io.InputStream
import java.util.Locale

/** Foreground service that runs the queue, so conversion continues in the background. */
class ConvertService : Service() {

    companion object {
        const val ACTION_START = "com.example.to3gp.START"
        const val ACTION_STOP = "com.example.to3gp.STOP"
        private const val CHANNEL = "convert"
        private const val DONE_CHANNEL = "done"
        private const val NOTIF_ID = 1
        private const val DONE_ID = 2
        private const val MARGIN = 30L * 1024 * 1024
        private const val PUBLISH_MIN_MS = 300L
    }

    private lateinit var nm: NotificationManager
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile private var curAsked = 0
    @Volatile private var thermalStopped = false
    @Volatile private var thermalStopNote: String? = null
    @Volatile private var stalled = false
    @Volatile private var stallNote: String? = null
    @Volatile private var lastProgressAt = 0L
    @Volatile private var lastNotif: Notification? = null

    private val durRe = Regex("""Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)""")
    private val timeRe = Regex("""time=\s*(\d+):(\d+):(\d+(?:\.\d+)?)""")
    private val frameRe = Regex("""frame=\s*(\d+)""")
    private val fpsRe = Regex("""fps=\s*([\d.]+)""")
    private val sizeRe = Regex("""size=\s*(\S+)""")
    private val speedRe = Regex("""speed=\s*(\S+)""")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        // Safety net: never leave ffmpeg running or the wake lock held
        ConvertManager.cancelAll = true
        ConvertManager.currentProc?.destroyForcibly()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Conversion progress", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(DONE_CHANNEL, "Conversion finished", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ConvertManager.cancelAll = true
            ConvertManager.killCurrent()
            if (!ConvertManager.running) stopSelf()
        } else {
            startQueue()
        }
        return START_NOT_STICKY
    }

    private fun startQueue() {
        // Must be called right after startForegroundService()
        if (ConvertManager.running) {
            startForeground(
                NOTIF_ID, lastNotif ?: buildNotification("Converting...", "", 0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
            return
        }
        val prepNotif = buildNotification("Preparing...", "", 0)
        lastNotif = prepNotif
        startForeground(
            NOTIF_ID, prepNotif,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )

        val todo = ConvertManager.queue.filter { it.status in listOf("waiting", "failed", "stopped") }
        if (todo.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        ConvertManager.running = true
        ConvertManager.cancelAll = false
        todo.forEach { it.cancel = false }

        // Remove unfinished .part files left by an earlier crash or forced stop
        try {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "3GP")
                .listFiles { f -> f.name.endsWith(".3gp.part") }
                ?.forEach { it.delete() }
        } catch (e: Exception) { }

        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "to3gp:convert")
            .also { it.acquire(6L * 60 * 60 * 1000) }

        ConvertManager.changed()
        Thread { work(todo) }.start()
    }

    private fun work(todo: List<Item>) {
        var ok = 0
        var failed = 0
        var skipped = 0
        thermalStopped = false
        thermalStopNote = null
        try {
            var batch = todo
            while (batch.isNotEmpty() && !ConvertManager.cancelAll) {
                for ((n, item) in batch.withIndex()) {
                    if (ConvertManager.cancelAll) break
                    if (item.cancel) { setStatus(item, "stopped"); continue }
                    if (ConvertManager.isOverheating(this)) {
                        val reason = ConvertManager.thermalReason(this)
                        thermalStopped = true
                        thermalStopNote = "Stopped: $reason. Let phone cool down."
                        ConvertManager.cancelAll = true
                        break
                    }
                    if (item.sizeBytes <= 0) ConvertManager.ensureSize(this, item)
                    if (ConvertManager.isTooLarge(item)) {
                        setStatus(item, "skipped", ConvertManager.TOO_LARGE_REASON)
                        skipped++
                        continue
                    }
                    setStatus(item, "converting")
                    updateNotification(n + 1, batch.size, item.name, 0)
                    val err = convertOne(item, n + 1, batch.size)
                    when {
                        err == null -> { setStatus(item, "done"); item.closeFd(); ok++ }
                        err == "too_large" -> {
                            setStatus(item, "skipped", ConvertManager.TOO_LARGE_REASON)
                            skipped++
                        }
                        thermalStopped -> setStatus(item, "stopped", thermalStopNote)
                        ConvertManager.cancelAll || item.cancel -> setStatus(item, "stopped")
                        else -> { setStatus(item, "failed", err); failed++ }
                    }
                }
                // Pick up videos added while running (for example shared from another app)
                batch = ConvertManager.queue.filter { it.status == "waiting" }
                batch.forEach { it.cancel = false }
            }
        } catch (t: Throwable) {
            ConvertManager.log("Error: ${t.message}")
        } finally {
            val skippedPart = if (skipped > 0) ", $skipped skipped" else ""
            val summary = when {
                thermalStopped ->
                    "${thermalStopNote ?: "Stopped: phone too hot."} $ok done, $failed failed$skippedPart."
                ConvertManager.cancelAll ->
                    "Stopped. $ok done, $failed failed$skippedPart."
                else ->
                    "Finished. $ok done, $failed failed$skippedPart."
            }
            ConvertManager.running = false
            val logSummary = if (ok > 0) "$summary\nFiles are in Movies/3GP" else summary
            ConvertManager.log(logSummary)
            ConvertManager.changed()
            wakeLock?.let { if (it.isHeld) it.release() }
            stopForeground(STOP_FOREGROUND_REMOVE)
            nm.notify(DONE_ID, doneNotification(summary))
            stopSelf()
        }
    }

    private fun setStatus(item: Item, status: String, error: String? = null) {
        item.status = status
        item.error = error
        if (status == "converting") item.progress = 0
        if (status == "done") item.progress = 100
        ConvertManager.changed()
    }

    /** CPU plan: (threads, thread priority). Child ffmpeg inherits the priority. */
    private fun cpuPlan(): Pair<Int, Int> {
        val mode = ProcessingModes.current(this)
        return mode.resolvedThreads() to mode.priority
    }

    private fun freeBytes(dir: File): Long = try {
        StatFs(dir.path).availableBytes
    } catch (e: Exception) { Long.MAX_VALUE }

    private fun copyToCache(item: Item, dst: File): Boolean {
        val pfd = item.pfd
        val src: InputStream = if (pfd != null) {
            // Shared video: use the descriptor we kept open (the URI permission may be gone)
            val s = ParcelFileDescriptor.AutoCloseInputStream(pfd.dup())
            try { s.channel.position(0) } catch (e: Exception) { }
            s
        } else {
            contentResolver.openInputStream(item.uri)!!
        }
        src.use { i ->
            dst.outputStream().use { o ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    if (item.cancel || ConvertManager.cancelAll) return false
                    val r = i.read(buf)
                    if (r < 0) break
                    o.write(buf, 0, r)
                }
            }
        }
        return true
    }

    /** Returns null on success, otherwise a short error message. */
    private fun convertOne(item: Item, index: Int, total: Int): String? {
        item.clearOutput()
        val allFiles = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()
        val pr = item.own ?: Presets.current(this)
        val directIn: String? = if (allFiles) {
            item.path?.takeIf { File(it).canRead() } ?: ConvertManager.resolvePath(this, item.uri)
        } else null
        if (item.sizeBytes <= 0 && directIn != null) {
            val len = File(directIn).length()
            if (len > 0) item.sizeBytes = len
        }
        if (ConvertManager.isTooLarge(item)) return "too_large"
        val directOut = allFiles
        val safeName = item.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(100).ifBlank { "video" }

        var tmpIn: File? = null
        var tmpOut: File? = null
        var partOut: File? = null
        try {
            // ---- storage check ----
            val est = ConvertManager.estimateOutputBytes(item.durationMs, pr.totalBps)
            val inSize = if (item.sizeBytes > 0) item.sizeBytes else 0L
            val needCopy = directIn == null || !directOut
            val required: Long
            val free: Long
            if (needCopy) {
                required = ((((if (directIn == null) inSize else 0L) + 2 * est) * 1.3).toLong()) + MARGIN
                free = freeBytes(cacheDir)
            } else {
                required = (est * 1.3).toLong() + MARGIN
                free = freeBytes(Environment.getExternalStorageDirectory())
            }
            if (free < required) {
                return "Not enough storage: need ~${ConvertManager.fmtSize(required)}, " +
                        "free ${ConvertManager.fmtSize(free)}"
            }

            // ---- input ----
            val inputPath: String
            if (directIn != null) {
                inputPath = directIn
            } else {
                ConvertManager.log("Copying $index of $total...\n${item.name}")
                tmpIn = File(cacheDir, "in.tmp")
                if (!copyToCache(item, tmpIn)) return "stopped"
                inputPath = tmpIn.absolutePath
            }

            // ---- output ----
            val outputPath: String
            var finalDest: File? = null
            if (directOut) {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "3GP"
                )
                dir.mkdirs()
                var dest = File(dir, "$safeName.3gp")
                var k = 1
                while (dest.exists()) { dest = File(dir, "$safeName ($k).3gp"); k++ }
                finalDest = dest
                partOut = File(dir, dest.name + ".part")
                partOut.delete()
                outputPath = partOut.absolutePath
            } else {
                tmpOut = File(cacheDir, "out.3gp")
                tmpOut.delete()
                outputPath = tmpOut.absolutePath
            }

            if (ConvertManager.cancelAll || item.cancel) return "stopped"

            // ---- run ffmpeg ----
            val (threads, requestedPrio) = cpuPlan()
            val t = threads.toString()
            val ffmpeg = File(applicationInfo.nativeLibraryDir, "libffmpeg.so")
            val cmd = ArrayList<String>()
            cmd.addAll(listOf(
                ffmpeg.absolutePath, "-nostdin", "-y",
                "-threads", t, "-filter_threads", t,
                "-i", inputPath,
                "-map", "0:V:${item.videoStream}"
            ))
            // the audio stream chosen for this video (the "?" keeps silent videos working)
            if (pr.aCodec != "none") cmd.addAll(listOf("-map", "0:a:${item.audioTrack}?"))
            cmd.addAll(listOf(
                "-sn", "-map_metadata", "-1",
                // fps first: later filters only process the frames that are kept
                "-vf", "fps=${pr.fps},scale=${pr.w}:${pr.h}:force_original_aspect_ratio=decrease," +
                        "pad=${pr.w}:${pr.h}:(ow-iw)/2:(oh-ih)/2,setsar=1,format=yuv420p",
                "-c:v", pr.codec, "-b:v", pr.vBitrate,
                // hard cap: stops bitrate spikes that make some phones refuse to play the file
                "-maxrate", pr.vBitrate, "-bufsize", pr.vBitrate, "-threads", t
            ))
            cmd.addAll(pr.audioArgs())
            // +faststart places the moov index at the front for old feature-phone players
            cmd.addAll(listOf("-movflags", "+faststart", "-f", "3gp", outputPath))

            // The child process inherits this thread's priority; fall back to normal (0) if OS denies negative nice
            val appliedPrio = try {
                android.os.Process.setThreadPriority(requestedPrio)
                requestedPrio
            } catch (e: Exception) {
                try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT) } catch (_: Exception) { }
                android.os.Process.THREAD_PRIORITY_DEFAULT
            }

            val audioDesc = when (pr.aCodec) {
                "none" -> "no audio"
                "aac" -> "AAC-LC ${pr.aBitrate} ${pr.aSampleRate}Hz ${if (pr.aChannels == 2) "stereo" else "mono"}"
                else -> "AMR-NB ${pr.aBitrate} 8000Hz mono"
            }

            synchronized(this) {
                lIdx = index; lTotal = total; lName = item.name
                lPreset = "${pr.w}x${pr.h} | ${pr.fps} fps | ${pr.vBitrate} | ${pr.videoCodecName} | $audioDesc"
                lTimeSec = 0.0; lDurSec = 0.0
                lFrame = "-"; lFps = "-"; lSize = "-"; lSpeed = "-"
                val initTemp = ConvertManager.batteryTempC(this)
                lCpu = "measuring..."; lRam = "measuring..."; lFree = "-"
                lTemp = if (initTemp > 0f) ConvertManager.formatTemp(initTemp) else "-"
                lMode = "${modeName()} | nice $appliedPrio (asked $requestedPrio)"
                lThreads = "$threads set"
                lastPublishAt = 0L
            }
            liveOn = true

            stalled = false
            stallNote = null
            lastProgressAt = SystemClock.elapsedRealtime()

            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            ConvertManager.currentProc = p
            if (ConvertManager.cancelAll || item.cancel) p.destroy()
            curAsked = requestedPrio
            startMonitor(p, threads)

            var last = ""
            var duration = 0.0
            var lastPct = -1
            var prevTimeSec = -1.0
            var prevFrame = ""
            p.inputStream.bufferedReader().forEachLine { line ->
                if (line.isNotBlank()) last = line.trim()
                if (duration == 0.0) durRe.find(line)?.let { duration = secs(it) }
                timeRe.find(line)?.let { m ->
                    val tSec = secs(m)
                    val frameStr = frameRe.find(line)?.groupValues?.get(1)
                    if (tSec > prevTimeSec || (frameStr != null && frameStr != prevFrame)) {
                        if (tSec > prevTimeSec) prevTimeSec = tSec
                        if (frameStr != null) prevFrame = frameStr
                        lastProgressAt = SystemClock.elapsedRealtime()
                    }
                    synchronized(this) {
                        lTimeSec = tSec
                        lDurSec = duration
                        if (frameStr != null) lFrame = frameStr
                        fpsRe.find(line)?.let { lFps = it.groupValues[1] }
                        sizeRe.find(line)?.let { lSize = it.groupValues[1] }
                        speedRe.find(line)?.let { lSpeed = it.groupValues[1] }
                    }
                    if (duration > 0) {
                        val pct = ((tSec / duration) * 100).toInt().coerceIn(0, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            ConvertManager.progress(item, pct)
                            updateNotification(index, total, item.name, pct)
                        }
                    }
                    publish(force = false)
                }
            }
            val code = p.waitFor()
            liveOn = false
            ConvertManager.currentProc = null

            if (stalled) return stallNote ?: "FFmpeg stalled"
            if (ConvertManager.cancelAll || item.cancel) return "stopped"
            if (code != 0) return "ffmpeg exit $code: $last"

            // ---- save ----
            if (directOut) {
                if (!partOut!!.renameTo(finalDest!!)) return "Could not save the file"
                item.outputPath = finalDest.absolutePath
                item.outputDisplayPath = "Movies/3GP/${finalDest.name}"
                item.outputSizeBytes = finalDest.length()
                MediaScannerConnection.scanFile(
                    this, arrayOf(finalDest.absolutePath), arrayOf("video/3gpp"), null
                )
            } else {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "$safeName.3gp")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/3gpp")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/3GP")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val dest = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return "Could not create output file"
                try {
                    val outSize = tmpOut!!.length()
                    contentResolver.openOutputStream(dest)!!.use { o ->
                        tmpOut.inputStream().use { it.copyTo(o) }
                    }
                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    contentResolver.update(dest, done, null, null)
                    var actualName = "$safeName.3gp"
                    try {
                        contentResolver.query(
                            dest, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null
                        )?.use { c ->
                            if (c.moveToFirst()) actualName = c.getString(0) ?: actualName
                        }
                    } catch (_: Exception) { }
                    item.outputUri = dest
                    item.outputDisplayPath = "Movies/3GP/$actualName"
                    item.outputSizeBytes = outSize
                } catch (e: Exception) {
                    try { contentResolver.delete(dest, null, null) } catch (x: Exception) { }
                    throw e
                }
            }
            return null
        } catch (e: Exception) {
            return e.message ?: e.javaClass.simpleName
        } finally {
            ConvertManager.currentProc?.let { if (it.isAlive) it.destroyForcibly() }
            ConvertManager.currentProc = null
            liveOn = false
            tmpIn?.delete()
            tmpOut?.delete()
            partOut?.delete()   // no-op after a successful rename
        }
    }

    // ---------- live status panel ----------

    private var lIdx = 0
    private var lTotal = 0
    private var lName = ""
    private var lPreset = "-"
    private var lTimeSec = 0.0
    private var lDurSec = 0.0
    private var lFrame = "-"
    private var lFps = "-"
    private var lSize = "-"
    private var lSpeed = "-"
    private var lCpu = "-"
    private var lRam = "-"
    private var lFree = "-"
    private var lTemp = "-"
    private var lMode = "-"
    private var lThreads = "-"
    private var lastPublishAt = 0L
    @Volatile private var liveOn = false

    private class Stat(val ticks: Long, val nice: Int, val threads: Int)

    private fun modeName(): String = ProcessingModes.current(this).name

    @Synchronized
    private fun publish(force: Boolean = false) {
        if (!liveOn || ConvertManager.listener == null) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastPublishAt < PUBLISH_MIN_MS) return
        lastPublishAt = now

        val pct = if (lDurSec > 0) (lTimeSec / lDurSec * 100).toInt().coerceIn(0, 99) else 0
        val name = if (lName.length > 36) lName.take(35) + "..." else lName
        val timeTxt = ConvertManager.fmtDuration((lTimeSec * 1000).toLong()) +
                if (lDurSec > 0)
                    " / " + ConvertManager.fmtDuration((lDurSec * 1000).toLong()) + "  ($pct%)"
                else ""
        ConvertManager.log(
            "Converting $lIdx of $lTotal\n" +
                    "$name\n" +
                    "Preset  $lPreset\n" +
                    "Time    $timeTxt\n" +
                    "Speed   $lSpeed | $lFps fps | frame $lFrame\n" +
                    "Output  $lSize\n" +
                    "CPU     $lCpu\n" +
                    "RAM     $lRam\n" +
                    "Free    $lFree\n" +
                    "Temp    $lTemp\n" +
                    "Mode    $lMode\n" +
                    "Threads $lThreads"
        )
    }

    /** Samples ffmpeg's CPU, RAM, nice value and thread count about every 1.5 s (only while the UI is visible). */
    private fun startMonitor(p: Process, threadsSet: Int) {
        Thread {
            var pid = pidOf(p)
            val stallTimeoutMs = if (threadsSet <= 1) 150_000L else 90_000L
            val tck = Os.sysconf(OsConstants._SC_CLK_TCK).toDouble().coerceAtLeast(1.0)
            val cores = Runtime.getRuntime().availableProcessors()
            val am = getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo()
            var lastTicks = -1L
            var lastAt = 0L
            var hotStreak = 0

            while (true) {
                try { Thread.sleep(1500) } catch (e: InterruptedException) { break }
                if (!p.isAlive || !liveOn) break

                val now = SystemClock.elapsedRealtime()

                // Thermal guard runs even when the screen is off or PID lookup failed
                val tempC = ConvertManager.batteryTempC(this)
                if (ConvertManager.isOverheating(this)) {
                    hotStreak++
                    if (hotStreak >= 2 || ConvertManager.isCriticalHeat(this)) {
                        val reason = ConvertManager.thermalReason(this)
                        thermalStopped = true
                        thermalStopNote = "Stopped: $reason. Let phone cool down."
                        ConvertManager.cancelAll = true
                        ConvertManager.killCurrent()
                        break
                    }
                } else {
                    hotStreak = 0
                }

                // Stall/hang watchdog: fail only this item so the rest of the queue can continue
                if (lastProgressAt > 0L && now - lastProgressAt >= stallTimeoutMs) {
                    stalled = true
                    stallNote = "FFmpeg stalled (no progress for ${stallTimeoutMs / 1000}s)"
                    ConvertManager.killCurrent()
                    break
                }

                if (ConvertManager.listener == null) continue   // app not on screen: skip UI telemetry
                if (pid <= 0) pid = pidOf(p)
                val st = if (pid > 0) readStat(pid) else null

                val cpu = if (st != null && lastTicks >= 0 && now > lastAt) {
                    val used = (st.ticks - lastTicks) / tck / ((now - lastAt) / 1000.0)  // in cores
                    String.format(
                        Locale.US, "%.0f%% of device (%.1f of %d cores)",
                        used / cores * 100, used, cores
                    )
                } else if (st != null) "measuring..." else "-"
                if (st != null) {
                    lastTicks = st.ticks
                    lastAt = now
                }

                am.getMemoryInfo(mi)
                val ffRam = if (pid > 0) rssKb(pid.toString()) else 0L
                val appRam = rssKb("self")
                val disk = freeBytes(Environment.getExternalStorageDirectory())
                val tempTxt = when {
                    tempC > 0f && tempC >= ConvertManager.THERMAL_WARN_C ->
                        "${ConvertManager.formatTemp(tempC)} (warm · stops at ${ConvertManager.THERMAL_STOP_C.toInt()}°C)"
                    tempC > 0f -> ConvertManager.formatTemp(tempC)
                    else -> "-"
                }

                synchronized(this) {
                    lCpu = cpu
                    lRam = if (pid > 0) "ffmpeg ${ffRam / 1024} MB | app ${appRam / 1024} MB"
                           else "app ${appRam / 1024} MB"
                    lFree = "RAM ${ConvertManager.fmtSize(mi.availMem)} | " +
                            "disk ${ConvertManager.fmtSize(disk)}"
                    lTemp = tempTxt
                    if (st != null) {
                        lMode = "${modeName()} | nice ${st.nice} (asked $curAsked)"
                        lThreads = "$threadsSet set | ${st.threads} running"
                    }
                }
                publish(force = true)
            }
        }.start()
    }

    private fun readStat(pid: Int): Stat? = try {
        val s = File("/proc/$pid/stat").readText()
        val f = s.substring(s.lastIndexOf(')') + 2).split(' ')
        Stat(f[11].toLong() + f[12].toLong(), f[16].toInt(), f[17].toInt())
    } catch (e: Exception) { null }

    private fun rssKb(who: String): Long = try {
        File("/proc/$who/status").readLines().firstOrNull { it.startsWith("VmRSS:") }
            ?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
    } catch (e: Exception) { 0L }

    private fun pidOf(p: Process): Int {
        try {
            val f = p.javaClass.getDeclaredField("pid")
            f.isAccessible = true
            val v = f.getInt(p)
            if (v > 0) return v
        } catch (e: Throwable) { }
        return childPid()
    }

    /** Fallback: find our ffmpeg child by scanning /proc. */
    private fun childPid(): Int {
        val me = android.os.Process.myPid()
        File("/proc").listFiles()?.forEach { d ->
            val pid = d.name.toIntOrNull() ?: return@forEach
            try {
                val s = File(d, "stat").readText()
                val f = s.substring(s.lastIndexOf(')') + 2).split(' ')
                if (f[1].toInt() == me && s.contains("ffmpeg")) return pid
            } catch (e: Exception) { }
        }
        return -1
    }

    private fun secs(m: MatchResult): Double =
        m.groupValues[1].toDouble() * 3600 + m.groupValues[2].toDouble() * 60 +
                m.groupValues[3].toDouble()

    // ---------- notifications ----------

    private fun buildNotification(title: String, text: String, pct: Int): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ConvertService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, pct, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Stop all", stop
                ).build()
            )
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return b.build()
    }

    private fun updateNotification(index: Int, total: Int, name: String, pct: Int) {
        val n = buildNotification("Converting $index of $total", "$name - $pct%", pct)
        lastNotif = n
        nm.notify(NOTIF_ID, n)
    }

    private fun doneNotification(summary: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, DONE_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("To 3GP")
            .setContentText(summary)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
    }
}
