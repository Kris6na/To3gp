package com.example.to3gp

import android.content.Context
import android.os.Process

/** CPU thread and priority modes for ffmpeg conversion. */
object ProcessingModes {

    class Mode(
        val id: String,
        val name: String,
        val popupTitle: String,
        val desc: String,
        val maxThreads: Int, // 0 = all available cores
        val priority: Int,
        val priorityLabel: String
    ) {
        fun resolvedThreads(cores: Int = availableCores()): Int {
            val c = cores.coerceAtLeast(1)
            return if (maxThreads <= 0) c else minOf(maxThreads, c)
        }

        fun techLine(cores: Int = availableCores()): String {
            val threadPart = if (maxThreads <= 0) {
                "All cores"
            } else {
                val n = resolvedThreads(cores)
                if (n == 1) "1 thread" else "$n threads"
            }
            return "$threadPart · $priorityLabel"
        }
    }

    fun availableCores(): Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    val all = listOf(
        Mode(
            id = "gentle",
            name = "Gentle",
            popupTitle = "Gentle (default)",
            desc = "Phone stays cool and responsive. Slowest.",
            maxThreads = 1,
            priority = Process.THREAD_PRIORITY_LOWEST, // 19 (unchanged Gentle behavior)
            priorityLabel = "lowest priority"
        ),
        Mode(
            id = "balanced",
            name = "Balanced",
            popupTitle = "Balanced",
            desc = "Good speed while you use the phone.",
            maxThreads = 2,
            priority = Process.THREAD_PRIORITY_DEFAULT, // 0
            priorityLabel = "normal priority"
        ),
        Mode(
            id = "fast",
            name = "Fast",
            popupTitle = "Fast",
            desc = "Quicker. Phone may warm up.",
            maxThreads = 4,
            priority = Process.THREAD_PRIORITY_DEFAULT, // 0
            priorityLabel = "normal priority"
        ),
        Mode(
            id = "max",
            name = "Maximum",
            popupTitle = "Maximum",
            desc = "Fastest. Phone may lag or get hot.",
            maxThreads = 0,
            priority = Process.THREAD_PRIORITY_FOREGROUND, // -2 (falls back to 0 if OS denies)
            priorityLabel = "high priority"
        )
    )

    fun byId(rawId: String?): Mode {
        val normalized = when (rawId) {
            "full" -> "max"
            else -> rawId
        }
        return all.firstOrNull { it.id == normalized } ?: all[0]
    }

    fun current(ctx: Context): Mode {
        val id = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getString("cpu_mode", "gentle")
        return byId(id)
    }
}
