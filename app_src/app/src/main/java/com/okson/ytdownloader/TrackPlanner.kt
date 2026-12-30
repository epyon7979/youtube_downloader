package com.okson.ytdownloader

/** 곡 구간 계산. 안드로이드 기능을 쓰지 않아 단위 시험이 가능하다. */
object TrackPlanner {
    /** 이보다 짧은 영상은 노래 1곡으로 보고 무음 추정을 하지 않는다. */
    const val GUESS_MIN_DURATION = 600.0
    private const val GUESS_MIN_TRACK = 90.0
    const val MIN_LENGTH = 1.0

    data class Mark(val start: Double, val title: String)

    private val time = Regex("""(?<![\d:])(?:\d{1,2}:)?\d{1,3}:[0-5]\d(?![\d:])""")
    private val numbering = Regex("""^\d{1,3}\s*[.)]\s*""")
    private const val EDGE = " \t-–—~|:·•,()[]【】<>"

    /** 설명란에서 "3:25 곡명" 형태의 줄을 찾는다. 시간이 거꾸로 가는 줄은 시간표가 아닌 것으로 본다. */
    fun marksFromDescription(description: String, duration: Double): List<Mark> {
        val marks = mutableListOf<Mark>()
        for (line in description.lines()) {
            val start = time.find(line)?.value?.let(TimeText::parse) ?: continue
            if (start >= duration || (marks.isNotEmpty() && start <= marks.last().start)) continue
            val title = time.replace(line, " ").trim { it in EDGE }.replace(numbering, "").trim { it in EDGE }
            marks += Mark(start, title.replace(Regex("""\s+"""), " "))
        }
        return if (marks.size >= 2) marks else emptyList()
    }

    fun tracksFromMarks(videoId: String, marks: List<Mark>, duration: Double): List<Track> =
        withoutNumbers(marks).mapIndexed { i, mark ->
            Track(i + 1, videoId, mark.title.ifBlank { name(i + 1) }, mark.start, marks.getOrNull(i + 1)?.start ?: duration)
        }.filter { it.length >= MIN_LENGTH }

    /** 모든 제목이 번호로 시작하면 곡 번호로 보고 뺀다. 파일명 앞에 번호를 따로 붙이기 때문이다. */
    private fun withoutNumbers(marks: List<Mark>): List<Mark> =
        if (marks.size >= 2 && marks.all { numbering.containsMatchIn(it.title) }) {
            marks.map { it.copy(title = it.title.replace(numbering, "").trim()) }
        } else marks

    /** 무음 구간의 가운데를 곡 경계로 본다. 곡이 너무 짧아지는 경계는 버린다. */
    fun tracksFromSilence(videoId: String, silences: List<Pair<Double, Double>>, duration: Double): List<Track> {
        val points = mutableListOf(0.0)
        for ((from, to) in silences) {
            val mid = (from + to) / 2
            if (mid - points.last() >= GUESS_MIN_TRACK && duration - mid >= GUESS_MIN_TRACK) points += mid
        }
        return tracksFromMarks(videoId, points.mapIndexed { i, p -> Mark(p, name(i + 1)) }, duration)
    }

    /** 겹치는 제외 구간을 합쳐 구간 시작 기준의 상대 시간으로 돌려준다. */
    fun cutsWithin(start: Double, end: Double, cuts: List<Cut>): List<Pair<Double, Double>> {
        val merged = mutableListOf<Pair<Double, Double>>()
        cuts.filter { it.on && it.end > start && it.start < end }
            .map { (maxOf(it.start, start) - start) to (minOf(it.end, end) - start) }
            .sortedBy { it.first }
            .forEach { cut ->
                val last = merged.lastOrNull()
                if (last != null && cut.first <= last.second) {
                    merged[merged.lastIndex] = last.first to maxOf(last.second, cut.second)
                } else {
                    merged += cut
                }
            }
        return merged
    }

    fun remaining(track: Track, cuts: List<Cut>): Double =
        track.length - cutsWithin(track.start, track.end, cuts).sumOf { it.second - it.first }

    /** 제외 구간을 뺀 나머지 구간들 (곡 시작 기준 상대 시간) */
    fun keeps(length: Double, cuts: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val points = listOf(0.0) + cuts.flatMap { listOf(it.first, it.second) } + length
        return points.chunked(2).map { it[0] to it[1] }.filter { it.second - it.first > 0.05 }
    }

    fun fileName(number: Int?, title: String, extension: String = "mp3"): String {
        val clean = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ")
            .replace(Regex("""\s+"""), " ").trim().trim('.').take(100).trim().ifEmpty { "제목 없음" }
        return if (number == null) "$clean.$extension" else "${number.toString().padStart(2, '0')} $clean.$extension"
    }

    private fun name(n: Int) = "트랙 ${n.toString().padStart(2, '0')}"
}
