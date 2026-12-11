package com.wangzan101.mika.deepwork

import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class DeepWorkLiveState(
    val phase: DeepWorkPhase = DeepWorkPhase.Idle,
    val presetLabel: String = "Pomodoro 25/5",
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val totalSeconds: Int = 25 * 60,
    val remainingSeconds: Int = 25 * 60,
    val running: Boolean = false,
) {
    val progress: Float
        get() = if (totalSeconds <= 0) 0f else ((totalSeconds - remainingSeconds).toFloat() / totalSeconds).coerceIn(0f, 1f)
}

/**
 * Pomodoro & Deep Work Mode: countdown session timer, automatic Do-Not-Disturb activation,
 * social-app notification suppression during active Focus blocks, and persisted completion logs.
 */
class DeepWorkManager(private val app: MikaApp) {
    val store = DeepWorkStore(File(app.filesDir, "deepwork"))
    val settings: StateFlow<DeepWorkPersistedState> = store.state

    private val _live = MutableStateFlow(
        DeepWorkLiveState(
            focusMinutes = store.current().customFocusMinutes,
            breakMinutes = store.current().customBreakMinutes,
            totalSeconds = store.current().customFocusMinutes * 60,
            remainingSeconds = store.current().customFocusMinutes * 60,
        ),
    )
    val live: StateFlow<DeepWorkLiveState> = _live.asStateFlow()

    private var timerJob: Job? = null

    fun selectPreset(preset: DeepWorkPreset) {
        stopTimer()
        store.update { it.copy(customFocusMinutes = preset.focusMinutes, customBreakMinutes = preset.breakMinutes) }
        _live.value = DeepWorkLiveState(
            phase = DeepWorkPhase.Idle,
            presetLabel = preset.label,
            focusMinutes = preset.focusMinutes,
            breakMinutes = preset.breakMinutes,
            totalSeconds = preset.focusMinutes * 60,
            remainingSeconds = preset.focusMinutes * 60,
            running = false,
        )
    }

    fun setCustomMinutes(focusMin: Int, breakMin: Int) {
        val f = focusMin.coerceIn(1, 180)
        val b = breakMin.coerceIn(1, 60)
        stopTimer()
        store.update { it.copy(customFocusMinutes = f, customBreakMinutes = b) }
        _live.value = DeepWorkLiveState(
            phase = DeepWorkPhase.Idle,
            presetLabel = "Custom $f/$b",
            focusMinutes = f,
            breakMinutes = b,
            totalSeconds = f * 60,
            remainingSeconds = f * 60,
            running = false,
        )
    }

    fun startOrResume() {
        val cur = _live.value
        val nextPhase = if (cur.phase == DeepWorkPhase.Idle) DeepWorkPhase.Focus else cur.phase
        val secs = if (cur.remainingSeconds <= 0) cur.focusMinutes * 60 else cur.remainingSeconds
        val total = if (cur.phase == DeepWorkPhase.Idle) cur.focusMinutes * 60 else cur.totalSeconds.coerceAtLeast(1)
        _live.value = cur.copy(phase = nextPhase, totalSeconds = total, remainingSeconds = secs, running = true)
        applyFocusDnd(enable = nextPhase == DeepWorkPhase.Focus)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshFocusHabitWidgets(app)
        launchTicker()
    }

    fun pause() {
        timerJob?.cancel()
        timerJob = null
        _live.value = _live.value.copy(running = false)
        applyFocusDnd(enable = false)
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshFocusHabitWidgets(app)
    }

    fun reset() {
        stopTimer()
        applyFocusDnd(enable = false)
        val cur = _live.value
        _live.value = cur.copy(
            phase = DeepWorkPhase.Idle,
            totalSeconds = cur.focusMinutes * 60,
            remainingSeconds = cur.focusMinutes * 60,
            running = false,
        )
        com.wangzan101.mika.widget.WidgetThemeHelper.refreshFocusHabitWidgets(app)
    }

    fun toggleQuickFocus(): Boolean {
        return if (_live.value.running) {
            pause()
            false
        } else {
            startOrResume()
            true
        }
    }

    fun shouldSuppressNotification(packageName: String): Boolean {
        val lv = _live.value
        val st = store.current()
        return DeepWorkStore.isSocialPackageBlocked(
            phase = lv.phase,
            running = lv.running,
            shieldEnabled = st.socialShield,
            blockedPackages = st.blockedPackages,
            packageName = packageName,
        )
    }

    fun setAutoDnd(enabled: Boolean) = store.update { it.copy(autoDnd = enabled) }

    fun setSocialShield(enabled: Boolean) = store.update { it.copy(socialShield = enabled) }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun applyFocusDnd(enable: Boolean) {
        if (!store.current().autoDnd) return
        if (app.deviceControl.hasDndPermission()) {
            app.deviceControl.setDnd(enable)
        }
    }

    private fun launchTicker() {
        timerJob?.cancel()
        timerJob = app.appScope.launch {
            while (_live.value.running) {
                delay(1_000L)
                val cur = _live.value
                if (!cur.running) break
                val next = cur.remainingSeconds - 1
                if (next > 0) {
                    _live.value = cur.copy(remainingSeconds = next)
                } else {
                    onPhaseFinished(cur)
                }
            }
        }
    }

    private fun onPhaseFinished(cur: DeepWorkLiveState) {
        if (cur.phase == DeepWorkPhase.Focus) {
            val dndOn = store.current().autoDnd
            if (dndOn) applyFocusDnd(false)
            val entry = DeepWorkSessionLog(
                id = "dw_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                label = cur.presetLabel,
                focusMinutes = cur.focusMinutes,
                completedAtMs = System.currentTimeMillis(),
                dndUsed = dndOn,
            )
            store.update { it.copy(sessions = (listOf(entry) + it.sessions).take(40)) }
            val breakSecs = cur.breakMinutes * 60
            _live.value = cur.copy(
                phase = DeepWorkPhase.Break,
                totalSeconds = breakSecs,
                remainingSeconds = breakSecs,
                running = true,
            )
            com.wangzan101.mika.widget.WidgetThemeHelper.refreshFocusHabitWidgets(app)
        } else {
            stopTimer()
            _live.value = cur.copy(
                phase = DeepWorkPhase.Idle,
                totalSeconds = cur.focusMinutes * 60,
                remainingSeconds = cur.focusMinutes * 60,
                running = false,
            )
            com.wangzan101.mika.widget.WidgetThemeHelper.refreshFocusHabitWidgets(app)
        }
    }
}
