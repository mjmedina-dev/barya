package com.dime.tracker.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dime.tracker.ui.theme.BaryaTheme

/** The app's own icon in the theme's colours, as a round launcher draws it: the middle two thirds of its layers, in a circle. */
@Composable
internal fun BaryaIcon(size: Dp, contentDescription: String? = null) {
    val colors = BaryaTheme.colors
    Box(Modifier.size(size).shadow(16.dp, CircleShape).clip(CircleShape), contentAlignment = Alignment.Center) {
        // Laid out at their full size rather than scaled up, so they stay sharp.
        val layers = Modifier.requiredSize(size * 1.5f)
        Image(painterResource(colors.iconBackground), contentDescription, layers)
        Image(painterResource(colors.iconForeground), null, layers)
    }
}
