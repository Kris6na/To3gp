package com.example.to3gp

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.os.StatFs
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
    }

    private lateinit var nm: NotificationManager
    private var wakeLock: PowerManager.WakeLock? = null

    // live priority switching
    @Volatile private var ffPid = -1
    @Volatile private var curAsked = 0
    private var screenReceiver: BroadcastReceiver? = null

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
        startForeground(
            NOTIF_ID, buildNotification("Preparing...", "", 0),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        if (ConvertManager.running) return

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

        // Re-apply priority when the screen turns on/off (matters for Auto mode)
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { applyPriorityNow() }
        }
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
        )

        ConvertManager.changed()
        Thread { work(todo) }.start()
    }

    private fun work(todo: List<Item>) {
        var ok = 0
        var failed = 0
        try {
            var batch = todo
            while (batch.isNotEmpty() && !ConvertManager.cancelAll) {
                for ((n, item) in batch.withIndex()) {
                    if (ConvertManager.cancelAll) break
                    if (item.cancel) { setStatus(item, "stopped"); continue }
                    setStatus(item, "converting")
                    updateNotification(n + 1, batch.size, item.name, 0)
                    val err = convertOne(item, n + 1, batch.size)
                    when {
                        err == null -> { setStatus(item, "done"); item.closeFd(); ok++ }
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
            val summary = (if (ConvertManager.cancelAll) "Stopped. " else "Finished. ") +
                    "$ok done, $failed failed."
            ConvertManager.running = false
            ConvertManager.log("$summary\nFiles are in Movies/3GP")
            ConvertManager.changed()
            try { screenReceiver?.let { unregisterReceiver(it) } } catch (e: Exception) { }
            screenReceiver = null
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
        val cores = Runtime.getRuntime().availableProcessors()
        val mode = getSharedPreferences("prefs", MODE_PRIVATE).getString("cpu_mode", "auto")
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        return when (mode) {
            "gentle" -> 1 to 19
            "full" -> cores to 0
            else -> if (screenOn) maxOf(1, cores / 4) to 19 else cores to 10
        }
    }

    /** Changes the priority of every ffmpeg thread while it is running. */
    private fun applyPriorityNow() {
        val pid = ffPid
        if (pid <= 0 || ConvertManager.currentProc == null) return
        val prio = cpuPlan().second
        curAsked = prio
        try {
            File("/proc/$pid/task").list()?.forEach { t ->
                val tid = t.toIntOrNull() ?: return@forEach
                try { android.os.Process.setThreadPriority(tid, prio) } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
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
        val allFiles = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()
        val pr = item.own ?: Presets.current(this)
        val directIn: String? = if (allFiles) {
            item.path?.takeIf { File(it).canRead() } ?: ConvertManager.resolvePath(this, item.uri)
        } else null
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
            val (threads, prio) = cpuPlan()
            val t = threads.toString()
            val ffmpeg = File(applicationInfo.nativeLibraryDir, "libffmpeg.so")
            val cmd = ArrayList<String>()
            cmd.addAll(listOf(
                ffmpeg.absolutePath, "-nostdin", "-y",
                "-threads", t, "-filter_threads", t,
                "-i", inputPath,
                "-map", "0:v:0"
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
            cmd.addAll(listOf("-f", "3gp", outputPath))

            synchronized(this) {
                lIdx = index; lTotal = total; lName = item.name
                lPreset = "${pr.w}x${pr.h} | ${pr.fps} fps | ${pr.vBitrate} | ${pr.codec} | audio ${pr.aCodec}"
                lTimeSec = 0.0; lDurSec = 0.0
                lFrame = "-"; lFps = "-"; lSize = "-"; lSpeed = "-"
                lCpu = "measuring..."; lRam = "measuring..."; lFree = "-"
                lMode = "${modeName()} | nice $prio (asked $prio)"
                lThreads = "$threads set"
            }
            liveOn = true

            // The child process inherits this thread's priority
            android.os.Process.setThreadPriority(prio)
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            ConvertManager.currentProc = p
            if (ConvertManager.cancelAll || item.cancel) p.destroy()
            curAsked = prio
            ffPid = pidOf(p)
            startMonitor(p, prio, threads)

            var last = ""
            var duration = 0.0
            var lastPct = -1
            p.inputStream.bufferedReader().forEachLine { line ->
                if (line.isNotBlank()) last = line.trim()
                if (duration == 0.0) durRe.find(line)?.let { duration = secs(it) }
                timeRe.find(line)?.let { m ->
                    synchronized(this) {
                        lTimeSec = secs(m)
                        lDurSec = duration
                        frameRe.find(line)?.let { lFrame = it.groupValues[1] }
                        fpsRe.find(line)?.let { lFps = it.groupValues[1] }
                        sizeRe.find(line)?.let { lSize = it.groupValues[1] }
                        speedRe.find(line)?.let { lSpeed = it.groupValues[1] }
                    }
                    if (duration > 0) {
                        val pct = ((secs(m) / duration) * 100).toInt().coerceIn(0, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            ConvertManager.progress(item, pct)
                            updateNotification(index, total, item.name, pct)
                        }
                    }
                    publish()
                }
            }
            val code = p.waitFor()
            liveOn = false
            ffPid = -1
            ConvertManager.currentProc = null

            if (ConvertManager.cancelAll || item.cancel) return "stopped"
            if (code != 0) return "ffmpeg exit $code: $last"

            // ---- save ----
            if (directOut) {
                if (!partOut!!.renameTo(finalDest!!)) return "Could not save the file"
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
                    contentResolver.openOutputStream(dest)!!.use { o ->
                        tmpOut!!.inputStream().use { it.copyTo(o) }
                    }
                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    contentResolver.update(dest, done, null, null)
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
            ffPid = -1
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
    private var lMode = "-"
    private var lThreads = "-"
    @Volatile private var liveOn = false

    private class Stat(val ticks: Long, val nice: Int, val threads: Int)

    private fun modeName(): String =
        when (getSharedPreferences("prefs", MODE_PRIVATE).getString("cpu_mode", "auto")) {
            "gentle" -> "Gentle"
            "full" -> "Full"
            else -> "Auto"
        }

    @Synchronized
    private fun publish() {
        if (!liveOn) return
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
                    "Mode    $lMode\n" +
                    "Threads $lThreads"
        )
    }

    /** Samples ffmpeg's CPU, RAM, nice value and thread count about every 1.5 s (only while the UI is visible). */
    private fun startMonitor(p: Process, askedNice: Int, threadsSet: Int) {
        Thread {
            val pid = pidOf(p)
            if (pid <= 0) return@Thread

            val tck = Os.sysconf(OsConstants._SC_CLK_TCK).toDouble().coerceAtLeast(1.0)
            val cores = Runtime.getRuntime().availableProcessors()
            val am = getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo()
            var lastTicks = -1L
            var lastAt = 0L

            while (true) {
                try { Thread.sleep(1500) } catch (e: InterruptedException) { break }
                if (!p.isAlive || !liveOn) break
                if (ConvertManager.listener == null) continue   // app not on screen: skip the work
                val st = readStat(pid) ?: continue
                val now = SystemClock.elapsedRealtime()

                val cpu = if (lastTicks >= 0 && now > lastAt) {
                    val used = (st.ticks - lastTicks) / tck / ((now - lastAt) / 1000.0)  // in cores
                    String.format(
                        Locale.US, "%.0f%% of device (%.1f of %d cores)",
                        used / cores * 100, used, cores
                    )
                } else "measuring..."
                lastTicks = st.ticks
                lastAt = now

                am.getMemoryInfo(mi)
                val ffRam = rssKb(pid.toString())
                val appRam = rssKb("self")
                val disk = freeBytes(Environment.getExternalStorageDirectory())

                synchronized(this) {
                    lCpu = cpu
                    lRam = "ffmpeg ${ffRam / 1024} MB | app ${appRam / 1024} MB"
                    lFree = "RAM ${ConvertManager.fmtSize(mi.availMem)} | " +
                            "disk ${ConvertManager.fmtSize(disk)}"
                    lMode = "${modeName()} | nice ${st.nice} (asked $curAsked)"
                    lThreads = "$threadsSet set | ${st.threads} running"
                }
                publish()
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
        nm.notify(NOTIF_ID, buildNotification("Converting $index of $total", "$name - $pct%", pct))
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
