package com.wangzan101.mika.reminders.ui

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.ClockFormat
import com.wangzan101.mika.i18n.uiLocale
import com.wangzan101.mika.reminders.ReminderNotifier
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.time.LocalTime

/**
 * Full-screen lock-screen alarm overlay ("Mode Bandel") with looping alarm ringtone and vibration
 * until the user explicitly completes/dismisses or snoozes.
 */
class ReminderAlarmActivity : ComponentActivity() {
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        startAlarmFeedback()

        val reminderId = intent.getStringExtra(EXTRA_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { getString(R.string.reminders_title) }
        val note = intent.getStringExtra(EXTRA_NOTE).orEmpty()

        setContent {
            MikaTheme {
                BackHandler(enabled = true) {
                    // Persistent alarm mode requires Dismiss or Snooze rather than accidental back press.
                }
                AlarmScreenContent(
                    title = title,
                    note = note,
                    onDone = {
                        stopAlarmFeedback()
                        val app = applicationContext as? MikaApp
                        if (reminderId.isNotBlank() && reminderId != TEST_ALARM_ID) {
                            app?.reminders?.markCompleted(reminderId)
                        } else {
                            ReminderNotifier.cancel(this, reminderId)
                        }
                        finish()
                    },
                    onSnooze = {
                        stopAlarmFeedback()
                        val app = applicationContext as? MikaApp
                        if (reminderId.isNotBlank() && reminderId != TEST_ALARM_ID) {
                            app?.reminders?.snooze(reminderId, 10)
                        } else {
                            ReminderNotifier.cancel(this, reminderId)
                        }
                        finish()
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        stopAlarmFeedback()
        super.onDestroy()
    }

    private fun startAlarmFeedback() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(this@ReminderAlarmActivity, uri)
                    isLooping = true
                    prepare()
                    start()
                }
            }
        }
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }
            vibrator = vib
            val pattern = longArrayOf(0L, 650L, 450L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(pattern, 0)
            }
        }
    }

    private fun stopAlarmFeedback() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching {
            vibrator?.cancel()
        }
        vibrator = null
    }

    companion object {
        private const val EXTRA_ID = "reminder_id"
        private const val EXTRA_TITLE = "reminder_title"
        private const val EXTRA_NOTE = "reminder_note"
        private const val TEST_ALARM_ID = "test-preview-alarm"

        fun intent(context: Context, id: String, title: String, note: String): Intent =
            Intent(context, ReminderAlarmActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_ID, id)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_NOTE, note)
            }
    }
}

@Composable
private fun AlarmScreenContent(
    title: String,
    note: String,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
) {
    val c = MikaTheme.colors
    val reduceMotion = MikaTheme.reduceMotion
    val use24h = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    val clockText = ClockFormat.formatTime(LocalTime.now(), use24h, uiLocale())

    val pulseScale = if (reduceMotion) 1f else {
        val transition = rememberInfiniteTransition(label = "alarm_pulse")
        val anim by transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "alarm_scale",
        )
        anim
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 24.dp, vertical = 28.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(100))
                        .background(c.accentSoft)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        stringResource(R.string.reminders_alarm_badge),
                        style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                        color = c.accent,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    clockText,
                    style = MikaType.Title.copy(fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.SemiBold),
                    color = c.ink,
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(136.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(c.accentSoft)
                            .border(1.5.dp, c.accent.copy(alpha = 0.45f), CircleShape),
                    )
                    Box(
                        Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(c.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Alarm, null, Modifier.size(40.dp), tint = c.onAccent)
                    }
                }
                Spacer(Modifier.height(28.dp))
                Text(
                    title,
                    style = MikaType.Title.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
                    color = c.ink,
                    textAlign = TextAlign.Center,
                )
                if (note.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        note,
                        style = MikaType.Body,
                        color = c.ink2,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                ) {
                    Text(stringResource(R.string.reminders_action_done), style = MikaType.BodyStrong)
                }
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(stringResource(R.string.reminders_action_snooze), style = MikaType.BodyStrong, color = c.ink)
                }
            }
        }
    }
}
