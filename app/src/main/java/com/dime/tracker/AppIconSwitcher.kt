package com.dime.tracker

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import com.dime.tracker.model.ThemeMode

/**
 * Keeps the launcher icon in the app theme's colour by enabling exactly one launcher alias.
 * Called when the app goes to the background: swapping aliases while the app is in front can make some launchers
 * close it.
 */
object AppIconSwitcher {
    private val aliases = listOf("LauncherDark", "LauncherLight", "LauncherPink", "LauncherCoastal")

    fun apply(context: Context, mode: ThemeMode) {
        // Only swap aliases for explicit themes; SYSTEM keeps the manifest default so day/night
        // transitions don't disable the active launcher alias and drop home-screen shortcuts.
        val wanted = when (mode) {
            ThemeMode.PINK -> "LauncherPink"
            ThemeMode.COASTAL -> "LauncherCoastal"
            ThemeMode.LIGHT -> "LauncherLight"
            ThemeMode.DARK, ThemeMode.SYSTEM -> "LauncherDark"
        }
        val pm = context.packageManager
        // Aliases are declared under the base package, also in the .debug build.
        fun component(name: String) = ComponentName(context.packageName, "com.dime.tracker.$name")
        fun isOn(name: String): Boolean = when (pm.getComponentEnabledSetting(component(name))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> name == "LauncherDark" // the manifest default
        }
        val toDisable = aliases.filter { it != wanted && isOn(it) }
        if (isOn(wanted) && toDisable.isEmpty()) return
        runCatching {
            // Turn the new one on before the old ones off, so there is never a moment with no launcher entry.
            if (!isOn(wanted)) {
                pm.setComponentEnabledSetting(component(wanted), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            }
            toDisable.forEach {
                pm.setComponentEnabledSetting(component(it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }.onFailure { android.util.Log.w("AppIconSwitcher", "switch failed", it) }
    }
}
