package com.okson.ytdownloader

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/** 연보라 바탕, 청록~파랑 그라데이션, 남색 버튼. 휴대폰의 다크 모드와 관계없이 같은 색을 쓴다. */
object Look {
    val navy = Color(0xFF3F4A7A)

    /** 흰 글자가 읽히도록 참고 이미지보다 조금 진하게 잡았다. */
    val gradient = Brush.linearGradient(listOf(Color(0xFF009C94), Color(0xFF0A6FC2)), Offset(Float.POSITIVE_INFINITY, 0f), Offset(0f, Float.POSITIVE_INFINITY))
    val disabled = SolidColor(Color(0xFF9A9DB8))
    val background = Brush.verticalGradient(listOf(Color(0xFFFCFBFF), Color(0xFFE6E5FF), Color(0xFFCFCDFB)))

    val colors = lightColorScheme(
        primary = navy, onPrimary = Color.White,
        background = Color(0xFFF6F5FF), surface = Color(0xFFF6F5FF), onSurface = Color(0xFF2B3153),
        onSurfaceVariant = Color(0xFF565C80), surfaceVariant = Color(0xFFE6E5FF),
        surfaceContainerHigh = Color(0xFFFCFBFF),
        secondaryContainer = navy, onSecondaryContainer = Color.White,
        outline = Color(0xFF8489AE), outlineVariant = Color(0xFFC4C5E4), error = Color(0xFFB3203A),
    )

    @Composable
    fun field(): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White.copy(alpha = 0.7f),
        disabledContainerColor = Color.White.copy(alpha = 0.4f), unfocusedBorderColor = colors.outlineVariant,
    )
}
