package com.okson.ytdownloader

/** 곡 목록 편집. 실패하면 사용자에게 보여줄 문구를 담은 예외를 던진다. */
object TrackEdit {
    class InvalidEdit(message: String) : IllegalArgumentException(message)

    fun select(tracks: List<Track>, from: Int, to: Int): List<Track> {
        if (from < 1 || from > to || to > tracks.size) {
            throw InvalidEdit("1부터 ${tracks.size} 사이의 번호를 순서대로 입력하세요.")
        }
        return tracks.mapIndexed { i, t -> t.copy(on = i + 1 in from..to) }
    }

    /** start, end가 null이면 구간은 그대로 둔다. */
    fun update(tracks: List<Track>, id: Int, title: String, start: Double?, end: Double?, duration: Double): List<Track> {
        val i = index(tracks, id)
        val name = title.trim()
        if (name.isEmpty()) throw InvalidEdit("곡 제목을 입력하세요.")
        val s = start ?: tracks[i].start
        val e = end ?: tracks[i].end
        if (e - s < TrackPlanner.MIN_LENGTH) throw InvalidEdit("시작이 끝보다 앞서게 입력하세요.")
        val low = tracks.getOrNull(i - 1)?.end ?: 0.0
        val high = tracks.getOrNull(i + 1)?.start ?: duration
        if (s < low || e > high) {
            throw InvalidEdit("${TimeText.format(low)} - ${TimeText.format(high)} 안에서 입력하세요.")
        }
        return tracks.toMutableList().also { it[i] = it[i].copy(title = name, start = s, end = e) }
    }

    fun merge(tracks: List<Track>, id: Int): List<Track> {
        val i = index(tracks, id)
        val next = tracks.getOrNull(i + 1) ?: throw InvalidEdit("다음 곡이 없습니다.")
        return tracks.toMutableList().also {
            it[i] = it[i].copy(end = next.end)
            it.removeAt(i + 1)
        }
    }

    fun split(tracks: List<Track>, id: Int, at: Double): List<Track> {
        val i = index(tracks, id)
        val t = tracks[i]
        if (at - t.start < TrackPlanner.MIN_LENGTH || t.end - at < TrackPlanner.MIN_LENGTH) {
            throw InvalidEdit("${TimeText.format(t.start)} - ${TimeText.format(t.end)} 사이의 나눌 시각을 입력하세요.")
        }
        return tracks.toMutableList().also {
            it[i] = t.copy(end = at)
            it.add(i + 1, t.copy(id = tracks.maxOf(Track::id) + 1, title = "${t.title} (2)", start = at))
        }
    }

    private fun index(tracks: List<Track>, id: Int): Int =
        tracks.indexOfFirst { it.id == id }.also { if (it < 0) throw InvalidEdit("곡을 찾을 수 없습니다.") }
}
