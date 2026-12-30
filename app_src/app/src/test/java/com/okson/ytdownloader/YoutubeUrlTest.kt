package com.okson.ytdownloader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeUrlTest {
    @Test
    fun 유튜브_주소는_허용한다() {
        listOf(
            "https://www.youtube.com/watch?v=abc",
            "https://youtu.be/abc?si=x",
            "https://music.youtube.com/watch?v=abc",
            " https://m.youtube.com/watch?v=abc ",
        ).forEach { assertTrue(it, YoutubeUrl.isValid(it)) }
    }

    @Test
    fun 그_외_입력은_거부한다() {
        listOf(
            "", "abc", "--exec=ls", "https://example.com/youtube.com/x",
            "https://youtube.com.evil.com/x", "https://youtu.be/", "https://youtu.be/a --exec ls",
        ).forEach { assertFalse(it, YoutubeUrl.isValid(it)) }
    }

    @Test
    fun 재생목록_페이지만_재생목록이다() {
        assertTrue(YoutubeUrl.isPlaylist("https://www.youtube.com/playlist?list=PLx"))
        assertFalse(YoutubeUrl.isPlaylist("https://www.youtube.com/watch?v=a&list=PLx"))
    }
}
