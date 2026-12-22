package com.dime.tracker.ui

import android.content.Context
import android.content.res.Configuration
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The smallest screen, in dp, the pages are laid out for. A phone zoomed in further is drawn as if it were this size. */
private const val MIN_SHORT_SIDE = 360
private const val MIN_LONG_SIDE = 640

/** Never shrunk below this, so a tiny split-screen window stays readable; its pages scroll instead. */
private const val MIN_SCALE = 0.75f

/** The largest text the fixed-height rows and buttons hold (the widgets stop here too). */
private const val MAX_FONT_SCALE = 1.15f

/**
 * What to change in [base]'s configuration so the design fits a phone with its display zoom or font size turned up,
 * or null when it already does. Set on the activity rather than in Compose, so sheets and pop-ups get it too.
 */
fun fitScreenOverride(base: Context): Configuration? = fitScreenOverride(base.resources.configuration)

fun fitScreenOverride(config: Configuration): Configuration? {
    val short = min(config.screenWidthDp, config.screenHeightDp)
    val long = max(config.screenWidthDp, config.screenHeightDp)
    if (short <= 0 || config.densityDpi <= 0) return null
    val scale = min(1f, min(short / MIN_SHORT_SIDE.toFloat(), long / MIN_LONG_SIDE.toFloat())).coerceAtLeast(MIN_SCALE)
    if (scale == 1f && config.fontScale <= MAX_FONT_SCALE) return null
    return Configuration().apply {
        fontScale = min(config.fontScale, MAX_FONT_SCALE)
        if (scale < 1f) {
            densityDpi = (config.densityDpi * scale).toInt()
            screenWidthDp = (config.screenWidthDp / scale).roundToInt()
            screenHeightDp = (config.screenHeightDp / scale).roundToInt()
            smallestScreenWidthDp = (config.smallestScreenWidthDp / scale).roundToInt()
        }
    }
}
