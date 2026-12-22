// First launch: Dime's welcome page (rafsoh/dimeApp, ui/welcome/WelcomeScreen.kt, commit 9eb8de5. GPL-3.0),
// then Barya's own pages: the theme, the starting accounts, reminders, and the biometric lock.
package com.dime.tracker.ui.screens

import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import com.dime.tracker.model.Category
import com.dime.tracker.model.TransactionType
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.dime.tracker.model.AppSettings
import com.dime.tracker.model.DimeAnalytics
import com.dime.tracker.model.PinHasher
import com.dime.tracker.model.ThemeMode
import com.dime.tracker.reminders.BaryaReminderScheduler
import com.dime.tracker.ui.dime.DimeAlertDialog
import com.dime.tracker.ui.dime.DimeTextButton
import com.dime.tracker.ui.dime.DimeTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dime.tracker.R
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.model.Budget
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import kotlinx.coroutines.delay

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

    /** The accounts entered so far, kept until Continue saves them, so closing the app doesn't lose them. */
    internal fun draftAccounts(context: Context): List<com.dime.tracker.data.Account> = runCatching {
        val saved = org.json.JSONArray(prefs(context).getString(ACCOUNTS, null) ?: "[]")
        (0 until saved.length()).mapNotNull { com.dime.tracker.data.AccountsAndGoalsJson.account(saved.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    /** The accounts Continue saved, replaced if the user comes back to the page and continues again. */
    internal fun savedAccountIds(context: Context): List<Long> =
        prefs(context).getString(SAVED_IDS, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    internal fun saveAccountIds(context: Context, ids: List<Long>) =
        prefs(context).edit().putString(SAVED_IDS, ids.joinToString(",")).apply()

    internal fun saveDraftAccounts(context: Context, accounts: List<com.dime.tracker.data.Account>) {
        val json = org.json.JSONArray().apply { accounts.forEach { put(com.dime.tracker.data.AccountsAndGoalsJson.toJson(it)) } }
        prefs(context).edit().putString(ACCOUNTS, json.toString()).apply()
    }
}

private class Feature(val icon: Int, val header: String, val subtitle: String)

private val Features = listOf(
    Feature(R.drawable.ic_sf_list_bullet_rectangle_fill, "Track Your Spending", "Record expenses and income in a few taps."),
    Feature(R.drawable.ic_sf_chart_bar_xaxis, "Understand Your Spending", "Insights break down your spending by day, category and more."),
    Feature(R.drawable.ic_sf_archivebox_fill, "Plan Ahead", "Manage budgets, debts and savings goals in one place."),
)

internal enum class WelcomeStep { WELCOME, THEME, ACCOUNTS, CATEGORIES, REMINDERS, BIOMETRICS }

/** The first-launch cover: Dime's welcome page, the theme, the starting accounts and categories, then one page each for reminders and the biometric lock. */
@Composable
fun WelcomeScreen(
    themeMode: ThemeMode,
    currencySymbol: String,
    currency: com.dime.tracker.model.CurrencyOption,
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
    var step by rememberSaveable { mutableStateOf(WelcomeGate.step(context)) }
    LaunchedEffect(step) { WelcomeGate.saveStep(context, step) }
    var introPlayed by rememberSaveable { mutableStateOf(false) }
    fun back() {
        step = when (step) {
            WelcomeStep.WELCOME, WelcomeStep.THEME -> WelcomeStep.WELCOME
            WelcomeStep.ACCOUNTS -> WelcomeStep.THEME
            WelcomeStep.CATEGORIES -> WelcomeStep.ACCOUNTS
            WelcomeStep.REMINDERS -> WelcomeStep.CATEGORIES
            WelcomeStep.BIOMETRICS -> WelcomeStep.REMINDERS
        }
    }
    // Back goes to the page before, on every page but the first. The accounts page shows what was saved, and
    // continuing again replaces it.
    androidx.activity.compose.BackHandler(enabled = step != WelcomeStep.WELCOME) { back() }
    Box(Modifier.fillMaxSize()) {
    Crossfade(step, label = "welcome") { shown ->
        when (shown) {
            WelcomeStep.WELCOME -> WelcomePage(
                onStart = { introPlayed = true; step = WelcomeStep.THEME },
                // Once, as the app first opens; not again on coming back to this page, nor with animations off.
                intro = !introPlayed && !com.dime.tracker.ui.theme.LocalReducedMotion.current,
            )
            WelcomeStep.THEME -> ThemePage(
                selected = themeMode,
                onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
                onNext = { step = WelcomeStep.ACCOUNTS }
            )
            WelcomeStep.ACCOUNTS -> StartingBudgetPage(currencySymbol, currency, onSave = { b, a ->
                // The page fades out for a moment: a second tap mustn't save the accounts twice.
                if (step == WelcomeStep.ACCOUNTS) {
                    onSaveBudget(b, a, WelcomeGate.savedAccountIds(context)) { ids -> WelcomeGate.saveAccountIds(context, ids) }
                    step = WelcomeStep.CATEGORIES
                }
            })
            WelcomeStep.CATEGORIES -> StartingCategoriesPage(categories, onAddCategory, onUpdateCategory, onDeleteCategory, onNext = { step = WelcomeStep.REMINDERS })
            WelcomeStep.REMINDERS -> RemindersPage(
                onUpdateSettings,
                // Nothing to ask on a phone with no fingerprint or face set up.
                onNext = { if (biometricAvailable) step = WelcomeStep.BIOMETRICS else onFinish() }
            )
            WelcomeStep.BIOMETRICS -> BiometricsPage(onConfirmBiometric, onUpdateSettings, onFinish)
        }
    }
    // An on-screen Back, for those who don't use the gesture.
    androidx.compose.animation.AnimatedVisibility(
        step != WelcomeStep.WELCOME,
        enter = fadeIn(),
        exit = androidx.compose.animation.fadeOut(),
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 12.dp, top = 8.dp),
    ) {
        com.dime.tracker.ui.dime.GlassIconButton(R.drawable.ic_sf_chevron_left, "Back", onClick = ::back)
    }
    }
}

/** A page that asks for one thing: an icon, what it's for, and Allow over Not now. */
@Composable
private fun PermissionPage(icon: Int, title: String, message: String, points: List<Feature>, allowLabel: String, onAllow: () -> Unit, onSkip: () -> Unit) {
    val colors = BaryaTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .welcomePage(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
        ) {
            if (!shortScreen()) Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 12.dp).size(84.dp).clearGlass(RoundedCornerShape(24.dp), colors.primaryBackground)) {
                Icon(painterResource(icon), null, tint = colors.primaryText, modifier = Modifier.size(38.dp))
            }
            Text(title, style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp).semantics { heading() })
            Text(message, style = appFont(17), color = colors.subtitleText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 20.dp)) {
                points.forEach { point ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).background(colors.primaryText.copy(alpha = 0.08f), RoundedCornerShape(14.dp))) {
                            Icon(painterResource(point.icon), null, tint = colors.primaryText, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(point.header, style = appFont(17, FontWeight.SemiBold), color = colors.primaryText)
                            Text(point.subtitle, style = appFont(15), color = colors.subtitleText)
                        }
                    }
                }
            }
        }
        WhiteButton(allowLabel, onClick = onAllow)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onSkip)
        ) { Text("Not now", style = appFont(17, FontWeight.SemiBold), color = colors.subtitleText) }
    }
}

@Composable
private fun RemindersPage(onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    fun turnOn() = onUpdateSettings { it.copy(reminderEnabled = true) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) turnOn()
        onNext()
    }
    PermissionPage(
        icon = R.drawable.ic_sf_bell_fill,
        title = "Stay on track",
        message = "Let Barya send you reminders. You can change them any time in Settings.",
        points = listOf(
            Feature(R.drawable.ic_sf_pencil, "Daily Check-in", "A daily reminder at 8:00 PM to record your transactions."),
            Feature(R.drawable.ic_sf_calendar, "Bills and Debts", "Get notified before bills and debts are due."),
            Feature(R.drawable.ic_sf_chart_bar, "Budget Alerts", "Get notified when a budget is running low."),
        ),
        allowLabel = "Allow reminders",
        onAllow = {
            BaryaReminderScheduler.ensureChannels(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !BaryaReminderScheduler.hasNotificationPermission(context)) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                turnOn()
                onNext()
            }
        },
        onSkip = onNext
    )
}

/** The biometric lock. It needs a PIN behind it, for when the fingerprint or face isn't recognised. */
@Composable
private fun BiometricsPage(onConfirmBiometric: (onSuccess: () -> Unit) -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit, onFinish: () -> Unit) {
    var choosingPin by remember { mutableStateOf(false) }
    PermissionPage(
        icon = R.drawable.ic_fingerprint,
        title = "Keep it private",
        message = "Use your fingerprint or face to unlock Barya and keep your financial data private.",
        points = listOf(
            Feature(R.drawable.ic_sf_lock_fill, "Automatic Lock", "Barya locks automatically after a period of inactivity."),
            Feature(R.drawable.ic_sf_circle_grid_2x2_fill, "Backup PIN", "Set a 4-digit PIN to use when biometrics are unavailable."),
            Feature(R.drawable.ic_sf_eye_slash, "Private Widgets", "Hide amounts on your home screen widgets in Settings."),
        ),
        allowLabel = "Use biometrics",
        onAllow = { onConfirmBiometric { choosingPin = true } },
        onSkip = onFinish
    )
    if (choosingPin) {
        var pin by remember { mutableStateOf("") }
        // Hashing is slow on purpose, so it runs off the main thread.
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        DimeAlertDialog(
            onDismissRequest = { choosingPin = false },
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
            dismissButton = { DimeTextButton(onClick = { choosingPin = false }) { Text("Cancel") } },
            confirmButton = {
                DimeTextButton(enabled = pin.length == 4 && !saving, onClick = {
                    saving = true
                    val typed = pin
                    scope.launch {
                        val hashed = withContext(Dispatchers.Default) { PinHasher.hash(typed) }
                        onUpdateSettings { it.copy(passcode = hashed, biometricUnlock = true) }
                        onFinish()
                    }
                }) { Text("Turn on") }
            }
        )
    }
}

/**
 * Dime's welcome page. With [intro], the logo first fades in and rises in the middle of the page, half as big again,
 * then glides up into its place while the rest of the page appears.
 */
@Composable
private fun WelcomePage(onStart: () -> Unit, intro: Boolean = false) {
    val colors = BaryaTheme.colors
    var shown by rememberSaveable { mutableIntStateOf(0) }
    // stage: the fade and rise in the middle (0 to 1). travel: the glide from there into place (0 to 1).
    val stage = remember { androidx.compose.animation.core.Animatable(if (intro) 0f else 1f) }
    val travel = remember { androidx.compose.animation.core.Animatable(if (intro) 0f else 1f) }
    var pageCenter by remember { androidx.compose.runtime.mutableFloatStateOf(Float.NaN) }
    var logoCenter by remember { androidx.compose.runtime.mutableFloatStateOf(Float.NaN) }
    val measured = !pageCenter.isNaN() && !logoCenter.isNaN()
    LaunchedEffect(measured) {
        if (intro) {
            if (!measured) return@LaunchedEffect
            stage.animateTo(1f, tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            delay(250)
            travel.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 110f))
        }
        while (shown < Features.size) {
            delay(160)
            shown++
        }
    }
    // Everything but the logo appears as it settles.
    val rest = Modifier.graphicsLayer { alpha = travel.value }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(44.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .onGloballyPositioned { pageCenter = it.positionInRoot().y + it.size.height / 2f }
            .welcomePage(),
    ) {
        // Centred; scrolls on a screen too short for it, so the button stays in view.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(44.dp, Alignment.CenterVertically),
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // While it moves, the logo is drawn at its largest and only ever scaled down, so it stays sharp:
                // a scaled-up layer is blurred. Once in place it is drawn at its own size again.
                val moving by remember { androidx.compose.runtime.derivedStateOf { travel.value < 1f } }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(92.dp)
                        .onGloballyPositioned { logoCenter = it.positionInRoot().y + it.size.height / 2f }
                ) {
                    if (!moving) BaryaIcon(92.dp)
                    else Box(
                        Modifier
                            .wrapContentSize(unbounded = true)
                            .graphicsLayer {
                                if (!measured) { alpha = 0f; return@graphicsLayer }
                                val s = stage.value
                                val t = travel.value
                                alpha = s.coerceIn(0f, 1f)
                                // 138 dp drawn: two thirds of that is its place; 1 in the middle of the page.
                                val k = (2f / 3f) * (1f + 0.5f * (1f - t)) * (0.6f + 0.4f * s)
                                scaleX = k; scaleY = k
                                translationY = (pageCenter - logoCenter) * (1f - t) + 40.dp.toPx() * (1f - s)
                            }
                    ) { BaryaIcon(138.dp) }
                }
                Text("Barya", style = appFont(34, FontWeight.SemiBold), color = colors.primaryText, modifier = rest.padding(top = 24.dp))
                Text(
                    "Know your money, down to the last coin",
                    style = appFont(17, FontWeight.Medium),
                    color = colors.subtitleText,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = rest.padding(top = 4.dp),
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = rest.fillMaxWidth().heightIn(min = 230.dp).padding(horizontal = 5.dp),
            ) {
                Features.forEachIndexed { index, feature ->
                    AnimatedVisibility(index < shown, enter = fadeIn(tween(400)) + slideInHorizontally(tween(400)) { -it }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp).clearGlass(RoundedCornerShape(14.dp), colors.primaryBackground)) {
                                Icon(painterResource(feature.icon), null, tint = colors.primaryText)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(feature.header, style = appFont(20, FontWeight.SemiBold), color = colors.primaryText)
                                Text(feature.subtitle, style = appFont(17), color = colors.subtitleText)
                            }
                        }
                    }
                }
            }
        }
        Box(rest) { WhiteButton("Get Started", onClick = onStart) }
    }
}

/**
 * Barya's extra page, in Dime's style: the accounts money is kept in. Spending and income logged later
 * move their balances; budgets are set separately in Plan.
 */
@Composable
private fun StartingBudgetPage(currencySymbol: String, currency: com.dime.tracker.model.CurrencyOption, onSave: (Budget, List<com.dime.tracker.data.Account>) -> Unit) {
    val colors = BaryaTheme.colors
    val context = LocalContext.current
    val accounts = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.runtime.saveable.listSaver(
            save = { list -> list.map { com.dime.tracker.data.AccountsAndGoalsJson.toJson(it).toString() } },
            restore = { saved ->
                androidx.compose.runtime.mutableStateListOf<com.dime.tracker.data.Account>().apply {
                    saved.mapNotNull { runCatching { com.dime.tracker.data.AccountsAndGoalsJson.account(org.json.JSONObject(it)) }.getOrNull() }
                        .forEach(::add)
                }
            }
        )
    ) { androidx.compose.runtime.mutableStateListOf<com.dime.tracker.data.Account>().apply { addAll(WelcomeGate.draftAccounts(context)) } }
    fun keepDraft() = WelcomeGate.saveDraftAccounts(context, accounts.toList())
    var editing by remember { mutableStateOf<com.dime.tracker.data.Account?>(null) }
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, currency)
    val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .welcomePage(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
        ) {
            if (!shortScreen()) Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 12.dp).size(84.dp).clearGlass(RoundedCornerShape(24.dp), colors.primaryBackground)) {
                Icon(painterResource(R.drawable.ic_wallet), null, tint = colors.primaryText, modifier = Modifier.size(38.dp))
            }
            Text("Set Up Your Accounts", style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp).semantics { heading() })
            Text(
                "Add your wallets, cards and e-wallets. What you spend comes out of them, and what you earn goes in.",
                style = appFont(17),
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp)
            )

            // Dime's card: the total, then one row per account, then Add account.
            Column(Modifier.padding(top = 24.dp).fillMaxWidth().background(colors.settings, cardShape).padding(vertical = 12.dp)) {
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
            Spacer(Modifier.height(20.dp))
        }
        // With no account yet the user can go on and add them later in Budgets.
        WhiteButton(if (accounts.isEmpty()) "Set Up Later" else "Continue") {
            onSave(Budget(categoryId = null, limitAmount = 0.0), accounts.toList())
        }
    }

    editing?.let { account ->
        AccountEditor(
            initial = account,
            currencySymbol = currencySymbol,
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
private fun StartingCategoriesPage(
    categories: List<Category>, onAdd: (Category) -> Unit, onUpdate: (Category) -> Unit, onDelete: (Long) -> Unit, onNext: () -> Unit
) {
    val colors = BaryaTheme.colors
    var type by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    // The app's own categories (debts, managed funds) aren't the user's to change.
    val shown = categories.filter { it.type == type && it.systemKey == null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .welcomePage(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
        ) {
            if (!shortScreen()) Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 12.dp).size(84.dp).clearGlass(RoundedCornerShape(24.dp), colors.primaryBackground)) {
                Icon(painterResource(R.drawable.ic_sf_circle_grid_2x2_fill), null, tint = colors.primaryText, modifier = Modifier.size(38.dp))
            }
            Text("Set Up Your Categories", style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp).semantics { heading() })
            Text(
                "Tap a category to change its name, icon or color. Remove the ones you don't need, or add your own.",
                style = appFont(17),
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp, bottom = 24.dp)
            )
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
            Spacer(Modifier.height(20.dp))
        }
        WhiteButton("Continue", onClick = onNext)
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

/** The app's own icon, as a round launcher draws it: the middle two thirds of its layers, in a circle. */
@Composable
internal fun BaryaIcon(size: Dp, contentDescription: String? = null) {
    Box(Modifier.size(size).shadow(16.dp, CircleShape).clip(CircleShape)) {
        val layers = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription, layers)
        Image(painterResource(R.drawable.ic_launcher_foreground), null, layers)
    }
}

/** A phone on its side: the pages leave out their big icon, so what there is to do stays in view. */
@Composable
private fun shortScreen() = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480

/** Clear of the bars and any camera cut-out, and no wider than reads well on a tablet or on its side. */
@Composable
internal fun Modifier.welcomePage(): Modifier = padding(WindowInsets.safeDrawing.asPaddingValues())
    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)
    .wrapContentWidth()
    .widthIn(max = 560.dp)
    .fillMaxWidth()

/** Dime's white glass button, white in either appearance. */
@Composable
internal fun WhiteButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clearGlass(CircleShape, Color.White.copy(alpha = if (enabled) 1f else 0.6f))
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Text(label, style = appFont(17, FontWeight.SemiBold), color = Color.Black.copy(alpha = if (enabled) 1f else 0.8f))
    }
}

/** What untinted iOS glass looks like over a plain page: its fill, a soft shadow and a faint rim. */
@Composable
private fun Modifier.clearGlass(shape: Shape, fill: Color): Modifier {
    val colors = BaryaTheme.colors
    return shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.2f))
        .background(fill, shape)
        .border(1.dp, colors.primaryText.copy(alpha = 0.08f), shape)
}
