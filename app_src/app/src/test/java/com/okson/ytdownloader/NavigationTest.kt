package com.okson.ytdownloader

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationTest {
    private val job = DownloadJob(emptyList(), "test", Output(), null, "test", emptyList(), false, 1.0)

    @Test fun runningJobRoundTrip() {
        val state = AppState(screen = Screen.JOB, job = job)
        val list = state.copy(screen = state.backScreen())
        assertEquals(Screen.LIST, list.screen)
        assertEquals(Screen.JOB, list.backScreen())
        assertEquals(job.sessionId, job.copy(message = "progress").sessionId)
    }

    @Test fun finishedOrCanceledJobCanReturnHome() {
        for (canceled in listOf(true, false)) {
            val state = AppState(screen = Screen.JOB, job = job.copy(running = false, canceled = canceled))
            assertEquals(Screen.LIST, state.backScreen())
            assertEquals(Screen.HOME, state.copy(screen = Screen.LIST).backScreen())
        }
        assertEquals(Screen.HOME, AppState(screen = Screen.LIST).backScreen())
    }
}
