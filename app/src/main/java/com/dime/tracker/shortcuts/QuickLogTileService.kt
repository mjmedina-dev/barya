package com.dime.tracker.shortcuts

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.dime.tracker.MainActivity
import com.dime.tracker.model.LaunchShortcutAction
import com.dime.tracker.reminders.BaryaReminderScheduler

/** Quick Settings tile: one tap opens the Add Expense sheet (after the PIN, if set). */
class QuickLogTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        unlockAndRun {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    BaryaReminderScheduler.buildActivityPendingIntent(this, LaunchShortcutAction.ADD_EXPENSE, 5301)
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(
                    Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(LaunchShortcutAction.EXTRA_KEY, LaunchShortcutAction.ADD_EXPENSE.name)
                    }
                )
            }
        }
    }
}
