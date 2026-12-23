package com.dime.tracker.ui.dime

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.model.DimeColorPalette

/**
 * Picks an emoji: any one from the keyboard, or one of the quick [choices], in [rows] rows that scroll sideways.
 * Used wherever something gets an emoji, so they all look and work the same.
 */
@Composable
fun EmojiPicker(emoji: String, choices: List<String>, onPick: (String) -> Unit, rows: Int = 1) {
    val colors = Dime.colors
    // May be empty while a new one is being typed; [emoji] then stays as it was.
    var field by remember(emoji) { mutableStateOf(emoji) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DimeTextField(
            value = field,
            onValueChange = { raw ->
                if (raw.isEmpty()) field = ""
                else DimeColorPalette.extractNewEmoji(field, raw)?.let {
                    field = it
                    onPick(it)
                }
            },
            label = { Text("Emoji (tap to pick from keyboard)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        // A column at a time, as it scrolls into view: there are about a hundred, and most are never seen.
        val perRow = (choices.size + rows - 1) / rows
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(perRow) { column ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (index in column until choices.size step perRow) {
                        val candidate = choices[index]
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (emoji == candidate) colors.darkBackground else colors.glassTint)
                                .clickable(role = Role.RadioButton) {
                                    field = candidate
                                    onPick(candidate)
                                }
                        ) { Text(candidate, fontSize = 20.sp) }
                    }
                }
            }
        }
    }
}
