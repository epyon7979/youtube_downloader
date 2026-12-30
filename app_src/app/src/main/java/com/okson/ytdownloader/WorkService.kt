package com.okson.ytdownloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 화면을 끄거나 다른 앱으로 넘어가도 작업이 이어지도록 유지하고 진행률을 알림으로 보여준다. */
class WorkService : Service() {
    private data class Progress(val working: Boolean, val title: String, val text: String, val percent: Int?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private var lastStart = 0
    private lateinit var wakeLock: PowerManager.WakeLock
    private val manager get() = getSystemService(NotificationManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "다운로드 진행", NotificationManager.IMPORTANCE_LOW))
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytdownloader:work")
        wakeLock.setReferenceCounted(false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        if (intent?.action == ACTION_CANCEL) {
            AppModel.cancel()
            if (watcher == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        startForeground(ONGOING, ongoing(progress(AppModel.state.value)), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        wakeLock.acquire(MAX_WORK_MS)
        if (watcher == null) watcher = scope.launch { watch() }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        AppModel.state.map(::progress).distinctUntilChanged().conflate().collect { now ->
            if (now.working) {
                manager.notify(ONGOING, ongoing(now))
                delay(NOTIFY_INTERVAL_MS)
            } else {
                finish()
            }
        }
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (wakeLock.isHeld) wakeLock.release()
        if (!AppModel.visible) manager.notify(RESULT, result(AppModel.state.value))
        watcher?.cancel()
        watcher = null
        stopSelf(lastStart)
    }

    /** 시스템이 정한 백그라운드 작업 시간(하루 6시간)을 넘기면 불린다. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "백그라운드 작업 시간 초과")
        AppModel.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        if (wakeLock.isHeld) wakeLock.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun progress(s: AppState): Progress {
        val job = s.job
        return if (s.analyzing) Progress(true, "영상 분석 중", s.message, s.percent?.toInt())
        else if (job?.running == true) Progress(
            true, "${job.done} / ${job.items.size}곡", job.message.ifEmpty { "변환 중" }, job.items.sumOf { it.percent } / job.items.size,
        )
        else Progress(false, "", "", null)
    }

    private fun base(title: String, text: String) = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_download).setContentTitle(title).setContentText(text)
        .setContentIntent(
            PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE),
        )

    private fun ongoing(p: Progress): Notification {
        val cancel = PendingIntent.getService(this, 1, Intent(this, WorkService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return base(p.title, p.text).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, p.percent ?: 0, p.percent == null)
            .addAction(Notification.Action.Builder(null, "취소", cancel).build())
            .build()
    }

    private fun result(s: AppState): Notification {
        val job = s.job
        val (title, text) = when {
            job == null && s.error.isNotEmpty() -> "분석하지 못했습니다" to s.error
            job == null -> "분석 완료" to "곡 목록을 확인하세요."
            job.canceled -> "취소됨" to "${job.done} / ${job.items.size}곡 저장"
            job.failed > 0 -> "일부 실패" to "${job.failed}곡을 저장하지 못했습니다."
            else -> "다운로드 완료" to "${job.done}곡을 ${job.folderName}에 저장했습니다."
        }
        return base(title, text).setAutoCancel(true).build()
    }

    companion object {
        private const val TAG = "WorkService"
        private const val CHANNEL = "work"
        private const val ACTION_CANCEL = "com.okson.ytdownloader.CANCEL"
        private const val ONGOING = 1
        private const val RESULT = 2
        private const val NOTIFY_INTERVAL_MS = 700L
        private const val MAX_WORK_MS = 6 * 60 * 60 * 1000L

        fun start(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(RESULT)
            try {
                context.startForegroundService(Intent(context, WorkService::class.java))
            } catch (e: IllegalStateException) {
                // 앱이 화면에 없을 때 시작하면 거부될 수 있다. 작업 자체는 계속한다.
                Log.w(TAG, "백그라운드 유지 시작 실패", e)
            }
        }
    }
}
