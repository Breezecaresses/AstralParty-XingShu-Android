package app.xingshu.installer

import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Keeps the launcher's own log in the app-private folder: one file a day, three days, 1 MB a day.
 * The on-screen log only holds 60 lines and is gone once the app closes, so a crash left no trace.
 * Lines are stored as they are and only hidden when packed into a diagnostic bundle.
 */
internal class LauncherLogStore(
    private val dir: File,
    private val today: () -> LocalDate = LocalDate::now,
    private val limitBytes: Long = 1024L * 1024L,
) {
    private var day: LocalDate? = null
    private var full = false

    fun files(): List<File> =
        dir.listFiles().orEmpty().filter { it.isFile && dayOf(it.name) != null }.sortedBy { it.name }

    @Synchronized
    fun append(text: String) = write(text, crash = false)

    /** Written even when the day's file is full: this is the part that matters most. */
    fun appendCrash(thread: String, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        // Another thread may be stuck inside append(); a dying process must not wait for it.
        write("崩溃：线程 $thread\n${trace.take(CRASH_CHARS)}", crash = true)
    }

    private fun write(text: String, crash: Boolean) {
        try {
            val now = today()
            if (day != now) {
                day = now
                full = false
                dir.mkdirs()
                removeOld(now)
            }
            if (full && !crash) return
            val file = File(dir, "launcher-${now.format(NAME_DAY)}.log")
            val line = "${now.format(LINE_DAY)} ${LocalTime.now().format(LINE_TIME)} ${text.trimEnd()}\n".toByteArray(Charsets.UTF_8)
            val over = !crash && file.length() + line.size > limitBytes
            if (over) full = true
            FileOutputStream(file, true).use { it.write(if (over) FULL.toByteArray(Charsets.UTF_8) else line) }
        } catch (_: Exception) {
            // A full or broken disk must never take the launcher down.
        }
    }

    private fun removeOld(now: LocalDate) {
        val oldest = now.minusDays(KEEP_DAYS - 1)
        dir.listFiles().orEmpty().forEach { file -> if (dayOf(file.name)?.isBefore(oldest) == true) file.delete() }
    }

    companion object {
        private const val KEEP_DAYS = 3L
        private const val CRASH_CHARS = 16_000
        private const val FULL = "今天的记录已到上限，后面的不再记。\n"
        private val NAME_DAY = DateTimeFormatter.ofPattern("yyyyMMdd")
        private val LINE_DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        private val LINE_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        private val NAME = Regex("""launcher-([0-9]{8})\.log""")

        private fun dayOf(name: String): LocalDate? =
            NAME.matchEntire(name)?.let { m -> runCatching { LocalDate.parse(m.groupValues[1], NAME_DAY) }.getOrNull() }

        private val writer = Executors.newSingleThreadExecutor { Thread(it, "launcher-log").apply { isDaemon = true } }

        @Volatile private var shared: LauncherLogStore? = null

        /** One store and one crash hook per process, however often the activity is recreated. */
        @Synchronized
        fun open(filesDir: File): LauncherLogStore {
            shared?.let { return it }
            val store = LauncherLogStore(File(filesDir, "logs"))
            shared = store
            val before = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    // Lines still waiting in line are the last thing that happened before the crash.
                    writer.shutdown()
                    writer.awaitTermination(500, TimeUnit.MILLISECONDS)
                    store.appendCrash(thread.name, error)
                } catch (_: Throwable) {
                } finally {
                    before?.uncaughtException(thread, error)
                }
            }
            return store
        }

        /** Appends off the calling thread; most lines are logged from the UI thread. */
        fun record(text: String) {
            val store = shared ?: return
            runCatching { writer.execute { store.append(text) } }
        }

        /** Waits until everything logged so far is on disk. */
        fun flush() {
            runCatching { writer.submit { }.get(2, TimeUnit.SECONDS) }
        }
    }
}
