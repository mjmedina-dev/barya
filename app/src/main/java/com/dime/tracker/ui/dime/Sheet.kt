// Adapted from Dime's Android port (rafsoh/dimeApp, components/Sheet.kt, commit 9eb8de5). GPL-3.0.
package com.dime.tracker.ui.dime

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.dime.tracker.R
import com.dime.tracker.ui.dime.t
import kotlinx.coroutines.launch

/** What iOS 26's glass sheets look like over the dimmed page. */
val DimeColors.sheetBackground: Color get() = primaryText.copy(alpha = 0.07f).compositeOver(if (isDark) primaryBackground else budgetBackground)

/** The dimming behind a sheet, as on iOS. */
val SheetScrim = Color.Black.copy(alpha = 0.12f)

/**
 * An iOS 26 sheet that fits its content: a card with large rounded corners, inset from the screen's edges.
 * [content] gets `dismiss`, which slides the sheet away before calling [onDismiss]. Without [swipeToClose], flicking
 * down only scrolls the content. With [keyboardOver], the keyboard covers the sheet instead of pushing it up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DimeSheet(onDismiss: () -> Unit, swipeToClose: Boolean = true, keyboardOver: Boolean = false, content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } }
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(top = sheetTopGap()),
        sheetState = state,
        sheetGesturesEnabled = swipeToClose,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        scrimColor = SheetScrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
        // The sheet itself is clear, so without this the clock and icons above it would be black on a dark page.
        properties = androidx.compose.material3.ModalBottomSheetProperties(
            isAppearanceLightStatusBars = !Dime.colors.isDark,
            isAppearanceLightNavigationBars = !Dime.colors.isDark
        ),
    ) {
        val shape = RoundedCornerShape(38.dp)
        if (keyboardOver) KeyboardOverSheet()
        // Solid: blurring the whole page behind a sliding sheet made it stutter.
        val surface = Modifier.background(Dime.colors.sheetBackground)
        val insetPadding = if (keyboardOver) {
            Modifier.padding(start = 8.dp, end = 8.dp, bottom = max(8.dp, bottomInset))
        } else {
            // Track the IME frame-by-frame synced with the navigation bar so the sheet glides smoothly with the keyboard.
            Modifier
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
        }
        Box(insetPadding.clip(shape)) {
            GlassWindow {
                Box {
                    Box(Modifier.matchParentSize().glassSource().then(surface))
                    Column { content(dismiss) }
                }
            }
        }
    }
}

/** Where iOS's large sheets stop: 10 points below the status bar, so the page never runs under it. */
@Composable
internal fun sheetTopGap(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 10.dp

/**
 * iOS sheets' header: a close button (a back button with [back]), a centred title (`CategoryEditorTitle`), and an
 * optional trailing button.
 */
@Composable
fun SheetHeader(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, back: Boolean = false, trailing: @Composable () -> Unit = {}) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxWidth().height(44.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (back) GlassIconButton(R.drawable.ic_sf_chevron_left, t("Back"), onClose) else GlassIconButton(R.drawable.ic_sf_xmark, t("Close"), onClose)
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Text(
            title,
            style = appFont(20, FontWeight.SemiBold),
            color = Dime.colors.primaryText,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/**
 * iOS `confirmationSheet`: a title, a message, then Delete over Cancel. A confirmation that isn't [destructive]
 * (an iOS alert's default button) is dark rather than red. [choices] go above the buttons.
 */
@Composable
fun ConfirmationSheet(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructiveTitle: String = t("Delete"),
    destructive: Boolean = true,
    choices: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = Dime.colors
    ConfirmationSheet(title, message, onDismiss) { dismiss ->
        choices()
        if (destructive) CapsuleButton(destructiveTitle, Color.White, Color(0xFFD03027), onConfirm)
        else CapsuleButton(destructiveTitle, colors.lightIcon, colors.darkBackground, onConfirm)
        CapsuleButton(t("Cancel"), colors.primaryText, colors.glassTint, dismiss)
    }
}

/** iOS `ConfirmationSheet` with its own [actions], stacked 12 points apart, and an optional [icon] before the title. */
@Composable
fun ConfirmationSheet(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    @DrawableRes icon: Int? = null,
    actions: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val colors = Dime.colors
    DimeSheet(onDismiss) { dismiss ->
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { heading() }) {
                // A callout-sized symbol.
                if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = colors.primaryText, modifier = Modifier.size(17.dp))
                Text(title, style = appFont(20, FontWeight.SemiBold), color = colors.primaryText)
            }
            Text(message, style = appFont(17), color = colors.subtitleText, modifier = Modifier.padding(top = 6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 24.dp)) { actions(dismiss) }
        }
    }
}

/** A confirmation sheet's 50-point capsule button (iOS `ConfirmationCancelButton` and its siblings). */
@Composable
fun CapsuleButton(title: String, foreground: Color, tint: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .glass(CircleShape, tint)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Text(title, style = appFont(17, FontWeight.SemiBold), color = foreground)
    }
}
