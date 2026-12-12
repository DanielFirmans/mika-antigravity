package com.wangzan101.mika.toolkit

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.general.QuickControlPort
import com.wangzan101.mika.core.general.QuickControlResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Sub-second native Android device control without slow Accessibility navigation:
 * Flashlight/Torch, DND toggle, Media/Ring/Alarm volume sliders, media transport playback, & quick panels.
 */
class DeviceControlManager(private val app: MikaApp) {
    private val _torchOn = MutableStateFlow(false)
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private fun findTorchCameraId(): String? = runCatching {
        val cm = app.getSystemService(CameraManager::class.java) ?: return@runCatching null
        cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    fun setTorch(enabled: Boolean): QuickControlResult {
        val cm = app.getSystemService(CameraManager::class.java)
            ?: return QuickControlResult(false, "CameraManager unavailable")
        val id = findTorchCameraId()
            ?: return QuickControlResult(false, "No camera flash hardware found")
        return runCatching {
            cm.setTorchMode(id, enabled)
            _torchOn.value = enabled
            QuickControlResult(true, if (enabled) "Flashlight ON" else "Flashlight OFF")
        }.getOrElse { e ->
            QuickControlResult(false, e.message ?: "Failed to toggle flashlight")
        }
    }

    fun isDndEnabled(): Boolean = runCatching {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return@runCatching false
        nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }.getOrDefault(false)

    fun hasDndPermission(): Boolean = runCatching {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return@runCatching false
        nm.isNotificationPolicyAccessGranted
    }.getOrDefault(false)

    fun openDndPermissionSettings() {
        runCatching {
            app.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun setDnd(enabled: Boolean): QuickControlResult {
        val nm = app.getSystemService(NotificationManager::class.java)
            ?: return QuickControlResult(false, "NotificationManager unavailable")
        if (!nm.isNotificationPolicyAccessGranted) {
            return QuickControlResult(false, "Needs Notification Policy (DND) permission")
        }
        return runCatching {
            nm.setInterruptionFilter(
                if (enabled) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
            QuickControlResult(true, if (enabled) "Do Not Disturb ON" else "Do Not Disturb OFF")
        }.getOrElse { e ->
            QuickControlResult(false, e.message ?: "Failed to set DND")
        }
    }

    fun getVolumePercent(stream: String): Int = runCatching {
        val am = app.getSystemService(AudioManager::class.java) ?: return@runCatching 50
        val streamType = streamOf(stream)
        val cur = am.getStreamVolume(streamType)
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        ((cur.toFloat() / max) * 100f).roundToInt().coerceIn(0, 100)
    }.getOrDefault(50)

    fun setVolumePercent(stream: String, percent: Int): QuickControlResult {
        val am = app.getSystemService(AudioManager::class.java)
            ?: return QuickControlResult(false, "AudioManager unavailable")
        val clamped = percent.coerceIn(0, 100)
        val streamType = streamOf(stream)
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val target = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
        return runCatching {
            am.setStreamVolume(streamType, target, 0)
            QuickControlResult(true, "$stream volume set to $clamped%")
        }.getOrElse { e ->
            QuickControlResult(false, e.message ?: "Volume change blocked (check DND permission)")
        }
    }

    fun mediaAction(action: String): QuickControlResult {
        val am = app.getSystemService(AudioManager::class.java)
            ?: return QuickControlResult(false, "AudioManager unavailable")
        val keyCode = when (action.lowercase(Locale.ROOT)) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            QuickControlResult(true, "Media $action dispatched")
        }.getOrElse { e ->
            QuickControlResult(false, e.message ?: "Media dispatch failed")
        }
    }

    fun openConnectivityPanel(context: Context) {
        val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIFI_SETTINGS
        runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openDisplaySettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun hasWriteSettingsPermission(): Boolean = runCatching { Settings.System.canWrite(app) }.getOrDefault(false)

    fun openWriteSettingsSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
        }
    }

    fun getBrightnessPercent(): Int = runCatching {
        val raw = Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        ((raw.toFloat() / 255f) * 100f).roundToInt().coerceIn(1, 100)
    }.getOrDefault(50)

    fun setBrightnessPercent(percent: Int): QuickControlResult {
        if (!hasWriteSettingsPermission()) {
            return QuickControlResult(false, "Needs Modify System Settings permission")
        }
        val clamped = percent.coerceIn(1, 100)
        val raw = ((clamped / 100f) * 255f).roundToInt().coerceIn(1, 255)
        return runCatching {
            Settings.System.putInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS, raw)
            QuickControlResult(true, "Screen brightness set to $clamped%")
        }.getOrElse { e ->
            QuickControlResult(false, e.message ?: "Failed to set brightness")
        }
    }

    fun status(): QuickControlResult = QuickControlResult(
        true,
        "Torch=${_torchOn.value} | DND=${isDndEnabled()} | Brightness=${getBrightnessPercent()}% | MediaVol=${getVolumePercent("media")}% | RingVol=${getVolumePercent("ring")}%",
    )

    private fun streamOf(stream: String): Int = when (stream.lowercase(Locale.ROOT)) {
        "ring" -> AudioManager.STREAM_RING
        "alarm" -> AudioManager.STREAM_ALARM
        else -> AudioManager.STREAM_MUSIC
    }
}

class AppQuickControlPort(private val manager: DeviceControlManager) : QuickControlPort {
    override suspend fun setTorch(enabled: Boolean) = manager.setTorch(enabled)
    override suspend fun setDnd(enabled: Boolean) = manager.setDnd(enabled)
    override suspend fun setVolumePercent(stream: String, percent: Int) = manager.setVolumePercent(stream, percent)
    override suspend fun setBrightnessPercent(percent: Int) = manager.setBrightnessPercent(percent)
    override suspend fun mediaAction(action: String) = manager.mediaAction(action)
    override suspend fun status() = manager.status()
}
