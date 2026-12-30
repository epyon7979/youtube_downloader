package com.okson.ytdownloader

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class CanceledByUser : Exception("사용자 취소")

/** 작업 1건의 취소 표시와 실행 중인 외부 프로세스를 묶는다. */
class WorkToken {
    val id: String = UUID.randomUUID().toString()

    @Volatile
    var canceled = false
        private set
    private val processes: MutableSet<Process> = ConcurrentHashMap.newKeySet()

    fun check() {
        if (canceled) throw CanceledByUser()
    }

    fun attach(process: Process) {
        processes += process
        if (canceled) process.destroy()
    }

    fun detach(process: Process) {
        processes -= process
    }

    fun cancel() {
        canceled = true
        YoutubeDL.destroyProcessById(id)
        processes.forEach(Process::destroy)
    }
}

/** yt-dlp와 FFmpeg 실행. 모두 백그라운드 스레드에서 호출한다. */
class Engine(private val app: Context) {
    val work = File(app.cacheDir, "work")

    fun initialize() {
        YoutubeDL.init(app)
        FFmpeg.init(app)
    }

    fun version(): String = YoutubeDL.version(app) ?: "기본 내장 버전"

    fun update(): Boolean =
        YoutubeDL.updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE) == YoutubeDL.UpdateStatus.DONE

    fun info(url: String, playlist: Boolean, token: WorkToken): JSONObject {
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            if (playlist) addOption("--flat-playlist") else addOption("--no-playlist")
        }
        return JSONObject(youtube(request, token, null))
    }

    /** 원본을 받는다. 이미 받은 파일이 있으면 그대로 쓴다. */
    fun source(videoId: String, output: Output, token: WorkToken, progress: (Float) -> Unit): File {
        val video = output.format == Format.MP4
        val key = if (video) "${videoId}_${output.quality.name}" else videoId
        find(key)?.let { return it }
        if (!work.isDirectory && !work.mkdirs()) throw IOException("작업 폴더를 만들 수 없음")
        val request = YoutubeDLRequest("https://www.youtube.com/watch?v=$videoId").apply {
            addOption("--no-playlist")
            if (video) {
                val height = output.quality.height
                addOption("-f", "bv*+ba/b")
                // 1080p 이하는 재생 호환성이 가장 좋은 H.264를 우선한다
                addOption("-S", if (height != null) "res:$height,vcodec:h264,acodec:aac" else "res,fps,acodec:aac")
                addOption("--merge-output-format", "mp4")
                addOption("--remux-video", "mp4")
            } else {
                addOption("-f", "bestaudio/best")
            }
            addOption("-o", "${work.absolutePath}/$key.%(ext)s")
        }
        youtube(request, token) { percent, _, _ -> if (percent >= 0f) progress(percent) }
        return find(key) ?: throw IOException("받은 원본 파일이 없음")
    }

    private fun find(key: String): File? =
        work.listFiles()?.firstOrNull { it.nameWithoutExtension == key && !it.name.startsWith("out_") && it.extension !in listOf("part", "ytdl", "mp3") }

    fun silences(source: File, duration: Double, token: WorkToken, progress: (Int) -> Unit): List<Pair<Double, Double>> {
        val found = mutableListOf<Pair<Double, Double>>()
        var start: Double? = null
        ffmpeg(
            listOf("-i", source.absolutePath, "-vn", "-af", "silencedetect=noise=-35dB:d=0.8", "-f", "null", "-"),
            duration, token, progress,
        ) { line ->
            value(line, "silence_start: ")?.let { start = it }
            value(line, "silence_end: ")?.let { end -> start?.let { found += it to end }; start = null }
        }
        return found
    }

    private fun value(line: String, key: String): Double? =
        if (key in line) line.substringAfter(key).trim().substringBefore(' ').toDoubleOrNull() else null

    /**
     * 원본에서 곡 구간만 잘라 저장 형식으로 만든다.
     * MP4는 그대로 복사해 화질 손실이 없고, 제외 구간이 있을 때만 다시 인코딩한다.
     */
    fun encode(
        source: File, target: File, track: Track, toEnd: Boolean, cuts: List<Pair<Double, Double>>,
        output: Output, album: String, number: String, token: WorkToken, progress: (Int) -> Unit,
    ) {
        val args = mutableListOf<String>()
        if (track.start > 0) args += listOf("-ss", number(track.start))
        if (!toEnd) args += listOf("-t", number(track.length))
        args += listOf("-i", source.absolutePath, "-map_metadata", "-1", "-map_chapters", "-1")
        if (output.format == Format.MP4) {
            args += videoArgs(track.length, cuts)
        } else {
            args += audioArgs(output.kbps, cuts)
        }
        args += listOf("-metadata", "title=${track.title}", "-metadata", "album=$album", "-metadata", "track=$number")
        args += target.absolutePath
        val length = track.length - cuts.sumOf { it.second - it.first }
        ffmpeg(args, length, token, progress) {}
        if (target.length() == 0L) throw IOException("변환된 파일이 비어 있음")
    }

    private fun audioArgs(kbps: Int, cuts: List<Pair<Double, Double>>): List<String> {
        val args = mutableListOf("-vn")
        if (cuts.isNotEmpty()) {
            val drop = cuts.joinToString("+") { "between(t,${number(it.first)},${number(it.second)})" }
            args += listOf("-af", "aselect='not($drop)',asetpts=N/SR/TB")
        }
        return args + listOf("-c:a", "libmp3lame", "-b:a", "${kbps}k", "-id3v2_version", "3")
    }

    private fun videoArgs(length: Double, cuts: List<Pair<Double, Double>>): List<String> {
        if (cuts.isEmpty()) return listOf("-map", "0:v:0", "-map", "0:a:0?", "-c", "copy", "-movflags", "+faststart")
        val keeps = TrackPlanner.keeps(length, cuts)
        val parts = keeps.mapIndexed { i, (from, to) ->
            val range = "${number(from)}:${number(to)}"
            "[0:v:0]trim=$range,setpts=PTS-STARTPTS[v$i];[0:a:0]atrim=$range,asetpts=PTS-STARTPTS[a$i]"
        }
        val joined = keeps.indices.joinToString("") { "[v$it][a$it]" }
        val filter = parts.joinToString(";") + ";${joined}concat=n=${keeps.size}:v=1:a=1[v][a]"
        return listOf("-filter_complex", filter, "-map", "[v]", "-map", "[a]") +
            listOf("-c:v", "libx264", "-preset", "veryfast", "-crf", "21", "-pix_fmt", "yuv420p") +
            listOf("-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart")
    }

    private fun number(value: Double) = String.format(Locale.ROOT, "%.3f", value)

    private fun youtube(request: YoutubeDLRequest, token: WorkToken, callback: ((Float, Long, String) -> Unit)?): String {
        token.check()
        try {
            val output = YoutubeDL.execute(request, token.id, callback).out
            token.check()
            return output
        } catch (e: YoutubeDL.CanceledException) {
            throw CanceledByUser().initCause(e)
        } catch (e: Exception) {
            token.check()
            throw e
        }
    }

    private fun ffmpeg(
        args: List<String>, length: Double, token: WorkToken, progress: (Int) -> Unit, onLine: (String) -> Unit,
    ) {
        token.check()
        val packages = File(app.noBackupFilesDir, "${YoutubeDL.baseName}/packages")
        val command = listOf(File(app.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath) +
            listOf("-hide_banner", "-nostdin", "-nostats", "-y", "-progress", "pipe:1") + args
        val builder = ProcessBuilder(command).redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] =
            listOf("python", "ffmpeg").joinToString(":") { "$packages/$it/usr/lib" }
        val process = builder.start()
        token.attach(process)
        val tail = ArrayDeque<String>()
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    val micros = if (line.startsWith("out_time_us=")) line.substringAfter('=').toLongOrNull() else null
                    if (micros != null && length > 0) progress((micros / 10_000 / length).toInt().coerceIn(0, 99))
                    onLine(line)
                    tail.addLast(line)
                    if (tail.size > 40) tail.removeFirst()
                }
            }
            val code = process.waitFor()
            token.check()
            if (code != 0) throw IOException("FFmpeg 종료 코드 $code\n${tail.joinToString("\n")}")
        } catch (e: IOException) {
            token.check()
            throw e
        } finally {
            process.destroy()
            token.detach(process)
        }
    }
}
