package com.okson.ytdownloader

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Look {
    val colors = lightColorScheme(
        primary = Color(0xFF155BCC), onPrimary = Color.White,
        background = Color(0xFFFFFFFF), surface = Color(0xFFFFFFFF), onSurface = Color(0xFF19212C),
        onSurfaceVariant = Color(0xFF576272), surfaceVariant = Color(0xFFF3F5F8),
        surfaceContainerHigh = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEAF1FF), onSecondaryContainer = Color(0xFF144FAE),
        outline = Color(0xFF798493), outlineVariant = Color(0xFFDBE0E7), error = Color(0xFFB3203A),
    )

    @Composable
    fun field(): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
        disabledContainerColor = Color.White.copy(alpha = 0.4f), unfocusedBorderColor = colors.outlineVariant,
    )
}
