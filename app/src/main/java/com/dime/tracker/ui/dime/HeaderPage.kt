package com.dime.tracker.ui.dime

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** How far a page's content starts below the top, to clear its [HeaderPage] header. */
val LocalHeaderInset = compositionLocalOf { 0.dp }

/** A page whose [content] scrolls beneath a fixed [header], fading out under it. The content starts [LocalHeaderInset] down. */
@Composable
fun HeaderPage(modifier: Modifier = Modifier, header: @Composable ColumnScope.() -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(116.dp) }
    Box(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalHeaderInset provides headerHeight) { content() }
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
                .headerFade()
                .statusBarsPadding(),
            content = header
        )
    }
}
