// Adapted from Dime's Android port (rafsoh/dimeApp, components/DayHeader.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** iOS `ListView`'s day header (and `FutureListView`'s "UPCOMING"): a title, a total and a rule under them. */
@Composable
fun DayHeader(title: String, total: String, modifier: Modifier = Modifier) {
    val colors = Dime.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier.padding(top = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val style = appFont(15, FontWeight.SemiBold)
            Text(title, style = style, color = colors.subtitleText, maxLines = 1, modifier = Modifier.weight(1f))
            Text(total, style = style, color = colors.subtitleText, maxLines = 1)
        }
        // A 1.3-point rule at the top of the 10 points a SwiftUI shape takes up here.
        Box(Modifier.fillMaxWidth().height(10.dp)) {
            Box(Modifier.fillMaxWidth().height(1.3.dp).background(colors.outline))
        }
    }
}
