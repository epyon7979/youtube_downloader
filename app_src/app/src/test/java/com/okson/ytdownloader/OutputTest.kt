package com.okson.ytdownloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputTest {
    @Test
    fun 제외_구간을_뺀_나머지() {
        assertEquals(listOf(0.0 to 60.0, 120.0 to 200.0), TrackPlanner.keeps(200.0, listOf(60.0 to 120.0)))
        assertEquals(listOf(30.0 to 200.0), TrackPlanner.keeps(200.0, listOf(0.0 to 30.0)))
        assertEquals(listOf(0.0 to 150.0), TrackPlanner.keeps(200.0, listOf(150.0 to 200.0)))
    }

    @Test
    fun 공유한_글에서_주소를_찾는다() {
        assertEquals("https://youtu.be/abc?si=1", YoutubeUrl.extract("이 영상 봐\nhttps://youtu.be/abc?si=1 좋아"))
        assertNull(YoutubeUrl.extract("https://example.com 유튜브 아님"))
    }

    @Test
    fun 형식별_이름과_용량() {
        val mp4 = Output(Format.MP4, quality = VideoQuality.P720)
        assertEquals("MP4 720p", mp4.label)
        assertTrue(mp4.size(100.0).startsWith("약 "))
        assertEquals(4_800_000L, Output().bytes(200.0))
        assertEquals("02 곡.mp4", TrackPlanner.fileName(2, "곡", "mp4"))
    }
}
