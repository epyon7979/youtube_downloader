package com.okson.ytdownloader

import android.net.Uri

enum class Format(val extension: String, val mime: String) { MP3("mp3", "audio/mpeg"), MP4("mp4", "video/mp4") }

/** height가 null이면 제한 없음. kbps는 용량 추정용 대략값이다. */
enum class VideoQuality(val label: String, val height: Int?, val kbps: Int) {
    P360("360p", 360, 700), P720("720p", 720, 1800), P1080("1080p", 1080, 3500), BEST("최고", null, 12000)
}

data class Output(val format: Format = Format.MP3, val kbps: Int = 192, val quality: VideoQuality = VideoQuality.P1080) {
    val label get() = if (format == Format.MP3) "MP3 ${kbps}kbps" else "MP4 ${quality.label}"
    private val rate get() = if (format == Format.MP3) kbps else quality.kbps

    fun size(seconds: Double) = (if (format == Format.MP4) "약 " else "") + TimeText.size(seconds, rate)
    fun bytes(seconds: Double): Long = (seconds * rate * 125).toLong()
}

enum class Screen { HOME, LIST, JOB, SETTINGS, MUSIC }

/** 곡 구간을 어떤 정보로 나누었는지 나타낸다. */
enum class SourceKind(val label: String) {
    PLAYLIST("영상 1개를 1곡으로 저장"),
    CHAPTER("영상 챕터로 나눔"),
    DESCRIPTION("설명란 시간표로 나눔"),
    SILENCE("무음 구간으로 추정함"),
    SINGLE("영상 1개"),
}

/** 시간 단위는 모두 초. */
data class Track(
    val id: Int,
    val videoId: String,
    val title: String,
    val start: Double,
    val end: Double,
    val on: Boolean = true,
) {
    val length get() = end - start
}

data class Cut(val start: Double, val end: Double, val label: String, val on: Boolean = true)

data class Video(val title: String, val duration: Double, val kind: SourceKind, val tracks: List<Track>)

enum class ItemStatus { WAIT, RUN, DONE, FAILED, CANCELED }

data class JobItem(
    val track: Track,
    val number: Int,
    val status: ItemStatus = ItemStatus.WAIT,
    val percent: Int = 0,
    val song: Song? = null,
    val error: String = "",
)

data class DownloadJob(
    val items: List<JobItem>,
    val album: String,
    val output: Output,
    val folder: Uri?,
    val folderName: String,
    val cuts: List<Cut>,
    val playlist: Boolean,
    val totalDuration: Double,
    val running: Boolean = true,
    val canceled: Boolean = false,
    val message: String = "",
    val sessionId: Long = System.nanoTime(),
) {
    val done get() = items.count { it.status == ItemStatus.DONE }
    val failed get() = items.count { it.status == ItemStatus.FAILED }
}

enum class AdCategory(val key: String, val label: String, val defaultOn: Boolean) {
    SPONSOR("sponsor", "협찬", true),
    SELF_PROMO("selfpromo", "자기 홍보", true),
    NON_MUSIC("music_offtopic", "음악이 아닌 구간", true),
    INTRO("intro", "인트로", false),
    OUTRO("outro", "아웃트로", false),
}

data class AppState(
    val screen: Screen = Screen.HOME,
    val url: String = "",
    val output: Output = Output(),
    val folder: Uri? = null,
    val treeName: String = "",
    val adOn: Boolean = true,
    val categories: Set<AdCategory> = AdCategory.entries.filter { it.defaultOn }.toSet(),
    val engine: String = "확인 중",
    val engineMessage: String = "",
    val engineBusy: Boolean = false,
    val analyzing: Boolean = false,
    val message: String = "",
    val percent: Float? = null,
    val error: String = "",
    val video: Video? = null,
    val split: Boolean = true,
    val cuts: List<Cut> = emptyList(),
    val cutNotice: String = "",
    val undo: List<Track>? = null,
    val job: DownloadJob? = null,
) {
    val folderName get() = if (folder != null) treeName else Store.defaultFolder(output.format)
    val working get() = analyzing || job?.running == true

    fun backScreen() = when (screen) {
        Screen.JOB -> Screen.LIST
        Screen.LIST -> if (job?.running == true) Screen.JOB else Screen.HOME
        else -> Screen.HOME
    }
}
