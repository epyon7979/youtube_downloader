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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val rates = listOf(128, 192, 256, 320)
private val cutColor = Color(0xFFFFD23F)
private val round = RoundedCornerShape(16.dp)

@Composable
private fun TopBar(title: String, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "뒤로") }
        Text(title, Modifier.weight(1f).padding(horizontal = 12.dp), color = Look.navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
        .background(Color.White.copy(alpha = 0.75f)).padding(14.dp, 10.dp),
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

/** 선택한 칸이 남색으로 채워지는 가로 선택 버튼 */
@Composable
private fun <T> Choice(options: List<T>, selected: T, label: (T) -> String, enabled: Boolean = true, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                option == selected, { onSelect(option) }, SegmentedButtonDefaults.itemShape(i, options.size, round), icon = {}, enabled = enabled,
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Look.navy, activeContentColor = Color.White, inactiveContainerColor = Color.White.copy(alpha = 0.6f),
                    activeBorderColor = Look.navy, inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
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
        FilledTonalButton({ picker.launch(Store.folderUri(state.folder, state.output.format)) }) { Text("변경") }
    }
    HorizontalDivider()
}

@Composable
private fun Footer(content: @Composable ColumnScope.() -> Unit) {
    HorizontalDivider()
    Column(Modifier.fillMaxWidth().padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun GradientButton(onClick: () -> Unit, modifier: Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val fill = if (enabled) Look.gradient else Look.disabled
    Box(
        modifier.heightIn(min = 54.dp).shadow(if (enabled) 6.dp else 0.dp, round).background(fill, round)
            .clickable(enabled, role = Role.Button, onClick = onClick).padding(8.dp, 6.dp),
        contentAlignment = Alignment.Center,
    ) { CompositionLocalProvider(LocalContentColor provides Color.White, content = content) }
}

@Composable
private fun NavyButton(onClick: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) =
    Button(onClick, modifier.heightIn(min = 54.dp), shape = round, contentPadding = PaddingValues(8.dp, 6.dp), elevation = ButtonDefaults.buttonElevation(4.dp)) { content() }

@Composable
private fun WideButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    GradientButton(onClick, Modifier.fillMaxWidth(), enabled) { Text(text, fontWeight = FontWeight.Bold) }

@Composable
private fun WideOutline(text: String, onClick: () -> Unit) =
    NavyButton(onClick, Modifier.fillMaxWidth()) { Text(text, fontWeight = FontWeight.Bold) }

/** 하단에 나란히 놓는 버튼의 두 줄 문구 */
@Composable
private fun TwoLine(main: String, sub: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(main, fontWeight = FontWeight.Bold)
    Text(sub, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun HomeScreen(state: AppState, modifier: Modifier) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxSize()) {
        TopBar("유튜브 다운로더") {
            IconButton({ AppModel.go(Screen.SETTINGS) }, enabled = !state.analyzing) { Icon(painterResource(R.drawable.ic_settings), "설정") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(state.url, AppModel::setUrl, Modifier.weight(1f), label = { Text("유튜브 주소") }, singleLine = true, enabled = !state.analyzing, shape = round, colors = Look.field())
                IconButton({
                    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                    val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(context).toString() else ""
                    if (text.isNotBlank()) AppModel.setUrl(text.trim())
                }, Modifier.padding(top = 8.dp).size(54.dp).shadow(4.dp, round).background(Look.gradient, round), enabled = !state.analyzing) {
                    Icon(painterResource(R.drawable.ic_paste), "붙여넣기", tint = Color.White)
                }
            }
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
            FolderRow(state)
            CheckRow("광고 구간 제외", "협찬 등 영상 안에 녹화된 구간", state.adOn, AppModel::setAd)
        }
        Footer {
            if (state.analyzing) {
                Text(state.message)
                val percent = state.percent
                if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
                WideOutline("취소", onClick = AppModel::cancel)
            } else {
                WideButton("분석하기", !state.engineBusy) {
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
fun ListScreen(state: AppState, modifier: Modifier) {
    val video = state.video ?: return
    var find by rememberSaveable { mutableStateOf("") }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val playlist = video.kind == SourceKind.PLAYLIST
    val tracks = video.tracks
    val numbers = remember(tracks) { tracks.withIndex().associate { it.value.id to it.index + 1 } }
    val shown = remember(tracks, find) { tracks.filter { it.title.contains(find.trim(), ignoreCase = true) } }
    fun left(t: Track) = TrackPlanner.remaining(t, state.cuts)

    Column(modifier.fillMaxSize()) {
        TopBar("곡 선택", { AppModel.go(Screen.HOME) })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(20.dp)).background(Look.gradient, RoundedCornerShape(20.dp)).padding(18.dp, 14.dp),
                ) {
                    Text(video.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${tracks.size}곡 · ${TimeText.format(video.duration)} · ${video.kind.label}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    if (!playlist) Wave(video, state)
                }
                Sub(state.output.label + " · " + state.folderName, Modifier.padding(top = 8.dp))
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
                    OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("곡 제목 검색") }, singleLine = true, shape = round, colors = Look.field())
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
                    TrackRow(track, numbers[track.id] ?: 0, playlist, left(track), state.output) { sheet = Sheet.Edit(track) }
                }
            }
        }
        Footer {
            val picked = tracks.filter { it.on }
            if (state.split) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton({ AppModel.download(picked) }, Modifier.weight(1f), picked.isNotEmpty()) {
                        TwoLine("선택 ${picked.size}곡 받기", state.output.size(picked.sumOf(::left)))
                    }
                    NavyButton({ AppModel.download(tracks) }, Modifier.weight(1f)) {
                        TwoLine("전체 ${tracks.size}곡 받기", state.output.size(tracks.sumOf(::left)))
                    }
                }
            } else {
                WideButton("파일 1개로 다운로드", onClick = AppModel::downloadWhole)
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
private fun TrackRow(track: Track, number: Int, playlist: Boolean, left: Double, output: Output, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).toggleable(track.on, role = Role.Checkbox) { AppModel.toggle(track.id, it) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 선택한 곡은 채운 원, 선택하지 않은 곡은 번호만 보이는 빈 원
            Box(
                Modifier.size(42.dp).then(
                    if (track.on) Modifier.shadow(4.dp, CircleShape).background(Look.gradient, CircleShape)
                    else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (track.on) Icon(painterResource(R.drawable.ic_check), null, tint = Color.White)
                else Text("$number", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text(if (track.on) "$number. ${track.title}" else track.title, color = Look.navy, fontWeight = FontWeight.Medium)
                val time = if (playlist) TimeText.format(track.length) else "${TimeText.format(track.start)} - ${TimeText.format(track.end)}"
                Sub(if (track.length > 0 && left < TrackPlanner.MIN_LENGTH) "$time · 제외 구간" else "$time · ${output.size(left)}")
            }
        }
        IconButton(onEdit) { Icon(painterResource(R.drawable.ic_edit), "${track.title} 수정") }
        IconButton({ AppModel.download(listOf(track)) }) { Icon(painterResource(R.drawable.ic_download), "${track.title} 이 곡만 받기") }
    }
    HorizontalDivider()
}

/** 곡 배치를 보여주는 그림. 흐린 막대는 선택하지 않은 곡, 노란 막대는 제외 구간이다. */
@Composable
private fun Wave(video: Video, state: AppState) {
    val bar = Color.White
    Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(36.dp)) {
        val count = 100
        val step = size.width / count
        for (i in 0 until count) {
            val at = (i + 0.5) / count * video.duration
            val cut = state.cuts.any { it.on && at >= it.start && at < it.end }
            val on = !state.split || video.tracks.any { it.on && at >= it.start && at < it.end }
            val h = size.height * if (cut) 0.9f else (0.22 + abs(sin(i * 1.7) * cos(i * 0.6)) * 0.66).toFloat()
            drawRoundRect(
                if (cut) cutColor else bar.copy(alpha = if (on) 1f else 0.35f),
                Offset(i * step, (size.height - h) / 2), Size(step * 0.7f, h), CornerRadius(step / 3),
            )
        }
    }
}

@Composable
fun JobScreen(state: AppState, modifier: Modifier) {
    val job = state.job ?: return
    val context = LocalContext.current
    var openFailed by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        val title = if (job.running) "다운로드 중" else if (job.canceled) "취소됨" else if (job.failed > 0) "일부 실패" else "다운로드 완료"
        TopBar(title, if (job.running) null else ({ AppModel.go(Screen.LIST) }))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(142.dp).shadow(10.dp, CircleShape).background(Look.gradient, CircleShape), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            { job.items.sumOf { it.percent } / 100f / job.items.size }, Modifier.size(126.dp),
                            color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), strokeWidth = 6.dp,
                        )
                        Text("${job.done} / ${job.items.size}곡", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
                Sub("${job.output.label} · ${job.folderName}")
                if (job.running) Sub(job.message.ifEmpty { "변환 중" } + " · 화면을 꺼도 계속 진행됩니다.")
                if (job.failed > 0 && !job.running) Note("${job.failed}곡을 저장하지 못했습니다. 안내를 확인하고 다시 시도하세요.")
                if (openFailed) Note("폴더를 열 앱을 찾지 못했습니다. 내 파일 앱에서 ${job.folderName} 폴더를 확인하세요.")
            }
            items(job.items, key = { it.track.id }) { item ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.number > 0) Text("${item.number}", Modifier.width(34.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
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
            if (job.running) {
                WideOutline("취소", onClick = AppModel::cancel)
            } else {
                if (job.done < job.items.size) WideButton(if (job.canceled) "남은 곡 이어받기" else "실패한 곡 다시 받기", onClick = AppModel::retry)
                WideOutline("폴더 열기") {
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
            FolderRow(state)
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
