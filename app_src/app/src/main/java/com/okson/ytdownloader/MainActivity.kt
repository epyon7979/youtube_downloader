package com.okson.ytdownloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    // 거부해도 작업은 진행되고 알림만 보이지 않는다
    private val askNotification = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        AppModel.start(this)
        if (savedInstanceState == null) receive(intent)
        setContent {
            MaterialTheme(colorScheme = Look.colors) {
                CompositionLocalProvider(LocalContentColor provides Look.colors.onSurface) {
                    val state by AppModel.state.collectAsState()
                    LaunchedEffect(state.job?.running) { if (state.job?.running == true) requestNotification() }
                    BackHandler(state.screen != Screen.HOME) {
                        AppModel.go(state.backScreen())
                    }
                    Box(Modifier.fillMaxSize().background(Look.colors.background)) {
                        val modifier = Modifier.safeDrawingPadding()
                        when (state.screen) {
                            Screen.HOME -> HomeScreen(state, modifier)
                            Screen.LIST, Screen.JOB -> DownloadScreens(state, modifier)
                            Screen.SETTINGS -> SettingsScreen(state, modifier)
                            Screen.MUSIC -> MusicScreen(modifier)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onStart() {
        super.onStart()
        AppModel.visible = true
    }

    override fun onStop() {
        AppModel.visible = false
        super.onStop()
    }

    private fun receive(intent: Intent?) {
        if (intent?.action == PlaybackService.ACTION_OPEN_PLAYER) {
            val state = AppModel.state.value
            if (!state.analyzing && state.screen !in listOf(Screen.JOB, Screen.LIST)) {
                AppModel.go(Screen.MUSIC)
            }
            return
        }
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val message = AppModel.receive(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())
        if (message.isNotEmpty()) Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun requestNotification() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) askNotification.launch(permission)
    }
}
