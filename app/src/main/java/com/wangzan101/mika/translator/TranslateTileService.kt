package com.wangzan101.mika.translator

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.MainActivity

/** Control Center / Quick Settings tile that launches Live Screen Translation in 1 tap. */
class TranslateTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            val app = applicationContext as? MikaApp
            val visible = app?.translator?.session?.value?.overlayVisible == true
            val mode = app?.translator?.config?.value?.engineMode
            tile.label = getString(R.string.qs_translate_tile_label)
            tile.state = if (visible) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = getString(
                    when (mode) {
                        TranslateEngineMode.MlKitOffline -> R.string.translate_mode_mlkit_short
                        TranslateEngineMode.LocalAi -> R.string.translate_mode_local_short
                        else -> R.string.translate_mode_cloud_short
                    }
                )
            }
            tile.updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_TRANSLATE, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(
                this,
                4220,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
