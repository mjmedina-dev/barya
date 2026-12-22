// Adapted from Dime's Android port (rafsoh/dimeApp, components/EmptyStateView.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** iOS `EmptyStateView`: a large symbol over a short message, centred in the space it's given. */
@Composable
fun EmptyStateView(@DrawableRes icon: Int, title: String, modifier: Modifier = Modifier) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxSize()) {
        // A phone on its side has little room between the buttons and the tab bar: a smaller symbol keeps the message whole.
        val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 12.dp),
            // As iOS: the text is up to 280 wide, inside the padding.
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = if (short) 0.dp else 24.dp)
                .widthIn(max = 280.dp),
        ) {
            // A 40-point symbol.
            Icon(painterResource(icon), contentDescription = null, tint = Dime.colors.subtitleText, modifier = Modifier.size(if (short) 32.dp else 46.dp))
            Text(title, style = appFont(20, FontWeight.Medium), color = Dime.colors.subtitleText, textAlign = TextAlign.Center)
        }
    }
}
