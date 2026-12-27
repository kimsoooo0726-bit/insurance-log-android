package app.insurancelog

import android.content.Context
import android.content.SharedPreferences
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Records the last uncaught exception (or a recoverable failure) in
 * SharedPreferences("ins_log_crash") so a crash never leaves the user with a blank screen.
 * Every function is failure-proof: logging must never crash.
 */
object CrashLog {
    private const val FILE = "ins_log_crash"
    private const val KEY_TEXT = "last_crash"
    private const val KEY_TIME = "last_crash_at"
    private const val MAX_LEN = 4000
    private const val MAX_FRAMES = 15

    @Volatile
    private var installed = false

    private fun sp(c: Context): SharedPreferences? = runCatching {
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }.getOrNull()

    /** Install the process-wide uncaught exception handler once. Safe to call repeatedly. */
    @Synchronized
    fun install(c: Context) {
        if (installed) return
        installed = true
        val app = runCatching { c.applicationContext }.getOrNull() ?: c
        runCatching {
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                runCatching { record(app, e) }
                val delegated = prev != null && runCatching { prev?.uncaughtException(t, e) }.isSuccess
                if (!delegated) {
                    runCatching { android.os.Process.killProcess(android.os.Process.myPid()) }
                    runCatching { System.exit(10) }
                }
            }
        }
    }

    /** Save an exception as the last crash. Never throws. */
    fun record(c: Context, t: Throwable?) {
        if (t == null) return
        val text = runCatching { describe(t) }.getOrNull() ?: (t.javaClass.name + ": " + t.message)
        recordText(c, text)
    }

    /** Save a raw message as the last crash. Never throws. */
    fun recordText(c: Context, text: String) {
        runCatching {
            val p = sp(c) ?: return
            val ed = p.edit()
                .putString(KEY_TEXT, text.take(MAX_LEN))
                .putLong(KEY_TIME, System.currentTimeMillis())
            if (runCatching { ed.apply() }.isFailure) runCatching { ed.commit() }
        }
    }

    private fun describe(t: Throwable): String {
        val sb = StringBuilder()
        sb.append(t.javaClass.name).append(": ").append(t.message ?: "(no message)")
        val sw = StringWriter()
        runCatching { t.printStackTrace(PrintWriter(sw)) }
        val lines = sw.toString().split('\n').map { it.trimEnd() }.filter { it.isNotBlank() }
        // line 0 repeats "Class: message" — keep the top stack frames after it
        val frames = lines.drop(1).take(MAX_FRAMES)
        if (frames.isNotEmpty()) {
            sb.append('\n')
            sb.append(frames.joinToString("\n"))
        }
        var cause = t.cause
        var depth = 0
        while (cause != null && depth < 3) {
            sb.append("\nCaused by: ").append(cause.javaClass.name).append(": ").append(cause.message ?: "")
            cause = cause.cause
            depth++
        }
        return sb.toString()
    }

    /** The stored crash text, or null if there is none. */
    fun last(c: Context): String? =
        runCatching { sp(c)?.getString(KEY_TEXT, null) }.getOrNull()?.takeIf { it.isNotBlank() }

    fun clear(c: Context) {
        runCatching { sp(c)?.edit()?.remove(KEY_TEXT)?.remove(KEY_TIME)?.apply() }
    }
}
