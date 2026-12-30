package com.okson.ytdownloader

/** 유튜브 주소만 허용한다. 추출 엔진의 실행 인자로 전달되므로 형식을 엄격히 검사한다. */
object YoutubeUrl {
    private val pattern =
        Regex("""^https?://((www|m|music)\.)?(youtube\.com|youtu\.be)/\S+$""", RegexOption.IGNORE_CASE)

    fun isValid(url: String): Boolean = pattern.matches(url.trim())

    /** 공유받은 글에서 첫 유튜브 주소를 찾는다. */
    fun extract(text: String): String? = text.split(Regex("""\s+""")).firstOrNull(::isValid)

    /** 재생목록 페이지 주소만 재생목록으로 본다. 영상 주소에 붙은 list 값은 무시하고 그 영상만 받는다. */
    fun isPlaylist(url: String): Boolean = Regex("""^https?://[^/]+/playlist\?.*list=.+""").containsMatchIn(url.trim())
}
