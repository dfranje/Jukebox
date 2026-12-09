package hr.thestala.jukebox.system

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.concurrent.thread

/**
 * Naredbe s root ovlastima (box je rootan). Skripta se šalje na ulaz "su" ljuske.
 * Ako root nije dostupan ili ga korisnik odbije, vraća se neuspjeh — ništa se ne ruši.
 */
object Root {
    private const val TAG = "JukeboxRoot"

    data class Result(val code: Int, val out: String) {
        val ok get() = code == 0
    }

    /** Postoji li "su" uopće (ne pita korisnika za dozvolu). */
    fun available(): Boolean {
        val dirs = (System.getenv("PATH") ?: "").split(':') +
            listOf("/system/xbin", "/system/bin", "/sbin", "/su/bin", "/debug_ramdisk", "/system_ext/bin", "/data/adb/ksu/bin")
        return dirs.filter { it.isNotBlank() }.distinct().any { File(it, "su").exists() }
    }

    suspend fun run(script: String, timeoutMs: Long = 30_000): Result = withContext(Dispatchers.IO) {
        if (!available()) return@withContext Result(-1, "su nije pronađen")
        try {
            val p = ProcessBuilder("su").redirectErrorStream(true).start()
            val out = StringBuilder()
            val reader = thread(isDaemon = true) {
                runCatching { p.inputStream.bufferedReader().forEachLine { synchronized(out) { out.appendLine(it) } } }
            }
            runCatching {
                p.outputStream.bufferedWriter().use { w ->
                    w.write(script)
                    w.write("\nexit\n")
                }
            }
            var code = -1
            val waiter = thread(isDaemon = true) { code = runCatching { p.waitFor() }.getOrDefault(-1) }
            waiter.join(timeoutMs)
            if (waiter.isAlive) {
                p.destroy()
                return@withContext Result(-1, "isteklo vrijeme (root nije odobren?)")
            }
            reader.join(2_000)
            val text = synchronized(out) { out.toString() }
            Log.i(TAG, "su [$code]: ${script.lineSequence().firstOrNull()} -> ${text.take(300)}")
            Result(code, text)
        } catch (e: Exception) {
            Log.w(TAG, "su: $e")
            Result(-1, e.message ?: "root nije dostupan")
        }
    }

    /** Navodnici za ljusku: 'tekst' */
    fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
}
