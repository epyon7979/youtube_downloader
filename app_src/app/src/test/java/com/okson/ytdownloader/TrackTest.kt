package com.okson.ytdownloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackTest {
    private fun list(n: Int) = (1..n).map { Track(it, "v", "곡 $it", (it - 1) * 200.0, it * 200.0) }

    @Test
    fun 시간_형식() {
        assertEquals(205.0, TimeText.parse(" 3:25 ")!!, 0.0)
        assertEquals(3723.0, TimeText.parse("1:02:03")!!, 0.0)
        assertEquals(4500.0, TimeText.parse("75:00")!!, 0.0)
        listOf("", "3", "3:61", "1:75:00", "a:10").forEach { assertNull(it, TimeText.parse(it)) }
        assertEquals("1:02:03", TimeText.format(3723.9))
        assertEquals("4.8MB", TimeText.size(200.0, 192))
    }

    @Test
    fun 설명란_시간표() {
        val text = """
            Tracklist
            01. 첫 곡 0:00
            [03:25] 두 번째 - 가수
            3) 7:10 ~ 9:58 | 세 번째
            문의 10:00 이전 시각 2:00
            1:00:05 네 번째 24:7
            99:59:59 범위 밖
        """.trimIndent()
        val marks = TrackPlanner.marksFromDescription(text, 4000.0)
        assertEquals(listOf(0.0, 205.0, 430.0, 600.0, 3605.0), marks.map { it.start })
        assertEquals("첫 곡", marks[0].title)
        assertEquals("두 번째 - 가수", marks[1].title)
        assertEquals("세 번째", marks[2].title)
        assertTrue(TrackPlanner.marksFromDescription("라이브 3:00 시작", 4000.0).isEmpty())
        val tracks = TrackPlanner.tracksFromMarks("v", marks, 4000.0)
        assertEquals(430.0, tracks[1].end, 0.0)
        assertEquals(4000.0, tracks.last().end, 0.0)
    }

    @Test
    fun 오십곡_시간표는_오십곡으로_나뉜다() {
        val text = (0 until 50).joinToString("\n") { "${TimeText.format(it * 215.0)} 곡 ${it + 1}" }
        val tracks = TrackPlanner.tracksFromMarks("v", TrackPlanner.marksFromDescription(text, 10750.0), 10750.0)
        assertEquals(50, tracks.size)
        assertEquals("곡 50", tracks.last().title)
        assertTrue(tracks.zipWithNext().all { (a, b) -> a.end == b.start })
    }

    @Test
    fun 무음_추정은_짧은_곡을_만들지_않는다() {
        val tracks = TrackPlanner.tracksFromSilence("v", listOf(200.0 to 202.0, 230.0 to 231.0, 400.0 to 404.0, 595.0 to 598.0), 600.0)
        assertEquals(listOf(0.0, 201.0, 402.0), tracks.map { it.start })
    }

    @Test
    fun 제외_구간은_겹치면_합친다() {
        val cuts = listOf(Cut(150.0, 210.0, "a"), Cut(200.0, 230.0, "b"), Cut(300.0, 310.0, "c"), Cut(320.0, 330.0, "d", false))
        assertEquals(listOf(0.0 to 30.0, 100.0 to 110.0), TrackPlanner.cutsWithin(200.0, 400.0, cuts))
        assertEquals(160.0, TrackPlanner.remaining(Track(1, "v", "t", 200.0, 400.0), cuts), 0.001)
    }

    @Test
    fun 파일명() {
        assertEquals("03 a b c.mp3", TrackPlanner.fileName(3, "a/b:c?"))
        assertEquals("제목 없음.mp3", TrackPlanner.fileName(null, "../"  .replace(".", "")))
        assertTrue(!TrackPlanner.fileName(null, "../../x").contains("/"))
    }

    @Test
    fun 목록_편집() {
        val t = list(50)
        assertEquals(10, TrackEdit.select(t, 1, 10).count { it.on })
        assertThrows(TrackEdit.InvalidEdit::class.java) { TrackEdit.select(t, 9, 3) }
        val cut = TrackEdit.split(t, 3, 450.0)
        assertEquals(51, cut.size)
        assertEquals(51, cut.map { it.id }.toSet().size)
        assertEquals(t[2].end, TrackEdit.merge(cut, 3)[2].end, 0.0)
        assertThrows(TrackEdit.InvalidEdit::class.java) { TrackEdit.split(t, 3, 700.0) }
        assertThrows(TrackEdit.InvalidEdit::class.java) { TrackEdit.update(t, 3, "x", 100.0, 600.0, 10000.0) }
        assertThrows(TrackEdit.InvalidEdit::class.java) { TrackEdit.update(t, 3, " ", null, null, 10000.0) }
        assertEquals("새 제목", TrackEdit.update(t, 3, " 새 제목 ", 410.0, 590.0, 10000.0)[2].title)
        assertThrows(TrackEdit.InvalidEdit::class.java) { TrackEdit.merge(t, 50) }
    }

    @Test
    fun 모든_제목에_번호가_있을_때만_번호를_뺀다() {
        fun titles(vararg t: String) = TrackPlanner.tracksFromMarks("v", t.mapIndexed { i, s -> TrackPlanner.Mark(i * 100.0, s) }, 1000.0).map { it.title }
        assertEquals(listOf("Petrichor", "Rain"), titles("01. Petrichor", "02. Rain"))
        assertEquals(listOf("99. Song", "Rain"), titles("99. Song", "Rain"))
    }
}
