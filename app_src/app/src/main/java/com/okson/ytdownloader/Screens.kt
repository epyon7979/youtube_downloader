package com.okson.ytdownloader

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.key

private val rates = listOf(128, 192, 256, 320)
private val cutColor = Color(0xFFFFD23F)
private val round = RoundedCornerShape(12.dp)

@Composable
internal fun TopBar(
    title: String, onBack: (() -> Unit)? = null, weight: FontWeight = FontWeight.Bold,
    compact: Boolean = false, action: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "뒤로") }
        Text(title, Modifier.weight(1f).padding(horizontal = 12.dp), color = Look.colors.onSurface,
            style = MaterialTheme.typography.titleLarge, fontWeight = weight,
            fontSize = if (compact) 16.sp else MaterialTheme.typography.titleLarge.fontSize)
        action()
    }
}

@Composable
private fun Sub(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Label(text: String) =
    Text(text, Modifier.padding(top = 18.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)

@Composable
private fun Note(text: String) = Text(
    text,
    Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp))
        .background(Look.colors.surfaceVariant).padding(14.dp, 10.dp),
    style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun CheckRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (sub.isNotEmpty()) Sub(sub)
        }
        Checkbox(checked, null, Modifier.padding(8.dp))
    }
    HorizontalDivider()
}

@Composable
private fun <T> Choice(options: List<T>, selected: T, label: (T) -> String, enabled: Boolean = true, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                option == selected, { onSelect(option) }, SegmentedButtonDefaults.itemShape(i, options.size, round), icon = {}, enabled = enabled,
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Look.colors.secondaryContainer, activeContentColor = Look.colors.onSecondaryContainer,
                    inactiveContainerColor = Color.White,
                    activeBorderColor = Look.colors.primary, inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

@Composable
private fun AudioQuality(output: Output) {
    Choice(rates, output.kbps, { "$it" }) { AppModel.setOutput(output.copy(kbps = it)) }
    if (output.kbps > 192) {
        Sub("원본이 보통 128~160kbps라 음질은 더 좋아지지 않고 용량만 커집니다.", Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun PictureQuality(output: Output) {
    Choice(VideoQuality.entries, output.quality, { it.label }) { AppModel.setOutput(output.copy(quality = it)) }
    if (output.quality == VideoQuality.BEST) Sub("4K 영상은 용량이 매우 크고 오래 걸릴 수 있습니다.", Modifier.padding(top = 6.dp))
}

@Composable
private fun FolderRow(state: AppState) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) AppModel.setFolder(uri)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("저장 폴더")
            Sub(state.folderName)
        }
        FilledTonalButton({ picker.launch(Store.folderUri(state.folder, state.output.format)) }, enabled = state.job?.running != true) { Text("변경") }
    }
    HorizontalDivider()
}

@Composable
private fun Footer(content: @Composable ColumnScope.() -> Unit) {
    HorizontalDivider()
    Column(Modifier.fillMaxWidth().padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun PrimaryButton(onClick: () -> Unit, modifier: Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    Button(onClick, modifier.heightIn(min = 54.dp), enabled = enabled, shape = round, contentPadding = PaddingValues(8.dp, 6.dp)) { content() }
}

@Composable
private fun SecondaryButton(onClick: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) =
    FilledTonalButton(onClick, modifier.heightIn(min = 54.dp), shape = round, contentPadding = PaddingValues(8.dp, 6.dp)) { content() }

@Composable
private fun WideButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    PrimaryButton(onClick, Modifier.fillMaxWidth(), enabled) { Text(text, fontWeight = FontWeight.Bold) }

@Composable
private fun WideSecondary(text: String, onClick: () -> Unit) =
    SecondaryButton(onClick, Modifier.fillMaxWidth()) { Text(text, fontWeight = FontWeight.Bold) }

/** 하단에 나란히 놓는 버튼의 두 줄 문구 */
@Composable
private fun TwoLine(main: String, sub: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(main, fontWeight = FontWeight.Normal)
    Text(sub, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun HomeScreen(state: AppState, modifier: Modifier) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxSize()) {
        TopBar("유튜브 다운로더") {
            TextButton({ AppModel.go(Screen.MUSIC) }, enabled = !state.analyzing) { Text("내 음악") }
            IconButton({ AppModel.go(Screen.SETTINGS) }, enabled = !state.analyzing) { Icon(painterResource(R.drawable.ic_settings), "설정") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Label("유튜브 주소")
            OutlinedTextField(
                state.url, AppModel::setUrl, Modifier.fillMaxWidth(),
                placeholder = { Text("영상 또는 재생목록 링크", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true, enabled = !state.analyzing, shape = round, colors = Look.field(),
                isError = state.error.isNotEmpty(),
                trailingIcon = {
                    IconButton({
                        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(context).toString() else ""
                        if (text.isNotBlank()) AppModel.setUrl(text.trim())
                    }, enabled = !state.analyzing) {
                        Icon(painterResource(R.drawable.ic_paste), "붙여넣기")
                    }
                },
            )
            if (state.error.isNotEmpty()) Text(state.error, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error)
            Label("저장 형식")
            Choice(Format.entries, state.output.format, { it.name }) { AppModel.setOutput(state.output.copy(format = it)) }
            if (state.output.format == Format.MP3) {
                Label("음질 (kbps)")
                AudioQuality(state.output)
            } else {
                Label("화질")
                PictureQuality(state.output)
            }
            HorizontalDivider(Modifier.padding(top = 22.dp))
            CheckRow("광고 구간 제외", "영상에 포함된 협찬 광고 등을 건너뜁니다", state.adOn, AppModel::setAd)
        }
        Footer {
            if (state.analyzing) {
                Text(state.message)
                val percent = state.percent
                if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
                WideSecondary("취소", onClick = AppModel::cancel)
            } else {
                WideButton("링크 분석하기", !state.engineBusy && state.url.isNotBlank()) {
                    focus.clearFocus()
                    AppModel.analyze()
                }
            }
        }
    }
}

private sealed interface Sheet {
    data object Range : Sheet
    data object Cuts : Sheet
    data class Edit(val track: Track) : Sheet
}

@Composable
fun DownloadScreens(state: AppState, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val tracks = rememberLazyListState()
    key(state.job?.sessionId) {
        val music = rememberMusic()
        val downloads = rememberLazyListState()
        if (state.screen == Screen.LIST) {
            val type = MaterialTheme.typography
            val small = type.copy(
                bodyLarge = type.bodyMedium.copy(fontWeight = FontWeight.Normal),
                bodyMedium = type.bodySmall.copy(fontWeight = FontWeight.Normal),
                bodySmall = type.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Normal),
                labelLarge = type.labelMedium.copy(fontWeight = FontWeight.Normal),
                labelMedium = type.labelSmall.copy(fontWeight = FontWeight.Normal),
                titleLarge = type.titleMedium.copy(fontWeight = FontWeight.Normal),
                titleMedium = type.bodyMedium.copy(fontWeight = FontWeight.Normal),
                titleSmall = type.bodySmall.copy(fontWeight = FontWeight.Normal),
            )
            MaterialTheme(typography = small) {
                ListScreen(state, modifier, music, tracks, query) { query = it }
            }
        }
        else JobScreen(state, modifier, music, downloads)
    }
}

@Composable
private fun ListScreen(
    state: AppState, modifier: Modifier, music: Music, scroll: LazyListState,
    find: String, onFind: (String) -> Unit,
) {
    val video = state.video ?: return
    val job = state.job
    val running = job?.running == true
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val playlist = video.kind == SourceKind.PLAYLIST
    val tracks = video.tracks
    val numbers = remember(tracks) { tracks.withIndex().associate { it.value.id to it.index + 1 } }
    val shown = remember(tracks, find) { tracks.filter { it.title.contains(find.trim(), ignoreCase = true) } }
    fun left(t: Track) = TrackPlanner.remaining(t, state.cuts)

    Column(modifier.fillMaxSize()) {
        TopBar("곡 선택", { AppModel.go(state.backScreen()) }, FontWeight.Normal, compact = true) {
            if (job != null && !running) {
                TextButton({ AppModel.go(Screen.JOB) }) { Text("다운로드 결과", fontWeight = FontWeight.Normal) }
            }
        }
        LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(horizontal = 20.dp)) {
            item {
                AnalysisSummary(video, state)
                FolderRow(state)
                if (state.error.isNotEmpty()) Text(state.error, color = MaterialTheme.colorScheme.error)
                if (state.output.format == Format.MP4 && state.cuts.any { it.on }) Note("제외 구간이 들어 있는 곡은 영상을 다시 만들어야 해서 오래 걸립니다.")
                if (video.kind == SourceKind.SILENCE) {
                    Note(
                        if (tracks.size > 1) "챕터와 시간표가 없어 무음 구간으로 추정했습니다. 저장하기 전에 곡 제목과 구간을 확인하세요."
                        else "곡 경계를 찾지 못했습니다. 수정 버튼에서 나눌 시각을 직접 입력할 수 있습니다.",
                    )
                }
                if (state.cutNotice.isNotEmpty()) Note(state.cutNotice)
                if (playlist) {
                    if (state.adOn) Sub("광고 구간은 다운로드할 때 영상별로 확인해 제외합니다.", Modifier.padding(vertical = 6.dp))
                } else {
                    val on = state.cuts.filter { it.on }
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("제외 구간")
                            val total = TrackPlanner.cutsWithin(0.0, video.duration, on).sumOf { it.second - it.first }
                            Sub(if (on.isEmpty()) "없음" else "${on.size}곳, 총 ${TimeText.format(total)}")
                        }
                        FilledTonalButton({ sheet = Sheet.Cuts }) { Text("편집") }
                    }
                    HorizontalDivider()
                    CheckRow("곡별로 나누기", "끄면 파일 1개로 저장", state.split, AppModel::setSplit)
                }
            }
            if (state.split) {
                item {
                    OutlinedTextField(find, onFind, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("곡 제목 검색") }, singleLine = true, shape = round, colors = Look.field())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val pad = PaddingValues(horizontal = 6.dp)
                        TextButton({ AppModel.selectAll(true) }, contentPadding = pad) { Text("전체 선택") }
                        TextButton({ AppModel.selectAll(false) }, contentPadding = pad) { Text("선택 해제") }
                        TextButton({ sheet = Sheet.Range }, contentPadding = pad) { Text("범위 선택") }
                        TextButton(AppModel::undo, enabled = state.undo != null, contentPadding = pad) { Text("되돌리기") }
                    }
                }
                if (shown.isEmpty()) item { Text("검색 결과가 없습니다.", Modifier.padding(vertical = 16.dp)) }
                items(shown, key = { it.id }) { track ->
                    TrackRow(track, numbers[track.id] ?: 0, playlist, left(track), state.output, !running) { sheet = Sheet.Edit(track) }
                }
            }
        }
        Footer {
            PlayerBar(music)
            val picked = tracks.filter { it.on }
            if (job != null && job.running) {
                PrimaryButton({ AppModel.go(Screen.JOB) }, Modifier.fillMaxWidth()) {
                    TwoLine("다운로드 진행 보기", "${job.done} / ${job.items.size}곡 완료")
                }
            } else if (state.split) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton({ AppModel.download(picked) }, Modifier.weight(1f), picked.isNotEmpty()) {
                        TwoLine("선택 ${picked.size}곡 받기", state.output.size(picked.sumOf(::left)))
                    }
                    SecondaryButton({ AppModel.download(tracks) }, Modifier.weight(1f)) {
                        TwoLine("전체 ${tracks.size}곡 받기", state.output.size(tracks.sumOf(::left)))
                    }
                }
            } else {
                PrimaryButton(AppModel::downloadWhole, Modifier.fillMaxWidth()) { Text("파일 1개로 다운로드", fontWeight = FontWeight.Normal) }
            }
        }
    }
    when (val open = sheet) {
        null -> Unit
        Sheet.Range -> RangeDialog(tracks.size) { sheet = null }
        Sheet.Cuts -> CutsDialog(state.cuts, video.duration) { sheet = null }
        is Sheet.Edit -> EditDialog(open.track, video, numbers[open.track.id] ?: 0) { sheet = null }
    }
}

@Composable
internal fun TrackMark(number: Int, checked: Boolean, enabled: Boolean = true) {
    Box(
        Modifier.size(42.dp).then(
            if (checked) Modifier.background(Look.colors.primary, CircleShape)
            else Modifier.border(1.5.dp, if (enabled) Look.colors.outline else Look.colors.outlineVariant, CircleShape),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(painterResource(R.drawable.ic_check), null, tint = Color.White)
        else Text("$number", color = Look.colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TrackRow(track: Track, number: Int, playlist: Boolean, left: Double, output: Output, canDownload: Boolean, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).toggleable(track.on, role = Role.Checkbox) { AppModel.toggle(track.id, it) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackMark(number, track.on)
            Column(Modifier.padding(start = 12.dp)) {
                Text(if (track.on) "$number. ${track.title}" else track.title, color = Look.colors.onSurface, fontWeight = FontWeight.Normal)
                val time = if (playlist) TimeText.format(track.length) else "${TimeText.format(track.start)} - ${TimeText.format(track.end)}"
                Sub(if (track.length > 0 && left < TrackPlanner.MIN_LENGTH) "$time · 제외 구간" else "$time · ${output.size(left)}")
            }
        }
        IconButton(onEdit) { Icon(painterResource(R.drawable.ic_edit), "${track.title} 수정") }
        IconButton({ AppModel.download(listOf(track)) }, enabled = canDownload) { Icon(painterResource(R.drawable.ic_download), "${track.title} 이 곡만 받기") }
    }
    HorizontalDivider()
}

@Composable
private fun AnalysisSummary(video: Video, state: AppState) {
    val tracks = video.tracks
    val cuts = state.cuts.filter { it.on }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(video.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Normal,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
        Sub(listOfNotNull(video.kind.label, TimeText.format(video.duration).takeIf { video.duration > 0 },
            state.output.label).joinToString("  ·  "))
        if (video.kind != SourceKind.PLAYLIST && video.duration > 0) {
            Canvas(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(8.dp)
                .clip(CircleShape).background(Look.colors.outlineVariant)) {
                fun x(seconds: Double) = (seconds / video.duration).coerceIn(0.0, 1.0).toFloat() * size.width
                fun segment(start: Double, end: Double, color: Color) {
                    val width = x(end) - x(start)
                    if (width > 0) drawRect(color, Offset(x(start), 0f), Size(width, size.height))
                }
                if (!state.split) drawRect(Look.colors.primary)
                else tracks.filter { it.on }.forEach { segment(it.start, it.end, Look.colors.primary) }
                if (state.split) tracks.drop(1).forEach {
                    drawRect(Color.White, Offset(x(it.start), 0f), Size(1.dp.toPx(), size.height))
                }
                cuts.forEach { segment(it.start, it.end, cutColor) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (state.split) "전체 ${tracks.size}곡 중 ${tracks.count { it.on }}곡 선택" else "파일 1개로 저장",
                color = Look.colors.primary, style = MaterialTheme.typography.bodyMedium)
            if (cuts.isNotEmpty()) Sub("제외 구간 ${cuts.size}곳")
        }
    }
    HorizontalDivider()
}

@Composable
private fun JobScreen(state: AppState, modifier: Modifier, music: Music, scroll: LazyListState) {
    val job = state.job ?: return
    val context = LocalContext.current
    var openFailed by remember { mutableStateOf(false) }
    val songs = job.items.mapNotNull { it.song }
    Column(modifier.fillMaxSize()) {
        val title = if (job.running) "다운로드 중" else if (job.canceled) "취소됨" else if (job.failed > 0) "일부 실패" else "다운로드 완료"
        TopBar(title, { AppModel.go(Screen.LIST) }, FontWeight.Normal) {
            TextButton({ AppModel.go(Screen.LIST) }) { Text("곡 선택") }
        }
        LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(horizontal = 20.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            { job.items.sumOf { it.percent } / 100f / job.items.size }, Modifier.size(126.dp),
                            color = Look.colors.primary, trackColor = Look.colors.secondaryContainer, strokeWidth = 6.dp,
                        )
                        Text("${job.done} / ${job.items.size}곡", color = Look.colors.onSurface, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
                Sub("${job.output.label} · ${job.folderName}")
                if (job.running) Sub(job.message.ifEmpty { "변환 중" } + " · 화면을 꺼도 계속 진행됩니다.")
                if (job.failed > 0 && !job.running) Note("${job.failed}곡을 저장하지 못했습니다. 안내를 확인하고 다시 시도하세요.")
                if (openFailed) Note("폴더를 열 앱을 찾지 못했습니다. 내 파일 앱에서 ${job.folderName} 폴더를 확인하세요.")
                if (!job.running && job.failed > 0) {
                    FolderRow(state)
                    if (state.error.isNotBlank()) Note(state.error)
                }
                if (songs.isNotEmpty()) MusicActions(music, songs)
            }
            items(job.items, key = { it.track.id }) { item ->
                if (item.song != null) {
                    SongRow(music, item.song, item.number.coerceAtLeast(1))
                    return@items
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TrackMark(item.number.coerceAtLeast(1), checked = false, enabled = false)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(item.track.title)
                        if (item.error.isNotEmpty()) Text(item.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    val done = item.status == ItemStatus.DONE
                    Text(
                        when (item.status) {
                            ItemStatus.WAIT -> "대기"
                            ItemStatus.RUN -> "변환 ${item.percent}%"
                            ItemStatus.DONE -> "완료"
                            ItemStatus.FAILED -> "실패"
                            ItemStatus.CANCELED -> "취소"
                        },
                        Modifier.padding(start = 8.dp),
                        color = if (item.status == ItemStatus.FAILED) MaterialTheme.colorScheme.error else if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (done) FontWeight.Bold else FontWeight.Normal,
                    )
                }
                HorizontalDivider()
            }
        }
        Footer {
            PlayerBar(music)
            if (job.running) {
                WideSecondary("취소", onClick = AppModel::cancel)
            } else {
                if (job.done < job.items.size) WideButton(if (job.canceled) "남은 곡 이어받기" else "실패한 곡 다시 받기", onClick = AppModel::retry)
                WideSecondary("폴더 열기") {
                    openFailed = !openFolder(context, job)
                }
            }
        }
    }
}

private fun openFolder(context: Context, job: DownloadJob): Boolean = try {
    context.startActivity(Store.openIntent(job.folder, job.output.format))
    true
} catch (e: ActivityNotFoundException) {
    Log.w("JobScreen", "폴더를 열 앱이 없음", e)
    false
} catch (e: SecurityException) {
    Log.w("JobScreen", "폴더 열기 권한 없음", e)
    false
}

@Composable
fun SettingsScreen(state: AppState, modifier: Modifier) {
    Column(modifier.fillMaxSize()) {
        TopBar("설정", { AppModel.go(Screen.HOME) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Label("기본 MP3 음질 (kbps)")
            AudioQuality(state.output)
            Label("기본 MP4 화질")
            PictureQuality(state.output)
            Label("제외할 구간")
            AdCategory.entries.forEach { c ->
                CheckRow(c.label, if (c == AdCategory.INTRO) "켜면 곡 일부가 잘릴 수 있음" else "", c in state.categories) { AppModel.setCategory(c, it) }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("추출 엔진 ${state.engine}")
                    Sub(state.engineMessage.ifEmpty { "다운로드가 안 되면 업데이트하세요" })
                }
                FilledTonalButton(AppModel::updateEngine, enabled = !state.engineBusy) { Text("업데이트") }
            }
        }
    }
}
