package hr.thestala.jukebox.shared

/** Tekst pjesme u LRC obliku: "[mm:ss.xx] red teksta". */
object Lrc {
    private val TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET = Regex("""^\s*\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val WORD_TIME = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(lrc: String?): List<LyricLine> {
        if (lrc.isNullOrBlank()) return emptyList()
        var offset = 0L
        val out = ArrayList<LyricLine>()
        for (raw in lrc.lines()) {
            val off = OFFSET.find(raw)
            if (off != null) {
                offset = off.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            // vremenske oznake su na početku retka (može ih biti više za isti tekst)
            var rest = raw.trimStart()
            val times = ArrayList<Long>()
            while (true) {
                val m = TIME.find(rest) ?: break
                if (m.range.first != 0) break
                val mm = m.groupValues[1].toLong()
                val ss = m.groupValues[2].toLong()
                val f = m.groupValues[3]
                val frac = when (f.length) {
                    0 -> 0L
                    1 -> f.toLong() * 100
                    2 -> f.toLong() * 10
                    else -> f.take(3).toLong()
                }
                times.add(mm * 60_000 + ss * 1000 + frac)
                rest = rest.substring(m.range.last + 1).trimStart()
            }
            if (times.isEmpty()) continue
            val text = WORD_TIME.replace(rest, "").trim()
            for (t in times) out.add(LyricLine((t - offset).coerceAtLeast(0), text))
        }
        out.sortBy { it.ms }
        return out
    }

    /** Indeks reda koji se pjeva u trenutku [posMs] (-1 = prije prvog reda). */
    fun indexAt(lines: List<LyricLine>, posMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].ms <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }
}
