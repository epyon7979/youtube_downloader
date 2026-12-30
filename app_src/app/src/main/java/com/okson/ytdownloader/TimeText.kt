package com.okson.ytdownloader

import java.util.Locale

object TimeText {
    private val pattern = Regex("""^(?:(\d{1,2}):)?(\d{1,3}):([0-5]\d)$""")

    /** "3:25", "1:02:03" 형식을 초로 바꾼다. 형식이 틀리면 null. */
    fun parse(text: String): Double? {
        val (h, m, s) = pattern.find(text.trim())?.destructured ?: return null
        if (h.isNotEmpty() && m.toInt() > 59) return null
        return (if (h.isEmpty()) 0 else h.toInt()) * 3600.0 + m.toInt() * 60 + s.toInt()
    }

    fun format(seconds: Double): String {
        val t = seconds.toLong().coerceAtLeast(0)
        val h = t / 3600
        val m = t % 3600 / 60
        val s = t % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    fun size(seconds: Double, kbps: Int): String {
        val mb = seconds * kbps / 8000
        return when {
            mb >= 1000 -> String.format(Locale.ROOT, "%.1fGB", mb / 1000)
            mb >= 10 -> String.format(Locale.ROOT, "%.0fMB", mb)
            else -> String.format(Locale.ROOT, "%.1fMB", mb)
        }
    }
}
