// First launch: Dime's welcome page (rafsoh/dimeApp, ui/welcome/WelcomeScreen.kt, commit 9eb8de5. GPL-3.0),
// then Barya's own pages: the theme, the starting accounts, reminders, and the biometric lock.
package com.dime.tracker.ui.screens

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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import com.dime.tracker.R
import com.dime.tracker.data.DimeDatabase
import com.dime.tracker.model.Budget
import com.dime.tracker.ui.dime.appFont
import com.dime.tracker.ui.theme.BaryaTheme
import kotlinx.coroutines.delay

/** Whether to show the welcome flow: once, and only on an app with nothing in it yet. */
object WelcomeGate {
    private const val PREFS = "barya_welcome"
    private const val KEY = "shown"

    fun takeFirstLaunch(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY, false)) return false
        prefs.edit().putBoolean(KEY, true).apply()
        // Someone updating from an older Barya already has data: no welcome for them.
        val db = DimeDatabase.get(context)
        return runCatching { db.getAllTransactions().isEmpty() && db.getAllBudgets().isEmpty() }.getOrDefault(false)
    }
}

private class Feature(val icon: Int, val header: String, val subtitle: String)

private val Features = listOf(
    Feature(R.drawable.ic_sf_list_bullet_rectangle_fill, "Log your money", "Add what you spend and earn in a few taps."),
    Feature(R.drawable.ic_sf_chart_bar_xaxis, "See where it goes", "Insights show your spending by day, category and more."),
    Feature(R.drawable.ic_sf_archivebox_fill, "Plan ahead", "Budgets, debts and goals keep you on track."),
)

private enum class WelcomeStep { WELCOME, THEME, ACCOUNTS, REMINDERS, BIOMETRICS }

/** The first-launch cover: Dime's welcome page, the theme, the starting accounts, then one page each for reminders and the biometric lock. */
@Composable
fun WelcomeScreen(
    themeMode: ThemeMode,
    currencySymbol: String,
    currency: com.dime.tracker.model.CurrencyOption,
    biometricAvailable: Boolean,
    onConfirmBiometric: (onSuccess: () -> Unit) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSaveBudget: (Budget, List<com.dime.tracker.data.Account>) -> Unit,
    onFinish: () -> Unit
) {
    var step by rememberSaveable { mutableStateOf(WelcomeStep.WELCOME) }
    Crossfade(step, label = "welcome") { shown ->
        when (shown) {
            WelcomeStep.WELCOME -> WelcomePage(onStart = { step = WelcomeStep.THEME })
            WelcomeStep.THEME -> ThemePage(
                selected = themeMode,
                onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
                onNext = { step = WelcomeStep.ACCOUNTS }
            )
            WelcomeStep.ACCOUNTS -> StartingBudgetPage(currencySymbol, currency, onSave = { b, a ->
                // The page fades out for a moment: a second tap mustn't save the accounts twice.
                if (step == WelcomeStep.ACCOUNTS) {
                    onSaveBudget(b, a)
                    step = WelcomeStep.REMINDERS
                }
            })
            WelcomeStep.REMINDERS -> RemindersPage(
                onUpdateSettings,
                // Nothing to ask on a phone with no fingerprint or face set up.
                onNext = { if (biometricAvailable) step = WelcomeStep.BIOMETRICS else onFinish() }
            )
            WelcomeStep.BIOMETRICS -> BiometricsPage(onConfirmBiometric, onUpdateSettings, onFinish)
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
            .padding(WindowInsets.systemBars.asPaddingValues())
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 12.dp).size(84.dp).clearGlass(RoundedCornerShape(24.dp), colors.primaryBackground)) {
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
            Feature(R.drawable.ic_sf_pencil, "Daily check-in", "A nudge at 8 PM to log your day."),
            Feature(R.drawable.ic_sf_calendar, "Bills and debts", "Know before something is due."),
            Feature(R.drawable.ic_sf_chart_bar, "Budget alerts", "Hear when a budget is running out."),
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
        message = "Unlock Barya with your fingerprint or face, so only you can see your money.",
        points = listOf(
            Feature(R.drawable.ic_sf_lock_fill, "Locks by itself", "Barya locks when you leave it for a while."),
            Feature(R.drawable.ic_sf_circle_grid_2x2_fill, "A PIN as backup", "You'll choose 4 digits for when biometrics don't work."),
            Feature(R.drawable.ic_sf_eye_slash, "Hidden on widgets", "Amounts stay off your home screen."),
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
                    Text("Enter 4 digits you'll remember. They can't be recovered if you forget them.", style = appFont(15, FontWeight.Medium))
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
                        onUpdateSettings { it.copy(passcode = hashed, biometricUnlock = true, hideWidgetAmounts = true) }
                        onFinish()
                    }
                }) { Text("Turn on") }
            }
        )
    }
}

@Composable
private fun WelcomePage(onStart: () -> Unit) {
    val colors = BaryaTheme.colors
    var shown by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (shown < Features.size) {
            delay(160)
            shown++
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(44.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .padding(WindowInsets.systemBars.asPaddingValues())
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
    ) {
        // Centred; scrolls on a screen too short for it, so the button stays in view.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(44.dp, Alignment.CenterVertically),
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BaryaIcon(92.dp)
                Text("Barya", style = appFont(34, FontWeight.SemiBold), color = colors.primaryText, modifier = Modifier.padding(top = 24.dp))
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val info = androidx.compose.runtime.remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }
                Text("Version ${info.versionName}", style = appFont(17, FontWeight.Medium), color = colors.subtitleText, modifier = Modifier.padding(top = 4.dp))
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 230.dp).padding(horizontal = 5.dp),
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
        WhiteButton("Get Started", onClick = onStart)
    }
}

/**
 * Barya's extra page, in Dime's style: the accounts money is kept in. Spending and income logged later
 * move their balances; budgets are set separately in Plan.
 */
@Composable
private fun StartingBudgetPage(currencySymbol: String, currency: com.dime.tracker.model.CurrencyOption, onSave: (Budget, List<com.dime.tracker.data.Account>) -> Unit) {
    val colors = BaryaTheme.colors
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
    ) { androidx.compose.runtime.mutableStateListOf<com.dime.tracker.data.Account>() }
    var editing by remember { mutableStateOf<com.dime.tracker.data.Account?>(null) }
    fun money(v: Double) = DimeAnalytics.formatCurrency(v, currency)
    val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryBackground)
            .padding(WindowInsets.systemBars.asPaddingValues())
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
        ) {
            Box(
                Modifier.padding(top = 8.dp).size(64.dp).background(colors.primaryText.copy(alpha = 0.08f), androidx.compose.foundation.shape.RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) { Text("👛", style = appFont(34)) }
            Text("Where's your money?", style = appFont(28, FontWeight.SemiBold), color = colors.primaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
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
                        Text(money(accounts.sumOf { it.balance }), style = appFont(34, FontWeight.SemiBold), color = colors.primaryText, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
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
        WhiteButton(if (accounts.isEmpty()) "Add an account to continue" else "Continue", enabled = accounts.isNotEmpty()) {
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
                editing = null
            },
            onDelete = if (account.id != 0L) ({ accounts.removeAll { it.id == account.id }; editing = null }) else null
        )
    }
}

/** The app's own icon, as the launcher draws it. */
@Composable
internal fun BaryaIcon(size: Dp, contentDescription: String? = null) {
    val shape = RoundedCornerShape(size * 0.24f)
    Box(Modifier.size(size).shadow(16.dp, shape).clip(shape)) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription, Modifier.fillMaxSize())
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
    }
}

/** Dime's white glass button, white in either appearance. */
@Composable
internal fun WhiteButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clearGlass(CircleShape, Color.White.copy(alpha = if (enabled) 1f else 0.5f))
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Text(label, style = appFont(17, FontWeight.SemiBold), color = Color.Black.copy(alpha = if (enabled) 1f else 0.45f))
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
