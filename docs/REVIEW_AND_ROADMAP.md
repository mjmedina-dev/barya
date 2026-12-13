# Barya (dime-android) — Code Review, Widget Fixes & Feature Roadmap

> **Audience:** an AI coding agent (or developer) picking up this codebase cold.
> Every finding has an ID, a severity, exact file/line anchors, the root cause, and a concrete fix with acceptance criteria.
> Line numbers refer to the working tree as of 2026-12-13 (uncommitted changes included). The review was done by reading the code statically. Nothing was built or run.

---

## 0. How the app works (mental model)

| Layer | File | Responsibility |
|---|---|---|
| Entry / navigation | `app/src/main/java/com/dime/tracker/MainActivity.kt` | Single `ComponentActivity`, Compose UI. Four tabs (`BaryaTab`: LOG, INSIGHTS, PLAN, SETTINGS) switched by a `when` on `activeTab`, no Navigation library. Hosts `PasscodeLockScreen` and `AddTransactionSheet`. Receives "shortcut" intents (`LaunchShortcutAction` extra) from widgets and notifications via `onCreate`/`onNewIntent` → `pendingShortcut` state → `LaunchedEffect`. |
| ViewModel | `DimeViewModel.kt` | `AndroidViewModel`. Combines repository `StateFlow`s and the selected `TimePeriod` into one `BaryaUiState`. Computes `BudgetStatus` objects. Also handles the debt-to-transaction side-effects. |
| Repository | `data/DimeRepository.kt` (`OfflineFirstBaryaRepository`) | Owns one `DimeDatabase` and the `dime_settings` SharedPreferences. All writes run on a single-lane IO scope (`Dispatchers.IO.limitedParallelism(1)`). After every write it re-queries the whole table into a `MutableStateFlow` and calls `BaryaWidgetUpdater.updateAllSync`. On init it **materializes due recurring transactions** (`findDueRecurringInstances`). |
| Persistence | `data/DimeDatabase.kt` | Raw `SQLiteOpenHelper` (no Room), DB v3. Tables: `categories`, `transactions`, `budgets`, `debts`. Money stored as `REAL` (Double). |
| Domain / math | `model/Models.kt` | Enums, data classes, `DimeAnalytics` object (currency formatting, period ranges, budget cycles, recurring generation, calculator, CSV export, reminder time math). Pure Kotlin, unit-tested in `app/src/test/.../DimeAnalyticsTest.kt`. |
| Reminders | `reminders/BaryaReminderScheduler.kt`, `BaryaReminderReceiver.kt` | One daily `AlarmManager.setAndAllowWhileIdle` alarm. When it fires: post a budget check-in notification, then schedule the next one for tomorrow (a new random time if "random" mode is on). Re-armed on boot, on package replace, on time/zone change, and in `MainActivity.onCreate`. |
| Widgets | `widgets/BaryaWidgetUpdater.kt`, `BaryaWidgetProviderBase.kt`, `QuickLogWidgetProvider`, `InsightsWidgetProvider` | Classic `RemoteViews` widgets (no Glance). Two widgets × two layouts (full / compact). Theme comes from the app's `theme_mode` pref, with hard-coded colors per palette. The updater opens its **own** `DimeDatabase` instance and reads prefs directly. |
| Widget resources | `res/layout/widget_*.xml`, `res/xml/widget_*_info.xml`, `res/drawable/bg_widget_*.xml`, `res/values{,-night}/widget_colors.xml` | Layouts and provider metadata. |

Settings live in SharedPreferences `dime_settings`. Keys are written in `DimeRepository.updateSettings` and read directly (string keys duplicated) in the widget updater and the reminder scheduler.

---

## 1. Bugs & risks (prioritized)

Severity: **P0** = data loss/security/release blocker · **P1** = user-visible wrong behavior · **P2** = edge case / robustness · **P3** = code quality.

### P0

**B01 — Release build signed with the debug key**
- `app/build.gradle.kts:38` → `signingConfig = signingConfigs.getByName("debug")`.
- Impact: Play Store will reject the build. Anyone with the public debug keystore can sign an "update". The debug key also differs per machine, so updates break across machines.
- Fix: create a release `signingConfig` that reads keystore path and passwords from `local.properties` or env vars (never commit them). Remove the debug assignment.

**B02 — Deleting an auto-generated recurring transaction brings it back**
- `Models.kt:725-768` (`findDueRecurringInstances`) decides whether an occurrence exists by checking whether a row with key `(templateId, date)` exists. When the user deletes a generated instance, the key disappears, so the next cold start (`DimeRepository.kt:91`) re-inserts it.
- Fix options: (a) add a `recurring_skips(template_id, date_epoch_day)` table and write to it when a generated instance is deleted, or (b) add `last_generated_epoch_day` to the root row and only generate after that date. Option (b) is simpler and also fixes B03. Needs a DB migration to v4.
- Acceptance: delete a generated instance, kill the app, reopen → it stays deleted.

**B03 — Daily recurring transactions stop generating after ~1 year**
- `Models.kt:744`: the loop always starts at the root date and stops after `safetyCount < 366` iterations. For a DAILY root older than 366 days, the cursor never reaches today, so no new instances are created. `buildUpcomingPreviewList` (`:783`, guard 400) has the same problem and shows a past date as "upcoming".
- Fix: compute the first candidate ≥ (last generated date or root date) directly. For example, for DAILY/WEEKLY jump with `ChronoUnit.DAYS.between` arithmetic, and for MONTHLY/YEARLY use `root.date.plusMonths(n)`. Keep a guard, but count it from the starting point, not from the root.

**B04 — Monthly recurrence drifts (Jan 31 → Feb 28 → Mar 28 …)**
- `Models.kt:763` chains `nextOccurrence(cursor, …)`, and `plusMonths` clamps the day each time, so the day of month is lost permanently.
- Fix: derive the n-th occurrence from the root: `root.localDate.plusMonths(n)` (same for YEARLY). Add unit tests: root on Jan 31 gives Feb 28/29, then Mar 31, then Apr 30.

**B05 — Passcode is stored in plaintext and included in backups**
- `DimeRepository.kt:203` stores `passcode` as a plain string. `AndroidManifest.xml:8` sets `allowBackup="true"` with no `dataExtractionRules` or `fullBackupContent`, so the prefs and the DB go to cloud/device-transfer backup.
- Fix: store a salted hash (for example PBKDF2 or SHA-256 with a per-install salt) and compare hashes. Add `res/xml/data_extraction_rules.xml` and `backup_rules.xml` that exclude `dime_settings.xml` (or at least the passcode key), or move secrets to a separate prefs file and exclude that file.

### P1

**B06 — The app lock never re-engages while the process is alive**
- `MainActivity.kt:181`: `sessionUnlocked` is `rememberSaveable`, so after one unlock the app stays unlocked across backgrounding and even across activity recreation. The lock only returns after process death.
- Fix: reset `sessionUnlocked = false` on `Lifecycle.Event.ON_STOP` (with an optional grace period, for example 30–60 s, kept as a timestamp). Also add a brute-force delay after N wrong attempts (`PasscodeLockScreen`, `MainActivity.kt:486`) and optional BiometricPrompt.

**B07 — Widgets show financial data on the home screen even when a passcode is set**
- `BaryaWidgetUpdater.kt` never checks `passcode`.
- Fix: add a setting "Hide amounts in widgets" (default ON when a passcode exists). Render "•••••" for the amounts and keep the buttons working.

**B08 — Widget date rollover depends on a broadcast the app never receives**
- `AndroidManifest.xml:55,70` registers `android.intent.action.DATE_CHANGED` for both widget receivers. Since Android 8 (API 26, which is the app's `minSdk`), `DATE_CHANGED` is **not** delivered to manifest-declared receivers because it is not on the implicit-broadcast exemption list. (`TIME_SET` and `TIMEZONE_CHANGED` are exempt and do work.) Rollover therefore depends only on `updatePeriodMillis=1800000`, so "Spent today" can show yesterday's total for up to 30+ minutes after midnight, and longer if the system batches updates.
- Fix: schedule an inexact `AlarmManager.set(RTC, nextLocalMidnight + 60s, PendingIntent→widget provider with a custom action "com.dime.tracker.WIDGET_MIDNIGHT")`, re-armed on every widget update, boot and time change. Handle the custom action in `BaryaWidgetProviderBase.onReceive`. Remove `DATE_CHANGED` from the manifest.

**B09 — Recurring transactions only materialize when the app is opened**
- Generation runs only in `OfflineFirstBaryaRepository.reloadFromDbSync()` (`DimeRepository.kt:88`). Widgets and the reminder notification read the DB directly, so a recurring bill due today does not show up in "Spent today", the budget left, or the notification until the user opens the app.
- Fix: move generation into a shared function (for example `RecurringEngine.materializeDue(db, today)`) guarded by a DB transaction, and call it from: repository init, the widget updater before it reads, the reminder receiver before it computes, and the midnight alarm from B08. The DB transaction plus the key check prevents duplicates when two callers race.

**B10 — Future-dated transactions count as "spent" in budgets, and the widget shows inconsistent numbers**
- `Models.kt:647-652` (`calculateBudgetStatus`) sums every expense in `[cycleStart, cycleEnd]`, including ones dated after today (scheduled or upcoming entries). `BaryaWidgetUpdater.kt:105` filters `pastTx` for month totals but passes **all** `transactions` to `calculateBudgetStatus` (`:164`), so one widget can show a "spent" figure and a "left" figure that don't add up to the limit.
- Decision needed: either exclude `dateEpochDay > today` from "spent" (recommended) and show a separate "scheduled" amount, or include it consistently everywhere. Apply the same rule in `DimeViewModel.kt:64`, the widget and the notification.

**B11 — Widget content overflows its height (clipped buttons)**. See §2.1 for the measured height budget. This is the main cause of the widget "sizing" problems.

**B12 — Rotating or recreating the activity mid-edit turns an edit into a new transaction and loses typed input**
- `MainActivity.kt:178-180`: `showTransactionSheet` is saveable but `editingTransaction` uses plain `remember`. After a configuration change the sheet reopens in "new" mode. Inside `AddTransactionSheet.kt:105-134` all field states use `remember`, so the typed amount and note are lost too.
- Fix: save `editingTransactionId: Long?` with `rememberSaveable` and look the transaction up in `uiState.transactionsById`. Use `rememberSaveable` for `expression`, `centsBuffer`, `note`, `dateEpochDay`, `repeatCycle` and `selectedCategoryId`.

**B13 — `SQLiteOpenHelper` instances leak, with several connections to the same DB**
- `BaryaWidgetUpdater.kt:98` and `BaryaReminderScheduler.kt:140` do `DimeDatabase(appContext)` on every call and never `close()` it. The repository holds a third instance. This leaks connections ("SQLiteConnection object … was leaked") and file descriptors, and each helper has its own connection pool, which risks `SQLITE_BUSY` under WAL.
- Fix: make `DimeDatabase` a process singleton (`companion object { @Volatile var INSTANCE; fun get(context) }`) and use it everywhere.

**B14 — Lending or borrowing gets logged under a random category**
- `DimeViewModel.kt:140,167`: the transaction for a debt uses the **first** category of that type (by default "Food" for expenses and "Paycheck" for income). This corrupts category insights, and lending money then counts against the overall budget.
- Fix: seed a dedicated "Debts & Loans 🤝" category for each type (DB migration), use it here, and consider excluding it from budgets by default.

### P2

**B15 — Multi-statement writes are not atomic**: `DimeDatabase.deleteCategory` (`:168-171`), `upsertBudget` (`:259-297`), `clearAllUserData` (`:374-379`) and the recurring insert loop (`DimeRepository.kt:93`). Wrap each one in `db.beginTransaction()/setTransactionSuccessful()/endTransaction()`. Batching the recurring inserts this way is also much faster.

**B16 — Money is stored and computed as `Double`**: `REAL` columns and `Double` sums can show artifacts like `0.30000000000000004` in comparisons; the code already works around this with `+0.001` and `<=0.005` epsilons (`Models.kt:672,685,708`). Long-term fix: store minor units as `INTEGER` (`amount_minor`), migrate with `ROUND(amount*100)`, and use `Long` in the domain or `BigDecimal` for display. Do this together with the multi-currency work (§3).

**B17 — "Today" goes stale in long-lived screens**: `BudgetsScreen.kt:148,1710` use `remember { LocalDate.now() }`, and the `uiState` combine (`DimeViewModel.kt:62`) only recomputes on emission. If the app stays open past midnight, budget "days left" and "Today" labels are wrong. Fix: expose a `currentDate: StateFlow<LocalDate>` that ticks at midnight (and on `ACTION_TIME_CHANGED`/`DATE_CHANGED` through a runtime-registered receiver, which *does* work at runtime), and add it to the `combine`.

**B18 — `onAppWidgetOptionsChanged` does async work without `goAsync()`**: `BaryaWidgetProviderBase.kt:33-41` launches a coroutine and returns, so the process can be killed before the update lands. It also re-renders **all** widgets on every resize. Use `goAsync()` the way `onUpdate` does, and update only `appWidgetId`.

**B19 — Settings updates can race**: `DimeRepository.kt:193-195` reads `_settings.value`, transforms it, then writes it back. Two quick toggles can lose one update. Use `_settings.update { transform(it) }` and keep `prev` from inside the lambda.

**B20 — CSV export**: (a) export files pile up in `cacheDir/exports` and are never deleted (`MainActivity.kt:298`); delete old files before writing. (b) A note starting with `=`, `+`, `-` or `@` becomes a spreadsheet formula (CSV injection): prefix such cells with `'`. (c) The export builds the string on the main thread; move it to `Dispatchers.Default`.

**B21 — `clearAllData` leaves state behind**: `DimeDatabase.kt:374` keeps custom categories, and reminders stay scheduled. Decide what "Reset all data" means and make it complete (also reset the passcode? confirm with the product owner).

**B22 — Inexact reminder alarms**: `setAndAllowWhileIdle` can be deferred by many minutes in Doze. That is acceptable for "random time" mode, but for a fixed user-chosen time consider `setWindow` (±10 min) or exact alarms with `SCHEDULE_EXACT_ALARM` and graceful fallback. Also make sure `syncSchedule` (`BaryaReminderScheduler.kt:59`) and `syncFromStoredPrefs` (`:89`) share one code path. Right now two near-duplicate functions compute the trigger, and only one of them knows about random mode.

**B23 — Editing a generated instance into a repeating one is silently ignored**: roots require `templateId == null` (`Models.kt:730`). If the user sets "Repeat" on a generated instance, nothing repeats. Either hide the Repeat control for instances, or clear `templateId` when the user sets a cycle.

### P3 (quality)

- **Q1** The SharedPreferences key strings (`"currency_code"`, `"show_cents"`, …) are duplicated across `DimeRepository`, `BaryaWidgetUpdater` and `BaryaReminderScheduler`. Centralize them in a `SettingsStore` object with a `load(context): AppSettings`. The widget and reminder should call it instead of re-parsing.
- **Q2** User-facing strings are hard-coded in Kotlin and the widget XML ("SPENT TODAY", "Income", notification text, the lock screen). Move them to `strings.xml`, even though the app ships English only (`localeFilters += "en"`).
- **Q3** `widget_income_green` is a neutral color in both themes (`values/widget_colors.xml:9`) and the code overrides it anyway (`BaryaWidgetUpdater.kt:242,301`). Rename it to `widget_secondary_btn_text`, or actually make it green (see §2.4).
- **Q4** The widget colors are duplicated: hex values in `resolvePalette()` (`BaryaWidgetUpdater.kt:56-74`) *and* in `values{,-night}/widget_colors.xml`. Keep one source of truth: `ContextCompat.getColor` on a context with the forced night configuration (`context.createConfigurationContext(config.apply { uiMode = … })`).
- **Q5** Unit tests only cover `DimeAnalytics`. Add tests for B02–B04, B10, `budgetCycleRange` month-end edge cases, and `computeNextReminderTriggerMillis` across DST transitions.
- **Q6** `MainActivity.requestHighRefreshRateDisplayMode` forces the highest refresh mode, which costs battery. Android already picks this per content, so consider removing it or letting the user toggle it.

---

## 2. Widgets — sizing and design fixes

### 2.1 Why the widgets look cramped or clipped (B11)

Provider metadata (`res/xml/widget_quick_log_info.xml`, `widget_insights_info.xml`):
```
minWidth=110dp  minHeight=110dp  maxResizeHeight=110dp
resizeMode=horizontal  targetCellWidth=4  targetCellHeight=2
```
The content height is fixed at the minimum, but the layouts need more than that. Here is the vertical budget, using a line height of about 1.33×sp at font scale 1.0:

| Layout | Stack (top→bottom) | Needed | Available at 110dp (minus padding) |
|---|---|---|---|
| `widget_quick_log.xml` left column | 15 label + 2 + 32 amount + 15 caption + 8 + **42 buttons** | **≈114dp** | 110 − 28 = **82dp** → buttons clipped by ~30dp |
| `widget_insights.xml` left column | 15 + 2 + 29 hero + 6+7 bar + 6+15 subline + 6 + **38 button** | **≈124dp** | **82dp** → button and subline clipped |
| `widget_quick_log_small.xml` | 13 + 1 + 29 + 13 + 32 | ≈88dp | 110 − 24 = 86dp (already overflowing) |
| `widget_insights_small.xml` | same shape | ≈88dp | 86dp |

With the system font at 1.3× (common), every row grows about 30%, and the full layouts lose their buttons completely. The real 2-row height varies by launcher (roughly 110–200dp), which is why the problem appears on some phones and not on others.

Other sizing problems:
1. **The compact/full switch uses only width, with a magic number.** `isCompact()` (`BaryaWidgetUpdater.kt:205-209`) uses `OPTION_APPWIDGET_MIN_WIDTH < 300`. That option is the *portrait* width. A 4×2 widget on a 5-column grid or a small phone can report under 300dp and wrongly get the compact layout, while landscape uses the max width. Height is ignored.
2. **No vertical resize** (`resizeMode="horizontal"`, `maxResizeHeight=110dp`), so the user can't fix the clipping by making the widget taller.
3. **No `minResizeWidth`/`minResizeHeight`**, so the provider's minimum is the same as its default.
4. **`previewLayout` is API 31+ only and there is no `previewImage`**, so the widget picker on API 26–30 shows a generic icon. The preview also contains the hard-coded "DECEMBER INSIGHTS" and "₱0.00", which look wrong 11 months a year and in other currencies.
5. **`initialLayout` is the full layout.** A 2×2 placement flashes the clipped full layout until the first update.
6. **The card corners don't match the system on Android 12+.** The card uses a fixed `22dp` radius and the root lacks `android:id="@android:id/background"`, so launchers can't clip it to the system widget radius.

### 2.2 Recommended size classes

Define three layouts and select them **by available size**, not by a single width threshold:

| Size class | Cells (typical) | Min size (dp) | Layout | Content |
|---|---|---|---|---|
| **S** | 2×1 | ~110×50 | `*_tiny.xml` (new) | One line: amount, plus one round "+" button on the right |
| **M** | 2×2 / 3×2 | ~110×110 | `*_small.xml` (fixed) | Label, amount, one row of buttons (36dp) |
| **L** | 4×2 | ~250×110 | `*_full.xml` (fixed) | Two columns as today, without the caption line |
| **XL** (optional) | 4×3+ | ~250×180 | `*_large.xml` (new) | Adds a 3–5 row recent list or category bars |

**Implementation (API 31+): responsive `RemoteViews`.** The launcher picks the layout itself, with no `isCompact` logic and no re-render on resize:
```kotlin
val views = if (Build.VERSION.SDK_INT >= 31) {
    RemoteViews(mapOf(
        SizeF(110f, 40f)  to buildTiny(...),
        SizeF(110f, 100f) to buildCompact(...),
        SizeF(250f, 100f) to buildFull(...),
        SizeF(250f, 170f) to buildLarge(...)
    ))
} else {
    // API 26–30: pick by the options bundle, using BOTH dimensions and orientation
    pickBySize(manager.getAppWidgetOptions(id), ...)
}
manager.updateAppWidget(id, views)
```
For API 26–30, read `OPTION_APPWIDGET_MIN_WIDTH`/`MAX_HEIGHT` (portrait) and `MAX_WIDTH`/`MIN_HEIGHT` (landscape), take the current orientation into account, and compare against the same thresholds as above.

**Provider metadata (both widgets):**
```xml
<appwidget-provider
    android:minWidth="110dp"  android:minHeight="50dp"
    android:minResizeWidth="110dp" android:minResizeHeight="50dp"
    android:maxResizeWidth="530dp" android:maxResizeHeight="300dp"
    android:resizeMode="horizontal|vertical"
    android:targetCellWidth="4" android:targetCellHeight="2"
    android:initialLayout="@layout/widget_quick_log_loading"
    android:previewLayout="@layout/widget_quick_log_preview"
    android:previewImage="@drawable/widget_quick_log_preview"   <!-- PNG/WebP for API < 31 -->
    android:description="@string/widget_quick_log_desc"
    android:updatePeriodMillis="0"            <!-- rely on data-change pushes + midnight alarm (B08) -->
    android:widgetFeatures="reconfigurable|configuration_optional"  <!-- API 31+/33+, if a config screen is added -->
    android:widgetCategory="home_screen" />
```
(`updatePeriodMillis="0"` is safe only once the midnight alarm from B08 is in place. Until then, keep 1800000.)

### 2.3 Layout fixes (concrete)

For all widget layouts:
- Root: add `android:id="@android:id/background"` (keep your own ID on an inner view for clicks if needed) and `android:clipToOutline="true"`. Set the card radius to `@android:dimen/system_app_widget_background_radius` in a `drawable-v31` variant. Keep 22dp in the default `drawable/`. Inner elements use `system_app_widget_inner_radius`.
- Padding: 16/14dp → **12dp** all around for M, 14dp for L. Android 12+ also supports `@android:dimen/system_app_widget_internal_padding`, which is a good alternative.
- **Delete the caption line** ("Today's spending" repeats "SPENT TODAY"). That saves about 15dp. For the insights widget, merge the budget subline into the heading row, or drop it in M.
- Buttons: 42dp/38dp → **36dp** in L and **32dp** in M. They stay ≥ 48dp touch targets because the whole bottom strip is clickable.
- Hero amount: keep the 24sp *maximum* but auto-size it so long values like "₱1,234,567.89" fit and the row never grows:
  ```xml
  android:autoSizeTextType="uniform"
  android:autoSizeMinTextSize="16sp"
  android:autoSizeMaxTextSize="24sp"
  android:layout_height="30dp"   <!-- fixed height needed for autosize -->
  android:maxLines="1"
  ```
  (XML autosize works in RemoteViews on API 26+.)
- Put the spacer (weight=1) **between** the summary block and the button row (already done), and make the button row `layout_gravity="bottom"` so that, when space runs short, the spacer shrinks before anything clips.
- Use `TextView`s with `android:includeFontPadding="false"` for the labels to recover about 4dp per line.

Expected new L stack: 14 label + 30 amount + 6 + 36 buttons = **86dp**, which fits 110 − 24 = 86dp at 1.0× scale. With auto-size, a 1.3× scale degrades by shrinking the amount instead of clipping the buttons.

### 2.4 Visual design improvements

1. **Use category color and emoji in the rows.** The "●" dots are always black or grey (`BaryaWidgetUpdater.kt:304-305,365-366`). Instead, call `setTextColor(dotId, category.colorHex.toInt())` and prefix the emoji, or show the emoji alone in a 20dp circle tinted with the category color. This matches the in-app Log screen.
2. **Mark income visibly.** Recent income rows already show "+₱…". Color them with a green accent (`#34C759` light / `#30D158` dark) and keep expenses in neutral text.
3. **Budget progress bar color by pace, not only on over-spend.** Compare `progressRatio` with `elapsedPeriodRatio`: under pace → neutral or green, ahead of pace (> +10%) → amber, over → red. The data already exists on `BudgetStatus`.
4. **Fix the copy mismatch.** The empty state "No entries yet today" (`widget_quick_log.xml:206`) appears only when there are **no transactions at all**, while the rows show the last 2 transactions from *any* day. Rename the section "Recent", show the relative date ("Today", "Yest.", "3 Dec") on each row, and use "No transactions yet" for the empty state.
5. **Quick Log M layout:** the "Income" button disappears when income tracking is off. In that case, make "Expense" full-width with a "+" glyph (already handled by weight, so it's fine). Add `contentDescription`s for TalkBack ("Add expense", "Add income").
6. **Insights M layout:** it currently shows only "month spent". If a budget exists, show "₱X left" plus a thin 4dp progress bar instead. That is the most useful number for this widget.
7. **Use Material You dynamic colors (API 31+)** as an opt-in widget theme: `@android:color/system_accent1_100` etc. Keep the monochrome look as the default to match the app.
8. **Preview layouts** (`widget_*_preview.xml`): use neutral sample data ("₱245", "Coffee ☕ ₱120") with no month name, and generate the `previewImage` PNGs from them for API < 31.
9. **Loading layout**: a lightweight `initialLayout` with "—" placeholders, so the first frame never shows fake numbers.
10. **Accessibility:** contrast for `#848388` on white is about 3.9:1 (fails AA for 10–11sp text). Darken the light subtitle to about `#6C6C70` (≥ 4.5:1).

### 2.5 Widget code changes checklist (for the implementing agent)
- [ ] `BaryaWidgetUpdater`: use the singleton DB (B13), materialize recurring before reading (B09), honor "hide amounts" (B07), use consistent past-only budget math (B10).
- [ ] Replace `isCompact()` with responsive `RemoteViews` (API 31+) and a 2-D size picker (API 26–30).
- [ ] `BaryaWidgetProviderBase`: `goAsync()` in `onAppWidgetOptionsChanged`, update only the resized ID, handle the custom midnight action (B08).
- [ ] New layouts: `*_tiny`, `*_large` (optional), `*_loading`, `*_preview`. Fix `*_small` and the full layouts per §2.3.
- [ ] `drawable-v31/bg_widget_card_*.xml` with the system radius. Root `@android:id/background`.
- [ ] Provider XML per §2.2. Add `previewImage` drawables.
- [ ] Move widget strings to `strings.xml`.
- [ ] Manual test matrix: 2×1, 2×2, 3×2, 4×2, 4×3 on a Pixel launcher and one OEM launcher (Samsung One UI); font scale 1.0 / 1.3 / 2.0; light/dark/system; passcode on/off; empty DB; a 9-digit amount.

---

## 3. Recommended features

Grouped by value. **Effort:** S < 1 day, M 1–3 days, L > 3 days. "Hooks" names where the feature plugs into the existing code.

### High value
| # | Feature | Effort | Hooks / notes |
|---|---|---|---|
| F1 | **Backup & restore (JSON export/import, optional Google Drive / SAF)** | M | Extends the CSV export in `MainActivity` (`onExportCsv`). Include categories, budgets, debts, recurring roots and settings (minus the passcode). Matters more because there is no cloud sync. |
| F2 | **CSV import** (from bank exports or other apps) with a column-mapping step | M | Reverse of `DimeAnalytics.exportToCsv`. |
| F3 | **Biometric unlock + auto-lock timeout** | S | `PasscodeLockScreen`. Uses `androidx.biometric`. Pairs with B05/B06. |
| F4 | **Search & filters in Log** (text, category, amount range, date range) | M | `LogScreen.kt`. The `ic_search` and `ic_filter` drawables already exist. |
| F5 | **Budget alerts**: notify at 50/80/100% of a budget, right after a transaction is saved | S | Hook into `OfflineFirstBaryaRepository.saveTransaction` and reuse the `BaryaReminderScheduler` channel (add a second channel "Budget alerts"). |
| F6 | **Bill/subscription reminders** a day before a recurring expense is due | S | Use `buildUpcomingPreviewList`. Schedule per-root alarms or one daily scan. |
| F7 | **Debt due-date reminders** | S | `Debt.dueEpochDay` already exists. Add a daily scan in the reminder receiver. |
| F8 | **Home-screen widget configuration**: choose which budget the Insights widget shows, the theme, and hide amounts | M | `widgetFeatures="reconfigurable"` plus a small config activity. Today the widget always picks the overall budget, or the first one (`BaryaWidgetUpdater.kt:160`). |

### Medium value
| # | Feature | Effort | Notes |
|---|---|---|---|
| F9 | **Accounts / wallets** (Cash, GCash, Maya, Bank) with balances and transfers | L | Needs an `accounts` table and an `account_id` column on transactions. Very relevant for PH users. |
| F10 | **Multi-currency per transaction** with a manual exchange rate | L | Do it together with B16 (minor units). |
| F11 | **Savings goals** ("Emergency fund ₱50k by June") with progress and a widget | M | A new table, shown on the PLAN tab next to budgets and debts. |
| F12 | **Split a transaction / split with friends → auto-creates debts** | M | Reuses `Debt` and `DebtDirection.OWED_TO_ME`. |
| F13 | **Receipt photo attachment** | M | Store in app-private files and add a `photo_uri` column. Exclude it from the CSV. |
| F14 | **Insights upgrades**: month-over-month comparison, average daily spend, "biggest day", category trend lines, year view | M | `InsightsScreen.kt` and `DimeAnalytics.calculateTrendBars`. |
| F15 | **Budget rollover** (carry unused or overspent amounts into the next cycle) | S–M | A flag on `Budget`, used in `calculateBudgetStatus`. |
| F16 | **Quick-add templates / favorites** (one tap: "Jeep fare ₱13") and **Quick Settings tile** + **app shortcuts** (long-press icon) | S | Reuse `LaunchShortcutAction`. Add `shortcuts.xml` and a `TileService`. |
| F17 | **Glance/Material You widget refresh** or a third widget: "Budget ring" 2×2 | M | After the §2 fixes. |

### Nice to have
- F18 Tags (in addition to categories), F19 per-category notes and budgets for income, F20 tablet/foldable two-pane layout, F21 a localization pass (Filipino/Tagalog first; strings must be externalized first, see Q2), F22 an "undo" snackbar after delete (soft-delete column), F23 a Wear OS tile with today's spend, F24 automatic categorization from note history (`AddTransactionSheet` already computes `suggestedNotes`; extend it to suggest the category and amount too).

---

## 4. Suggested execution order

1. **Release blockers & data integrity:** B01, B02–B04 (one DB migration v3→v4 that adds `last_generated_epoch_day` + the debt category + optional `amount_minor`), B13, B15.
2. **Security:** B05, B06, B07, F3.
3. **Widgets:** everything in §2, plus B08, B09, B10, B18.
4. **UX bugs:** B12, B14, B17, B19–B23.
5. **Features:** F1 → F5 → F6/F7 → F4 → F8, then the rest.

Each step should come with unit tests in `DimeAnalyticsTest.kt` (pure logic) and a manual widget test pass (matrix in §2.5).
