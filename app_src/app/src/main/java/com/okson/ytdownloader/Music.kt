package com.okson.ytdownloader

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.widget.Toast
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class Music(private val context: Context) : Player.Listener {
    val store = MusicStore.get(context)
    var selected by mutableStateOf(emptySet<String>())
    var revision by mutableIntStateOf(0)
    var current by mutableStateOf<Song?>(null)
    var playing by mutableStateOf(false)
    var position by mutableIntStateOf(0)
    var duration by mutableIntStateOf(0)
    private var player: MediaController? = null
    private var pending = emptyList<Song>()
    private var closed = false
    private val connection = MediaController.Builder(
        context, SessionToken(context, ComponentName(context, PlaybackService::class.java))
    ).buildAsync()

    init {
        connection.addListener({
            if (!closed) {
                runCatching { connection.get() }.onSuccess { controller ->
                    player = controller
                    controller.addListener(this)
                    sync(controller)
                    if (pending.isNotEmpty()) start(pending)
                }.onFailure {
                    Toast.makeText(context, "재생 서비스에 연결하지 못했습니다.", Toast.LENGTH_SHORT).show()
                }
            }
        }, context.mainExecutor)
    }

    fun start(songs: List<Song>) {
        if (songs.isEmpty()) return
        val engine = player
        if (engine == null) {
            pending = songs
            return
        }
        pending = emptyList()
        engine.setMediaItems(songs.map { song ->
            MediaItem.Builder().setMediaId(song.uri).setUri(song.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(song.title).build())
                .build()
        })
        engine.prepare()
        engine.play()
    }

    override fun onEvents(player: Player, events: Player.Events) = sync(player)

    private fun sync(player: Player) {
        if (player.playbackState == Player.STATE_ENDED || player.playerError != null) {
            current = null
            playing = false
            return
        }
        current = player.currentMediaItem?.let { Song(it.mediaId, it.mediaMetadata.title?.toString().orEmpty()) }
        playing = player.playWhenReady
        updateTime()
    }

    override fun onPlayerError(error: PlaybackException) {
        Toast.makeText(context, "파일을 재생할 수 없습니다. 저장 위치와 접근 권한을 확인하세요.", Toast.LENGTH_LONG).show()
    }

    fun updateTime() {
        position = player?.currentPosition?.toInt() ?: 0
        duration = player?.duration?.coerceAtLeast(0)?.toInt() ?: 0
    }

    fun pause() { player?.pause() }
    fun toggle() { if (playing) pause() else player?.play() }
    fun previous() { player?.seekToPrevious() }
    fun next() { player?.seekToNextMediaItem() }
    fun seek(value: Float) { player?.seekTo(value.toLong()) }
    fun release() {
        closed = true
        player?.removeListener(this)
        MediaController.releaseFuture(connection)
        player = null
    }
}

@Composable
internal fun rememberMusic(): Music {
    val context = LocalContext.current.applicationContext
    val music = remember(context) { Music(context) }
    DisposableEffect(music) {
        onDispose { music.release() }
    }
    return music
}

@Composable
internal fun SongRow(music: Music, song: Song, number: Int) {
    val selected = song.uri in music.selected
    val active = music.current?.uri == song.uri
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 56.dp).toggleable(selected, role = Role.Checkbox) {
            music.selected = if (it) music.selected + song.uri else music.selected - song.uri
        }, verticalAlignment = Alignment.CenterVertically) {
            TrackMark(number, selected)
            Text(if (selected) "$number. ${song.title}" else song.title,
                Modifier.padding(start = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
        TextButton({ if (active) music.toggle() else music.start(listOf(song)) }) {
            Text(if (active && music.playing) "일시정지" else "재생")
        }
    }
    HorizontalDivider()
}

@Composable
internal fun PlayerBar(music: Music) {
    val song = music.current ?: return
    var drag by remember(song) { mutableStateOf<Float?>(null) }
    LaunchedEffect(song, music.playing) {
        while (music.playing) {
            music.updateTime()
            delay(500)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        Slider(drag ?: music.position.toFloat(), { drag = it },
            valueRange = 0f..music.duration.coerceAtLeast(1).toFloat(),
            onValueChangeFinished = { drag?.let(music::seek); drag = null })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(TimeText.format((drag?.toInt() ?: music.position) / 1000.0) + " / " +
                TimeText.format(music.duration / 1000.0), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(music::previous) { Text("이전") }
            FilledTonalButton(music::toggle) { Text(if (music.playing) "일시정지" else "재생") }
            TextButton(music::next) { Text("다음") }
        }
    }
}

@Composable
internal fun MusicActions(music: Music, songs: List<Song>) {
    val chosen = songs.filter { it.uri in music.selected }
    var naming by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        TextButton({ music.selected = if (chosen.size == songs.size) emptySet() else songs.map { it.uri }.toSet() }) {
            Text(if (chosen.size == songs.size) "선택 해제" else "전체 선택")
        }
        TextButton({ naming = true }, enabled = chosen.isNotEmpty()) { Text("목록 만들기") }
        FilledTonalButton({ music.start(chosen.ifEmpty { songs }) }) {
            Text(if (chosen.isEmpty()) "전체 재생" else "${chosen.size}곡 재생")
        }
    }
    if (naming) {
        var name by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { if (!saving) naming = false },
            title = { Text("새 재생목록 · ${chosen.size}곡") },
            text = {
                OutlinedTextField(name, { name = it; error = "" }, singleLine = true, enabled = !saving,
                    label = { Text("재생목록 이름") }, isError = error.isNotEmpty(), supportingText = { Text(error) })
            },
            confirmButton = {
                TextButton({
                    saving = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { music.store.create(name.trim(), chosen) } }
                        saving = false
                        result.onSuccess {
                            naming = false
                            music.selected = emptySet()
                            music.revision++
                            Toast.makeText(context, "내 음악에 재생목록을 저장했습니다.", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            error = if (it is SQLiteConstraintException) "이미 사용 중인 이름입니다." else "목록을 저장하지 못했습니다."
                        }
                    }
                }, enabled = name.isNotBlank() && !saving) { Text("저장") }
            },
            dismissButton = { TextButton({ naming = false }, enabled = !saving) { Text("취소") } })
    }
}

@Composable
fun MusicScreen(modifier: Modifier) {
    val music = rememberMusic()
    var name by remember { mutableStateOf<String?>(null) }
    var names by remember { mutableStateOf(emptyList<String>()) }
    var songs by remember { mutableStateOf<List<Song>?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun select(value: String?) {
        expanded = false
        music.selected = emptySet()
        songs = null
        name = value
        music.revision++
    }
    LaunchedEffect(name, music.revision) {
        val list = name
        val data = withContext(Dispatchers.IO) { music.store.names() to music.store.songs(list) }
        names = data.first
        songs = data.second
    }
    Column(modifier.fillMaxSize()) {
        TopBar("내 음악", { AppModel.go(Screen.HOME) })
        Column(Modifier.padding(horizontal = 20.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    FilledTonalButton({ expanded = true }) {
                        Text((name ?: "다운로드 완료") + " ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        DropdownMenuItem({ Text("다운로드 완료") }, { select(null) })
                        names.forEach { entry -> DropdownMenuItem({ Text(entry) }, { select(entry) }) }
                    }
                }
                if (name != null) TextButton({ deleting = true }) { Text("목록 삭제") }
            }
            val tracks = songs
            when {
                tracks == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                tracks.isEmpty() -> Text("새로 다운로드한 MP3가 여기에 표시됩니다.", Modifier.padding(vertical = 24.dp))
                else -> {
                    MusicActions(music, tracks)
                    LazyColumn(Modifier.weight(1f)) {
                        itemsIndexed(tracks, key = { _, song -> song.uri }) { index, song -> SongRow(music, song, index + 1) }
                    }
                }
            }
            PlayerBar(music)
        }
    }
    if (deleting) {
        val list = name ?: return
        AlertDialog(onDismissRequest = { deleting = false },
            title = { Text("‘$list’ 목록을 삭제할까요?") },
            text = { Text("MP3 파일은 그대로 유지됩니다.") },
            confirmButton = { TextButton({
                deleting = false
                scope.launch {
                    withContext(Dispatchers.IO) { music.store.delete(list) }
                    select(null)
                }
            }) { Text("삭제") } },
            dismissButton = { TextButton({ deleting = false }) { Text("취소") } })
    }
}
