package com.okson.ytdownloader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private const val TIME_HELP = "시간을 3:25 또는 1:02:03 형식으로 입력하세요."

@Composable
private fun Field(label: String, value: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, modifier, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard))

@Composable
private fun ErrorText(text: String) {
    if (text.isNotEmpty()) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

/** 편집을 적용하고, 잘못된 입력이면 안내 문구를 돌려준다. */
private fun tryEdit(change: (List<Track>) -> List<Track>): String = try {
    AppModel.edit(change)
    ""
} catch (e: TrackEdit.InvalidEdit) {
    e.message.orEmpty()
}

@Composable
fun RangeDialog(count: Int, onClose: () -> Unit) {
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf(minOf(10, count).toString()) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("범위 선택") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("입력한 번호의 곡만 선택합니다.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("시작 번호", from, Modifier.weight(1f), KeyboardType.Number) { from = it }
                    Field("끝 번호", to, Modifier.weight(1f), KeyboardType.Number) { to = it }
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton({
                error = tryEdit { TrackEdit.select(it, from.toIntOrNull() ?: 0, to.toIntOrNull() ?: 0) }
                if (error.isEmpty()) onClose()
            }) { Text("선택") }
        },
        dismissButton = { TextButton(onClose) { Text("닫기") } },
    )
}

@Composable
fun EditDialog(track: Track, video: Video, number: Int, onClose: () -> Unit) {
    val ranged = video.kind != SourceKind.PLAYLIST
    val startText = TimeText.format(track.start)
    val endText = TimeText.format(track.end)
    var title by remember { mutableStateOf(track.title) }
    var start by remember { mutableStateOf(startText) }
    var end by remember { mutableStateOf(endText) }
    var at by remember { mutableStateOf(TimeText.format((track.start + track.end) / 2)) }
    var error by remember { mutableStateOf("") }
    fun apply(change: (List<Track>) -> List<Track>) {
        error = tryEdit(change)
        if (error.isEmpty()) onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${number}번 곡 수정") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("곡 제목", title, Modifier.fillMaxWidth()) { title = it }
                if (ranged) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("시작", start, Modifier.weight(1f)) { start = it }
                        Field("끝", end, Modifier.weight(1f)) { end = it }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field("나눌 시각", at, Modifier.weight(1f)) { at = it }
                        TextButton({
                            val time = TimeText.parse(at)
                            if (time == null) error = TIME_HELP else apply { TrackEdit.split(it, track.id, time) }
                        }) { Text("둘로 나누기") }
                    }
                    if (number < video.tracks.size) {
                        TextButton({ apply { TrackEdit.merge(it, track.id) } }) { Text("다음 곡과 합치기") }
                    }
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton({
                // 손대지 않은 시간은 소수점 이하를 잃지 않도록 원래 값을 유지한다
                val s = if (start == startText) track.start else TimeText.parse(start)
                val e = if (end == endText) track.end else TimeText.parse(end)
                if (s == null || e == null) error = TIME_HELP
                else apply { TrackEdit.update(it, track.id, title, if (ranged) s else null, if (ranged) e else null, video.duration) }
            }) { Text("저장") }
        },
        dismissButton = { TextButton(onClose) { Text("닫기") } },
    )
}

@Composable
fun CutsDialog(cuts: List<Cut>, duration: Double, onClose: () -> Unit) {
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("제외 구간") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cuts.isEmpty()) Text("등록된 광고 구간이 없습니다. 필요하면 직접 추가하세요.")
                cuts.forEach { cut ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(cut.on, { on -> AppModel.setCuts(cuts.map { if (it === cut) it.copy(on = on) else it }) })
                        Text("${TimeText.format(cut.start)} - ${TimeText.format(cut.end)}  ${cut.label}")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("시작", from, Modifier.weight(1f)) { from = it }
                    Field("끝", to, Modifier.weight(1f)) { to = it }
                }
                ErrorText(error)
                TextButton({
                    val s = TimeText.parse(from)
                    val e = TimeText.parse(to)
                    error = when {
                        s == null || e == null -> TIME_HELP
                        s >= e || s >= duration -> "영상 길이 안에서 시작이 끝보다 앞서게 입력하세요."
                        else -> {
                            AppModel.setCuts(cuts + Cut(s, minOf(e, duration), "직접 지정"))
                            from = ""
                            to = ""
                            ""
                        }
                    }
                }) { Text("구간 추가") }
            }
        },
        confirmButton = { TextButton(onClose) { Text("완료") } },
    )
}
