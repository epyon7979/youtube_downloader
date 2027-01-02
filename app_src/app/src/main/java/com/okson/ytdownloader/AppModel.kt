package com.okson.ytdownloader

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDLException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** 화면 상태와 작업 흐름. 화면 회전으로 작업이 끊기지 않도록 앱 프로세스 단위로 유지한다. */
object AppModel {
    private const val TAG = "AppModel"
    private const val PARALLEL = 3
    private const val OFFLINE = "네트워크 연결을 확인하세요."
    private const val NO_SPACE = "저장 공간이 부족합니다."

    /** 앱 화면이 보이는 동안에는 완료 알림을 띄우지 않는다. */
    @Volatile
    var visible = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = mutable

    private lateinit var app: Context
    private lateinit var engine: Engine
    private val engineLock = Mutex()

    @Volatile
    private var token = WorkToken()

    private val prefs get() = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun start(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        engine = Engine(app)
        val folder = prefs.getString("folder", null)?.let(Uri::parse)?.takeIf { Store.hasAccess(app, it) }
        val saved = prefs.getStringSet("categories", null)
        mutable.update { s ->
            s.copy(
                output = Output(
                    Format.entries.firstOrNull { it.name == prefs.getString("format", null) } ?: Format.MP3,
                    prefs.getInt("kbps", 192),
                    VideoQuality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: VideoQuality.P1080,
                ),
                adOn = prefs.getBoolean("adOn", true),
                folder = folder,
                treeName = folder?.let(Store::label).orEmpty(),
                categories = saved?.let { keys -> AdCategory.entries.filter { it.key in keys }.toSet() } ?: s.categories,
            )
        }
        scope.launch {
            try {
                ready()
            } catch (e: Exception) {
                Log.e(TAG, "엔진 준비 실패", e)
                mutable.update { it.copy(engine = "준비 실패", error = "추출 엔진을 준비하지 못했습니다. 앱을 다시 실행하세요.") }
            }
        }
    }

    private suspend fun ready() = engineLock.withLock {
        engine.initialize()
        mutable.update { it.copy(engine = engine.version()) }
    }

    // ---- 홈 / 설정 ----
    fun go(screen: Screen) = mutable.update { it.copy(screen = screen, error = "", engineMessage = "") }

    fun setUrl(url: String) = mutable.update { it.copy(url = url, error = "") }

    fun setOutput(output: Output) {
        prefs.edit().putString("format", output.format.name).putInt("kbps", output.kbps)
            .putString("quality", output.quality.name).apply()
        mutable.update { it.copy(output = output) }
    }

    fun setAd(on: Boolean) {
        prefs.edit().putBoolean("adOn", on).apply()
        mutable.update { it.copy(adOn = on) }
    }

    fun setCategory(category: AdCategory, on: Boolean) {
        mutable.update { it.copy(categories = if (on) it.categories + category else it.categories - category) }
        prefs.edit().putStringSet("categories", mutable.value.categories.map { it.key }.toSet()).apply()
    }

    fun setFolder(tree: Uri) {
        try {
            Store.keepAccess(app, tree, mutable.value.folder)
            prefs.edit().putString("folder", tree.toString()).apply()
            mutable.update { it.copy(folder = tree, treeName = Store.label(tree), error = "") }
        } catch (e: SecurityException) {
            Log.e(TAG, "폴더 권한 저장 실패", e)
            mutable.update { it.copy(error = "이 폴더는 사용할 수 없습니다. 다른 폴더를 선택하세요.") }
        }
    }

    fun updateEngine() {
        val s = mutable.value
        if (s.engineBusy || s.analyzing || s.job?.running == true) return
        mutable.update { it.copy(engineBusy = true, engineMessage = "업데이트 확인 중") }
        scope.launch {
            val message = try {
                ready()
                if (engine.update()) "업데이트했습니다" else "이미 최신 버전입니다"
            } catch (e: Exception) {
                Log.e(TAG, "엔진 업데이트 실패", e)
                "업데이트하지 못했습니다. 네트워크 연결을 확인하세요."
            }
            mutable.update { it.copy(engineBusy = false, engineMessage = message, engine = engine.version()) }
        }
    }

    /** 다른 앱에서 공유한 글을 받는다. 화면에 보여줄 안내 문구를 돌려준다. */
    fun receive(text: String): String {
        val url = YoutubeUrl.extract(text) ?: return "유튜브 주소가 없습니다."
        if (mutable.value.working) return "진행 중인 작업이 끝난 뒤 다시 공유하세요."
        mutable.update { it.copy(url = url, screen = Screen.HOME, error = "") }
        return ""
    }

    private fun online() = app.getSystemService(ConnectivityManager::class.java).activeNetwork != null

    // ---- 분석 ----
    fun analyze() {
        val s = mutable.value
        val url = s.url.trim()
        if (!YoutubeUrl.isValid(url)) {
            mutable.update { it.copy(error = "유튜브 주소를 입력하세요.") }
            return
        }
        if (s.working || s.engineBusy) return
        if (!online()) {
            mutable.update { it.copy(error = OFFLINE) }
            return
        }
        val work = WorkToken().also { token = it }
        mutable.update { it.copy(analyzing = true, message = "영상 정보를 확인하는 중", percent = null, error = "") }
        WorkService.start(app)
        scope.launch {
            try {
                ready()
                engine.work.deleteRecursively()
                val playlist = YoutubeUrl.isPlaylist(url)
                val info = engine.info(url, playlist, work)
                val video = if (playlist) playlistVideo(info) else singleVideo(info, work)
                if (video.tracks.isEmpty()) throw IOException("받을 수 있는 곡이 없음")
                val (cuts, notice) = if (playlist) emptyList<Cut>() to "" else adCuts(video.tracks.first().videoId, s)
                work.check()
                mutable.update {
                    it.copy(
                        analyzing = false, screen = Screen.LIST, video = video, cuts = cuts, cutNotice = notice,
                        split = true, undo = null, job = null,
                    )
                }
            } catch (e: CanceledByUser) {
                Log.i(TAG, "분석 취소", e)
                mutable.update { it.copy(analyzing = false) }
            } catch (e: Exception) {
                Log.e(TAG, "분석 실패", e)
                mutable.update { it.copy(analyzing = false, error = describe(e)) }
            }
        }
    }

    private fun adCuts(videoId: String, s: AppState): Pair<List<Cut>, String> {
        if (!s.adOn) return emptyList<Cut>() to ""
        return try {
            SponsorBlock.fetch(videoId, s.categories) to ""
        } catch (e: Exception) {
            Log.w(TAG, "광고 구간 조회 실패", e)
            emptyList<Cut>() to "광고 구간 정보를 불러오지 못했습니다. 필요하면 직접 지정하세요."
        }
    }

    private fun playlistVideo(info: JSONObject): Video {
        val entries = info.optJSONArray("entries") ?: throw IOException("재생목록이 비어 있음")
        val tracks = (0 until entries.length()).mapNotNull(entries::optJSONObject)
            .filter { it.optString("id").isNotEmpty() && it.optString("title") !in listOf("[Private video]", "[Deleted video]") }
            .mapIndexed { i, e -> Track(i + 1, e.getString("id"), e.optString("title", "제목 없음"), 0.0, seconds(e)) }
        return Video(info.optString("title", "재생목록"), tracks.sumOf { it.length }, SourceKind.PLAYLIST, tracks)
    }

    private fun singleVideo(info: JSONObject, work: WorkToken): Video {
        val id = info.getString("id")
        val title = info.optString("title", "제목 없음")
        val duration = seconds(info)
        if (duration <= 0) throw IOException("길이를 알 수 없는 영상(실시간 방송 등)")
        val chapters = info.optJSONArray("chapters")
        val chapterMarks = if (chapters == null) emptyList() else (0 until chapters.length()).map(chapters::getJSONObject).map {
            val name = it.optString("title")
            TrackPlanner.Mark(it.getDouble("start_time"), if (name.startsWith("<Untitled")) "" else name)
        }
        if (chapterMarks.size >= 2) {
            return Video(title, duration, SourceKind.CHAPTER, TrackPlanner.tracksFromMarks(id, chapterMarks, duration))
        }
        val marks = TrackPlanner.marksFromDescription(info.optString("description"), duration)
        if (marks.isNotEmpty()) {
            return Video(title, duration, SourceKind.DESCRIPTION, TrackPlanner.tracksFromMarks(id, marks, duration))
        }
        if (duration >= TrackPlanner.GUESS_MIN_DURATION) {
            mutable.update { it.copy(message = "곡 구간 정보가 없어 음원을 받는 중") }
            val source = engine.source(id, Output(), work) { p -> mutable.update { it.copy(percent = p) } }
            mutable.update { it.copy(message = "무음 구간을 찾는 중", percent = 0f) }
            val silences = engine.silences(source, duration, work) { p -> mutable.update { it.copy(percent = p.toFloat()) } }
            val tracks = TrackPlanner.tracksFromSilence(id, silences, duration)
            if (tracks.size >= 2) return Video(title, duration, SourceKind.SILENCE, tracks)
            return Video(title, duration, SourceKind.SILENCE, listOf(Track(1, id, title, 0.0, duration)))
        }
        return Video(title, duration, SourceKind.SINGLE, listOf(Track(1, id, title, 0.0, duration)))
    }

    private fun seconds(info: JSONObject) = info.optDouble("duration", 0.0).takeUnless(Double::isNaN) ?: 0.0

    // ---- 곡 목록 ----
    fun setSplit(on: Boolean) = mutable.update { it.copy(split = on) }

    fun toggle(id: Int, on: Boolean) = edit { list -> list.map { if (it.id == id) it.copy(on = on) else it } }

    fun selectAll(on: Boolean) = edit { list -> list.map { it.copy(on = on) } }

    /** 잘못된 입력이면 TrackEdit.InvalidEdit가 호출한 화면으로 전달된다. */
    fun edit(change: (List<Track>) -> List<Track>) {
        val video = mutable.value.video ?: return
        val tracks = change(video.tracks)
        mutable.update { it.copy(video = video.copy(tracks = tracks), undo = video.tracks) }
    }

    fun undo() = mutable.update { s ->
        val old = s.undo
        val video = s.video
        if (old == null || video == null) s else s.copy(video = video.copy(tracks = old), undo = null)
    }

    fun setCuts(cuts: List<Cut>) = mutable.update { s -> s.copy(cuts = cuts.sortedBy { it.start }) }

    // ---- 다운로드 ----
    fun download(tracks: List<Track>) {
        val s = mutable.value
        val video = s.video ?: return
        if (s.job?.running == true || s.engineBusy) return
        val cuts = s.cuts
        val numbered = video.tracks.withIndex().associate { it.value.id to it.index + 1 }
        val items = tracks.filter { it.length <= 0 || TrackPlanner.remaining(it, cuts) >= TrackPlanner.MIN_LENGTH }
            .map { JobItem(it, if (video.tracks.size > 1 && s.split) numbered[it.id] ?: 0 else 0) }
        if (items.isEmpty()) {
            mutable.update { it.copy(error = "받을 곡이 모두 제외 구간에 들어 있습니다.") }
            return
        }
        // 원본과 변환 파일이 함께 있어야 하므로 예상 용량의 2배를 확보한다
        if (s.output.bytes(items.sumOf { it.track.length }) * 2 > app.cacheDir.usableSpace) {
            mutable.update { it.copy(error = NO_SPACE) }
            return
        }
        val job = DownloadJob(
            items, video.title, s.output, s.folder, s.folderName, cuts, video.kind == SourceKind.PLAYLIST, video.duration,
        )
        mutable.update { it.copy(job = job, screen = Screen.JOB, error = "") }
        launchJob()
    }

    fun downloadWhole() {
        val video = mutable.value.video ?: return
        download(listOf(Track(0, video.tracks.first().videoId, video.title, 0.0, video.duration)))
    }

    fun retry() {
        val s = mutable.value
        val job = s.job ?: return
        if (job.running || s.engineBusy) return
        val items = job.items.map { if (it.status == ItemStatus.DONE) it else it.copy(status = ItemStatus.WAIT, percent = 0, error = "") }
        // 저장 폴더를 다시 골랐을 수 있으므로 현재 폴더를 쓴다
        mutable.update {
            it.copy(job = job.copy(items = items, running = true, canceled = false, folder = s.folder, folderName = if (s.folder != null) s.treeName else Store.defaultFolder(job.output.format)))
        }
        launchJob()
    }

    fun cancel() {
        val current = token
        mutable.update { it.copy(message = if (it.analyzing) "취소하는 중" else it.message) }
        scope.launch { current.cancel() }
    }

    private fun launchJob() {
        val work = WorkToken().also { token = it }
        val job = mutable.value.job ?: return
        WorkService.start(app)
        scope.launch {
            try {
                ready()
                job.items.filter { it.status != ItemStatus.DONE }.groupBy { it.track.videoId }
                    .forEach { (videoId, items) -> if (!work.canceled) runVideo(job, videoId, items, work) }
            } catch (e: Exception) {
                Log.e(TAG, "다운로드 작업 중단", e)
                failAll(job.items, e)
            } finally {
                mutable.update { s ->
                    val now = s.job ?: return@update s
                    val items = now.items.map {
                        if (work.canceled && it.status in listOf(ItemStatus.WAIT, ItemStatus.RUN)) {
                            it.copy(status = ItemStatus.CANCELED, percent = 0)
                        } else it
                    }
                    s.copy(job = now.copy(items = items, running = false, message = "", canceled = items.any { it.status == ItemStatus.CANCELED }))
                }
            }
        }
    }

    private suspend fun runVideo(job: DownloadJob, videoId: String, items: List<JobItem>, work: WorkToken) {
        val source: File
        var cuts = job.cuts
        try {
            val what = if (job.output.format == Format.MP3) "음원" else "영상"
            note("$what 받는 중")
            source = engine.source(videoId, job.output, work) { p -> note("$what 받는 중 ${p.toInt()}%") }
            if (job.playlist) cuts = adCuts(videoId, mutable.value).first
            note("")
        } catch (e: CanceledByUser) {
            Log.i(TAG, "다운로드 취소", e)
            return
        } catch (e: Exception) {
            Log.e(TAG, "원본 받기 실패", e)
            failAll(items, e)
            return
        }
        val gate = Semaphore(if (job.output.format == Format.MP3) PARALLEL else 1)
        coroutineScope {
            items.map { item -> async { gate.withPermit { if (!work.canceled) runTrack(job, item, source, cuts, work) } } }.awaitAll()
        }
        // 재생목록은 곡마다 원본이 달라 쌓이므로, 모두 끝난 원본은 바로 지운다
        val finished = mutable.value.job?.items?.filter { it.track.videoId == videoId }?.all { it.status == ItemStatus.DONE } == true
        if (job.playlist && finished && !source.delete()) Log.w(TAG, "원본 임시 파일을 지우지 못함")
    }

    private fun runTrack(job: DownloadJob, item: JobItem, source: File, cuts: List<Cut>, work: WorkToken) {
        val track = item.track
        val target = File(engine.work, "out_${track.id}.${job.output.format.extension}")
        try {
            setItem(track.id) { it.copy(status = ItemStatus.RUN) }
            val toEnd = job.playlist || track.end >= job.totalDuration
            val number = if (item.number > 0) item.number.toString() else "1"
            engine.encode(
                source, target, track, toEnd, TrackPlanner.cutsWithin(track.start, track.end, cuts),
                job.output, job.album, number, work,
            ) { p -> setItem(track.id) { it.copy(percent = p) } }
            work.check()
            val name = TrackPlanner.fileName(item.number.takeIf { it > 0 }, track.title, job.output.format.extension)
            val uri = Store.save(app, job.folder, target, name, job.output.format)
            val song = if (job.output.format == Format.MP3) Song(uri.toString(), track.title) else null
            if (song != null) {
                runCatching { MusicStore.get(app).record(song, job.folder) }
                    .onFailure { Log.w(TAG, "다운로드 기록 저장 실패", it) }
            }
            setItem(track.id) { it.copy(status = ItemStatus.DONE, percent = 100, song = song) }
        } catch (e: CanceledByUser) {
            Log.i(TAG, "변환 취소", e)
        } catch (e: Exception) {
            Log.e(TAG, "곡 저장 실패", e)
            setItem(track.id) { it.copy(status = ItemStatus.FAILED, percent = 0, error = describe(e)) }
        } finally {
            if (target.exists() && !target.delete()) Log.w(TAG, "임시 파일을 지우지 못함")
        }
    }

    private fun failAll(items: List<JobItem>, e: Exception) {
        val text = describe(e)
        items.forEach { item ->
            setItem(item.track.id) {
                if (it.status == ItemStatus.DONE) it else it.copy(status = ItemStatus.FAILED, percent = 0, error = text)
            }
        }
    }

    private fun note(message: String) = mutable.update { s -> s.copy(job = s.job?.copy(message = message)) }

    private fun setItem(id: Int, change: (JobItem) -> JobItem) = mutable.update { s ->
        s.copy(job = s.job?.let { job -> job.copy(items = job.items.map { if (it.track.id == id) change(it) else it }) })
    }

    /** 상세 내용은 로그에만 남기고 화면에는 조치 방법을 보여준다. */
    private fun describe(e: Exception): String {
        val text = e.message.orEmpty()
        fun has(vararg keys: String) = keys.any { text.contains(it, ignoreCase = true) }
        return when {
            e is Store.FolderLost -> "저장 폴더를 사용할 수 없습니다. 곡 선택 화면에서 폴더를 다시 선택하세요."
            has("private video") -> "비공개 영상이라 받을 수 없습니다."
            has("video unavailable", "video is unavailable") -> "볼 수 없는 영상입니다."
            has("sign in to confirm") -> "유튜브가 로그인을 요구해 받을 수 없습니다."
            has("confirm your age", "age-restricted") -> "연령 제한 영상이라 받을 수 없습니다."
            has("members-only", "join this channel") -> "채널 회원 전용 영상이라 받을 수 없습니다."
            has("in your country", "not available in your") -> "이 지역에서 볼 수 없는 영상입니다."
            has("premieres in", "live event will begin") -> "아직 공개되지 않은 영상입니다."
            has("429", "too many requests") -> "요청이 많아 유튜브가 잠시 막았습니다. 잠시 뒤 다시 시도하세요."
            has("does not exist") -> "재생목록을 찾을 수 없습니다."
            has("unable to resolve host", "failed to resolve", "connection", "timed out", "network is unreachable") -> OFFLINE
            has("no space left", "ENOSPC") -> NO_SPACE
            has("실시간 방송") -> "길이를 알 수 없는 영상이라 받을 수 없습니다."
            has("받을 수 있는 곡이 없음", "재생목록이 비어") -> "받을 수 있는 곡이 없습니다."
            e is YoutubeDLException -> "영상을 받지 못했습니다. 설정에서 추출 엔진을 업데이트한 뒤 다시 시도하세요."
            else -> "작업에 실패했습니다. 다시 시도하세요."
        }
    }
}
