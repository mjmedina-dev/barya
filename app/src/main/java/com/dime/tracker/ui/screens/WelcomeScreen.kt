// First launch: what Barya does, in pictures to play with, then the theme, the accounts, the categories and the last
// touches. One page after another, as in Receiptify (ui/WelcomeScreen.kt).
package com.dime.tracker.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.Budget
import com.dime.tracker.model.Category
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.TransactionType
import com.dime.tracker.reminders.BaryaReminderScheduler
import com.dime.tracker.ui.components.dimePressableScale
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeSwitch
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.DimeTextField
import com.dime.tracker.ui.dime.GlassIconButton
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import com.dime.tracker.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Whether to show the welcome flow: until it's finished, and only on an app with nothing in it yet. */
object WelcomeGate {
    private const val PREFS = "barya_welcome"
    private const val KEY = "shown"
    private const val STEP = "step"
    private const val ACCOUNTS = "accounts"
    private const val SAVED_IDS = "saved_account_ids"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Setup is finished, by far the usual case: known at once, without opening the database. */
    fun isDone(context: Context) = prefs(context).getBoolean(KEY, false)

    fun isFirstLaunch(context: Context): Boolean {
        if (prefs(context).getBoolean(KEY, false)) return false
        // Someone updating from an older Barya already has data: no welcome for them.
        val db = DimeDatabase.get(context)
        val empty = runCatching { db.getAllTransactions().isEmpty() && db.getAllBudgets().isEmpty() }.getOrDefault(false)
        if (!empty) finish(context)
        return empty
    }

    fun finish(context: Context) = prefs(context).edit().putBoolean(KEY, true).remove(STEP).remove(ACCOUNTS).remove(SAVED_IDS).apply()

    /** The page setup was left on, so closing the app partway goes on from there instead of skipping the rest. */
    internal fun step(context: Context): WelcomeStep =
        WelcomeStep.entries.firstOrNull { it.name == prefs(context).getString(STEP, null) } ?: WelcomeStep.WELCOME

    internal fun saveStep(context: Context, step: WelcomeStep) = prefs(context).edit().putString(STEP, step.name).apply()

    /** The accounts entered so far, kept until setup is finished, so closing the app doesn't lose them. */
    internal fun draftAccounts(context: Context): List<com.dime.tracker.data.Account> = runCatching {
        val saved = org.json.JSONArray(prefs(context).getString(ACCOUNTS, null) ?: "[]")
        (0 until saved.length()).mapNotNull { com.dime.tracker.data.AccountsAndGoalsJson.account(saved.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    /** Accounts an earlier version had already saved partway through setup: they're replaced when it's finished. */
    internal fun savedAccountIds(context: Context): List<Long> =
        prefs(context).getString(SAVED_IDS, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    internal fun saveDraftAccounts(context: Context, accounts: List<com.dime.tracker.data.Account>) {
        val json = org.json.JSONArray().apply { accounts.forEach { put(com.dime.tracker.data.AccountsAndGoalsJson.toJson(it)) } }
        prefs(context).edit().putString(ACCOUNTS, json.toString()).apply()
    }
}

/** The pages, in order. The first four are pictures with [title] and [body] under them; the rest have their own. */
internal enum class WelcomeStep(val title: String = "", val body: String = "") {
    WELCOME("Welcome to Barya", "Know your money, down to the last coin."),
    LOG("Log It in Seconds", "Record what you spend and earn in a few taps, and see today's total as you go."),
    INSIGHTS("See Where It Goes", "Insights break down your spending by day, category and more."),
    BUDGET("Stay Within Budget", "Set limits and always know what's left. Track your debts and savings goals, too."),
    THEME, ACCOUNTS, CATEGORIES, FINISH
}

/** The first launch. Accounts are saved once, on Get Started; everything else as it's changed. */
@Composable
fun WelcomeScreen(
    settings: AppSettings,
    biometricAvailable: Boolean,
    onConfirmBiometric: (onSuccess: () -> Unit) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSaveBudget: (Budget, List<com.dime.tracker.data.Account>, replacing: List<Long>, onSaved: (List<Long>) -> Unit) -> Unit,
    categories: List<Category>,
    onAddCategory: (Category) -> Unit,
    onUpdateCategory: (Category) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val colors = BaryaTheme.colors
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val steps = WelcomeStep.entries
    val pager = rememberPagerState(initialPage = remember { WelcomeGate.step(context).ordinal }) { steps.size }
    val accounts = remember { mutableStateListOf<com.dime.tracker.data.Account>().apply { addAll(WelcomeGate.draftAccounts(context)) } }
    var introPlayed by rememberSaveable { mutableStateOf(pager.currentPage > 0) }
    var finished by remember { mutableStateOf(false) }
    LaunchedEffect(pager.settledPage) { WelcomeGate.saveStep(context, steps[pager.settledPage]) }

    fun go(page: Int) {
        val to = page.coerceIn(steps.indices)
        scope.launch { if (still) pager.scrollToPage(to) else pager.animateScrollToPage(to, animationSpec = tween(260, easing = FastOutSlowInEasing)) }
    }
    fun finish() {
        // The page may stay for a moment: a second tap mustn't save the accounts twice.
        if (finished) return
        finished = true
        val replacing = WelcomeGate.savedAccountIds(context)
        if (accounts.isNotEmpty() || replacing.isNotEmpty()) onSaveBudget(Budget(categoryId = null, limitAmount = 0.0), accounts.toList(), replacing) {}
        onFinish()
    }
    // From where the pages are heading, so quick taps each count.
    fun next() = go(pager.targetPage + 1)
    fun back() = go(pager.targetPage - 1)
    val started by remember { derivedStateOf { pager.currentPage > 0 } }
    BackHandler(enabled = started) { back() }

    // Pages built while they slide in are what makes sliding stutter. So the next one is always ready, and the rest are
    // built one at a time whenever nothing is moving.
    var ready by remember { mutableIntStateOf(1) }
    LaunchedEffect(introPlayed) {
        if (!introPlayed && !still) return@LaunchedEffect
        delay(450)
        while (ready < steps.lastIndex) {
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            delay(120)
            if (!pager.isScrollInProgress) ready++
        }
    }

    // Everything but the coin appears as it glides into place.
    val rest = animateFloatAsState(if (introPlayed || still) 1f else 0f, tween(180), label = "rest")
    val faded = Modifier.graphicsLayer { alpha = rest.value }
    val step by remember { derivedStateOf { steps[pager.currentPage] } }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().background(colors.primaryBackground).pointerInput(Unit) { detectTapGestures { } }.windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Box(faded.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
            androidx.compose.animation.AnimatedVisibility(started, enter = fadeIn(tween(120)), exit = fadeOut(tween(120)), modifier = Modifier.align(Alignment.CenterStart)) {
                GlassIconButton(R.drawable.ic_sf_chevron_left, "Back", onClick = { back() })
            }
            // Past the pictures, to the first thing there is to choose.
            androidx.compose.animation.AnimatedVisibility(step < WelcomeStep.THEME, enter = fadeIn(tween(120)), exit = fadeOut(tween(120)), modifier = Modifier.align(Alignment.CenterEnd)) {
                Box(Modifier.height(48.dp).clip(CircleShape).clickable(role = Role.Button) { go(WelcomeStep.THEME.ordinal) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text("Skip", style = appFont(17, FontWeight.SemiBold), color = colors.subtitleText)
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = ready, key = { it }) { page ->
            // Each picture plays as soon as its page is halfway in, not once it has come to rest.
            val here by remember { derivedStateOf { pager.currentPage == page } }
            when (val shown = steps[page]) {
                WelcomeStep.THEME -> ThemePage(settings.themeMode) { mode -> onUpdateSettings { it.copy(themeMode = mode) } }
                WelcomeStep.ACCOUNTS -> AccountsPage(accounts, settings.currency)
                WelcomeStep.CATEGORIES -> CategoriesPage(categories, onAddCategory, onUpdateCategory, onDeleteCategory)
                WelcomeStep.FINISH -> FinishPage(settings, biometricAvailable, onConfirmBiometric, onUpdateSettings)
                else -> PicturePage(
                    shown,
                    // The picture trails the words a little as the page turns.
                    Modifier.graphicsLayer { if (!still) translationX = ((page - pager.currentPage) - pager.currentPageOffsetFraction) * size.width * 0.25f },
                    faded,
                ) {
                    when (shown) {
                        WelcomeStep.LOG -> LoggingPicture(here, settings.currency)
                        WelcomeStep.INSIGHTS -> InsightsPicture(here, settings.currency)
                        WelcomeStep.BUDGET -> BudgetPicture(here, settings.currency)
                        else -> CoinPicture(intro = !introPlayed && !still) { introPlayed = true }
                    }
                }
            }
        }
        PageDots(pager, steps.size, faded.padding(vertical = if (shortScreen()) 8.dp else 18.dp))
        ThemedButton(
            when {
                step == WelcomeStep.FINISH -> "Get Started"
                // With no account yet the user can go on and add them later in Budgets.
                step == WelcomeStep.ACCOUNTS && accounts.isEmpty() -> "Set Up Later"
                else -> "Continue"
            },
            faded.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 24.dp),
        ) { if (step == WelcomeStep.FINISH) finish() else next() }
        Spacer(Modifier.height(16.dp))
    }
}

/** Where the user is. Drawn from the pager's own position, so the long dot follows the finger and nothing is laid out again. */
@Composable
private fun PageDots(pager: PagerState, count: Int, modifier: Modifier) {
    val color = BaryaTheme.colors.primaryText
    val dot = 8.dp
    val long = 14.dp
    Canvas(modifier.size(width = dot * count + dot * (count - 1) + long, height = dot).semantics { contentDescription = "Page ${pager.currentPage + 1} of $count" }) {
        val at = pager.currentPage + pager.currentPageOffsetFraction
        var x = 0f
        repeat(count) { i ->
            val on = (1f - abs(at - i)).coerceIn(0f, 1f)
            val width = dot.toPx() + long.toPx() * on
            drawRoundRect(color.copy(alpha = 0.2f + 0.8f * on), Offset(x, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            x += width + dot.toPx()
        }
    }
}

/** A picture over its title and a line or two; beside them on a phone on its side. */
@Composable
private fun PicturePage(step: WelcomeStep, pictureModifier: Modifier, wordsModifier: Modifier, picture: @Composable BoxScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val colors = BaryaTheme.colors
    @Composable
    fun Words(modifier: Modifier) = Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(step.title, style = appFont(32, FontWeight.Bold).copy(lineHeight = 38.sp), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(step.body, style = appFont(17).copy(lineHeight = 24.sp), color = colors.subtitleText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
    }
    if (shortScreen()) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Fitted(pictureModifier.weight(1f).fillMaxHeight(), picture)
        Words(wordsModifier.weight(1f))
    } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Fitted(pictureModifier.weight(1f).fillMaxWidth(), picture)
        // Large text scrolls rather than pushing the picture off the page.
        Words(wordsModifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(min = 150.dp, max = this@BoxWithConstraints.maxHeight * 0.55f))
    }
}

/** The 360 by 420 the pictures are drawn for, shrunk to the room there is. A smaller density shrinks everything alike, and stays sharp. */
@Composable
private fun Fitted(modifier: Modifier, content: @Composable BoxScope.() -> Unit) = BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val scale = minOf(maxWidth / 360.dp, maxHeight / 420.dp, 1f).coerceAtLeast(0.2f)
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * scale, fontScale = 1f)) {
        Box(Modifier.requiredSize(360.dp, 420.dp), contentAlignment = Alignment.Center, content = content)
    }
}

/** Barya's coin. With [intro] it rises in the middle of the screen, then glides up into place. A tap spins it. */
@Composable
private fun CoinPicture(intro: Boolean, onPlayed: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val still = LocalReducedMotion.current
    val screen = androidx.compose.ui.platform.LocalView.current
    // stage: the fade and rise in the middle (0 to 1). travel: the glide from there into place (0 to 1).
    val stage = remember { Animatable(if (intro) 0f else 1f) }
    val travel = remember { Animatable(if (intro) 0f else 1f) }
    val spin = remember { Animatable(0f) }
    var center by remember { mutableFloatStateOf(Float.NaN) }
    LaunchedEffect(center.isNaN()) {
        if (center.isNaN() || travel.value >= 1f) return@LaunchedEffect
        stage.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        onPlayed()
        launch { spin.animateTo(360f, spring(0.85f, 200f)); spin.snapTo(0f) }
        travel.animateTo(1f, spring(0.9f, 450f))
    }
    Box(
        Modifier
            .onGloballyPositioned { center = it.positionInRoot().y + it.size.height / 2f }
            .graphicsLayer {
                if (center.isNaN()) { alpha = 0f; return@graphicsLayer }
                val s = stage.value
                alpha = s.coerceIn(0f, 1f)
                val angle = spin.value % 360f
                rotationY = angle
                cameraDistance = 14f * density
                // Its back shows the peso the right way round too.
                val k = 0.6f + 0.4f * s
                scaleX = if (angle in 90f..270f) -k else k
                scaleY = k
                translationY = (screen.height / 2f - center) * (1f - travel.value) + 40.dp.toPx() * (1f - s)
            }
            // Room for the shadow, which a fading layer cuts off at its edges.
            .padding(44.dp)
            .clickable(remember { MutableInteractionSource() }, null) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                if (!still && travel.value > 0.95f) scope.launch { spin.snapTo(0f); spin.animateTo(360f, spring(0.75f, 220f)); spin.snapTo(0f) }
            }
            .clearAndSetSemantics {},
    ) { BaryaIcon(176.dp) }
}

/** A page with something to set up: a title, a line, and the rest, scrolling when there isn't room. A short one sits in the [middle]. */
@Composable
private fun SetupPage(title: String, message: String, middle: Boolean = false, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val colors = BaryaTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (middle) Arrangement.Center else Arrangement.Top,
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = this@BoxWithConstraints.maxHeight).padding(horizontal = 24.dp),
    ) {
        Text(title, style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(message, style = appFont(17), color = colors.subtitleText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 24.dp))
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        Spacer(Modifier.height(20.dp))
    }
}

/** The last page: reminders and the lock, each a switch that asks for what it needs as it's turned on. */
@Composable
private fun FinishPage(settings: AppSettings, biometricAvailable: Boolean, onConfirmBiometric: (onSuccess: () -> Unit) -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val context = LocalContext.current
    val colors = BaryaTheme.colors
    var refused by rememberSaveable { mutableStateOf(false) }
    var choosingPin by remember { mutableStateOf(false) }
    fun remind(on: Boolean) = onUpdateSettings { it.copy(reminderEnabled = on) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        if (granted) remind(true)
    }
    SetupPage("Finishing Touches", "Both are optional. You can change them in Settings anytime.".takeIf { biometricAvailable } ?: "This is optional. You can change it in Settings anytime.", middle = true) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.settings).padding(vertical = 6.dp)) {
            SetupSwitch(
                R.drawable.ic_sf_bell_fill, colors.badgeCoral, "Reminders",
                if (refused && !settings.reminderEnabled) "Turn on notifications for Barya in your phone's settings first." else "A nudge at 8:00 PM to record your day, plus bills, debts and budget alerts.",
                settings.reminderEnabled,
            ) { on ->
                BaryaReminderScheduler.ensureChannels(context)
                if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !BaryaReminderScheduler.hasNotificationPermission(context)) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else remind(on)
            }
            if (biometricAvailable) {
                Box(Modifier.padding(start = 72.dp).fillMaxWidth().height(0.5.dp).background(colors.primaryText.copy(alpha = 0.1f)))
                SetupSwitch(R.drawable.ic_fingerprint, colors.badgeIndigo, "Biometric Lock", "Open Barya with your fingerprint or face, with a PIN as backup.", settings.biometricUnlock) { on ->
                    if (on) onConfirmBiometric { choosingPin = true }
                    else onUpdateSettings { it.copy(passcode = "", biometricUnlock = false) }
                }
            }
        }
        Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_sf_lock), null, tint = colors.subtitleText, modifier = Modifier.size(16.dp))
            Text("Your records stay on your phone", style = appFont(15), color = colors.subtitleText)
        }
    }
    if (choosingPin) BackupPinDialog(onDismiss = { choosingPin = false }) { hashed ->
        choosingPin = false
        onUpdateSettings { it.copy(passcode = hashed, biometricUnlock = true) }
    }
}

@Composable
private fun SetupSwitch(icon: Int, tint: Color, title: String, message: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = BaryaTheme.colors
    val haptics = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch) { haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); onChange(it) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(Modifier.size(44.dp).background(tint, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = appFont(17, FontWeight.SemiBold), color = colors.primaryText)
            Text(message, style = appFont(15), color = colors.subtitleText)
        }
        DimeSwitch(checked = checked, onCheckedChange = null)
    }
}

/** The biometric lock needs a PIN behind it, for when the fingerprint or face isn't recognised. */
@Composable
private fun BackupPinDialog(onDismiss: () -> Unit, onChosen: (hashed: String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    // Hashing is slow on purpose, so it runs off the main thread.
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DimeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a Backup PIN") },
        text = {
            Column(verticalArrangement = com.dime.tracker.ui.dime.FormSpacing) {
                Text("Choose a 4-digit PIN. A forgotten PIN cannot be recovered.", style = appFont(15, FontWeight.Medium))
                DimeTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                    label = { Text("4-digit PIN") },
                    singleLine = true,
                    enabled = !saving,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = { DimeTextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            DimeTextButton(enabled = pin.length == 4 && !saving, onClick = {
                saving = true
                val typed = pin
                scope.launch { onChosen(withContext(Dispatchers.Default) { PinHasher.hash(typed) }) }
            }) { Text("Turn On") }
        }
    )
}

/**
 * The accounts money is kept in. Spending and income logged later move their balances; budgets are set separately
 * in Plan.
 */
@Composable
private fun AccountsPage(accounts: SnapshotStateList<com.dime.tracker.data.Account>, currency: com.dime.tracker.model.CurrencyOption) {
    val colors = BaryaTheme.colors
    val context = LocalContext.current
    fun keepDraft() = WelcomeGate.saveDraftAccounts(context, accounts.toList())
    var editing by remember { mutableStateOf<com.dime.tracker.data.Account?>(null) }
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, currency)
    val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)

    SetupPage("Set Up Your Accounts", "Add your wallets, cards and e-wallets. You can also do this later.") {
        // Dime's card: the total, then one row per account, then Add account.
        Column(Modifier.fillMaxWidth().background(colors.settings, cardShape).padding(vertical = 12.dp)) {
            androidx.compose.animation.AnimatedVisibility(accounts.isNotEmpty()) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)) {
                    Text("Total Balance", style = appFont(15, FontWeight.SemiBold), color = colors.subtitleText)
                    Text(money(accounts.sumOf { it.balance }), style = appFont(34, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 34.sp), modifier = Modifier.padding(top = 2.dp))
                }
            }
            accounts.forEach { a -> AccountRow(a, ::money) { editing = a } }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { editing = com.dime.tracker.data.Account(name = "") }
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .heightIn(min = 52.dp)
            ) {
                Box(
                    Modifier.size(44.dp).background(colors.primaryText.copy(alpha = 0.08f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("+", style = appFont(28, FontWeight.Medium), color = colors.primaryText) }
                Text("Add Account", style = appFont(17, FontWeight.Medium), color = colors.primaryText)
            }
        }
    }

    editing?.let { account ->
        AccountEditor(
            initial = account,
            currencySymbol = currency.symbol,
            customTypes = accounts.map { it.type }.filter { it.source == null },
            onDismiss = { editing = null },
            onSave = { saved ->
                val index = accounts.indexOfFirst { it.id == saved.id && saved.id != 0L }
                if (index >= 0) accounts[index] = saved
                else accounts += saved.copy(id = (accounts.maxOfOrNull { it.id } ?: 0L) + 1)
                keepDraft()
                editing = null
            },
            onDelete = if (account.id != 0L) ({ accounts.removeAll { it.id == account.id }; keepDraft(); editing = null }) else null
        )
    }
}

/** The categories entries are sorted into, ready to be renamed, recoloured, removed or added to. Changes are saved at once. */
@Composable
private fun CategoriesPage(
    categories: List<Category>, onAdd: (Category) -> Unit, onUpdate: (Category) -> Unit, onDelete: (Long) -> Unit
) {
    val colors = BaryaTheme.colors
    var type by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    // The app's own categories (debts, managed funds) aren't the user's to change.
    val shown = categories.filter { it.type == type && it.systemKey == null }

    SetupPage("Set Up Your Categories", "Tap one to change its name, icon or color, or add your own.") {
        com.dime.tracker.ui.dime.GlassSegmentedPicker(type, TransactionType.entries.map { it to it.label }, { type = it })
        Column(Modifier.padding(top = 16.dp).fillMaxWidth().background(colors.settings, RoundedCornerShape(22.dp)).padding(vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { adding = true }
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .heightIn(min = 52.dp)
            ) {
                Box(
                    Modifier.size(44.dp).background(colors.primaryText.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) { Text("+", style = appFont(28, FontWeight.Medium), color = colors.primaryText) }
                Text("Add Category", style = appFont(17, FontWeight.Medium), color = colors.primaryText)
            }
            shown.forEach { category ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = "Edit") { editing = category }
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                        .heightIn(min = 52.dp)
                ) {
                    com.dime.tracker.ui.components.CategoryEmojiTile(emoji = category.emoji, colorHex = category.colorHex, size = 44.dp)
                    Text(category.name, style = appFont(17, FontWeight.Medium), color = colors.primaryText, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    // Every entry needs a category, so the last one stays.
                    if (shown.size > 1) Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { deleting = category }
                    ) { Icon(painterResource(R.drawable.ic_sf_trash), "Delete ${category.name}", tint = colors.subtitleText, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }

    if (adding) NewCategoryDialog(initialType = type, onDismiss = { adding = false }, onSave = { adding = false; type = it.type; onAdd(it) })
    editing?.let { category ->
        // Once changed it's the user's own, so Settings lets them change it again.
        NewCategoryDialog(editingCategory = category, onDismiss = { editing = null }, onSave = { editing = null; onUpdate(it.copy(isDefault = false)) })
    }
    deleting?.let { category ->
        com.dime.tracker.ui.dime.DeleteDialog(
            title = "Delete Category?",
            message = "\"${category.name}\" will be removed. You can add it again later.",
            onDismiss = { deleting = null },
            onDelete = { deleting = null; onDelete(category.id) }
        )
    }
}

/** A phone on its side: the pictures go beside their words. */
@Composable
private fun shortScreen() = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480

/** The page's one main action, in the theme's own colour. */
@Composable
private fun ThemedButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = BaryaTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .dimePressableScale(interaction, 0.96f)
            .heightIn(min = 52.dp)
            .clip(CircleShape)
            .background(colors.darkBackground)
            .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick),
    ) { Text(label, style = appFont(17, FontWeight.SemiBold), color = colors.lightIcon) }
}
