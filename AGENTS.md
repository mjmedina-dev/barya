# Barya (Android): guide for AI agents

Read this first. It explains what the app does, where everything is, and what must not break. It is written for any AI agent. If the code and this file disagree, the code is right: fix this file in the same change.

## In short

- **What:** an offline budget, expense and debt tracker for Android 8.0+. No account, no ads, and **no internet permission**.
- **Stack:** Kotlin, Jetpack Compose, hand-written SQLite. One Gradle module, `:app`. No Room, no Hilt, no navigation library.
- **Ids:** the code's package is `com.dime.tracker` (a historic name, leave it). The app id is `com.barya.tracker`. Debug builds install beside it as `com.barya.tracker.debug`.
- **Version:** `versionCode` and `versionName` in `app/build.gradle.kts`.
- **Sister project:** `../Barya-PWA-main` is the same app for iPhone. Money rules and the backup format must stay the same in both.
- **License:** GPL-3.0. Keep the "Adapted from Dime" comments.

## Find code fast

This project is mapped by CodeGraph (`.codegraph/`). Use it before searching or reading whole files:

- As a tool: `codegraph_explore` with a symbol or a question.
- In a shell: `~/.local/bin/codegraph explore "calculateBudgetStatus"`.

If neither works, use the tables below and normal search.

## Commands

Needs a JDK (use 21) and the Android SDK. `local.properties` says where the SDK is.

```bash
./gradlew testDebugUnitTest     # logic tests, no phone needed
./gradlew assembleDebug         # test app, installs beside the real one
./gradlew assembleSmooth        # test app at release speed: use it to judge animation
./gradlew assembleRelease       # the real app, shrunk by R8
```

One test class: `./gradlew testDebugUnitTest --tests '*DebtLedgerTest'`

Release signing reads `keystore.properties` (not in Git). Never print, copy or commit it or the key. Losing the key means users can't update.

## How it fits together

```
Screens (Compose)  ->  DimeViewModel  ->  BaryaRepository  ->  DimeDatabase (SQLite)
      ^                     |                                  SettingsStore (preferences)
      +---- StateFlow ------+
                            uses DimeAnalytics and DebtLedger (pure rules, no Android, tested)

Widgets, reminders and the Quick Settings tile use the same database and SettingsStore.
```

1. A screen calls a function on `DimeViewModel`.
2. The view model works out the change with `DimeAnalytics` or `DebtLedger`, then calls the repository.
3. `OfflineFirstBaryaRepository` runs every read and write one at a time on one background lane, reloads its lists and refreshes the widgets.
4. New lists flow back through `uiState` and the other `StateFlow`s, and the screens redraw.

## Where things are

Paths are under `app/src/main/java/com/dime/tracker/`.

| To work on | Open |
| --- | --- |
| App start, tabs, tab bar, PIN lock screen, opening from widgets and shortcuts | `MainActivity.kt` |
| Actions and screen state | `DimeViewModel.kt` |
| Data types, money formatting, budgets, insights, repeating entries, CSV | `model/Models.kt` (`DimeAnalytics` holds the rules) |
| Debts and the entries linked to them | `model/DebtLedger.kt` |
| Repeating series edits and hand-offs | `model/Series.kt` |
| Tables, migrations (v17), queries | `data/DimeDatabase.kt` |
| Saving and loading | `data/DimeRepository.kt` |
| Accounts, goals, transfers (types) | `data/AccountsAndGoals.kt` |
| Settings | `AppSettings` in `model/Models.kt`, saved by `data/SettingsStore.kt` |
| Backup file (formats 1–4) | `data/BackupCodec.kt` |
| Automatic daily backup (SAF folder) | `data/AutoBackup.kt` |
| Themes, colours | `ui/theme/Theme.kt` |
| Shared controls: sheets, menus, forms, dialogs, calendar | `ui/dime/` |
| Number pad, amount text, cards, meters | `ui/components/CommonComponents.kt` |
| Fitting small or zoomed-in screens | `ui/FitScreen.kt` |
| Home-screen widgets | `widgets/` (`WidgetPainter` draws them as a picture) |
| Alarms and notifications | `reminders/` (`BaryaReminderScheduler` owns every alarm) |
| "Buy Me a Coffee" pop-up: when it shows, what it says | `model/CoffeeReminder.kt`, `data/CoffeeStore.kt`, `ui/screens/CoffeeDialogs.kt` |
| App icon that follows the theme | `AppIconSwitcher.kt` and the aliases in `AndroidManifest.xml` |

## Screens and features

| Screen | File in `ui/screens/` | Purpose |
| --- | --- | --- |
| Log | `LogScreen.kt` | Entries by day, totals for a period, search, coming entries |
| Add / edit entry | `AddTransactionSheet.kt` | Amount pad with calculator, category, date, account, repeating |
| Insights | `InsightsScreen.kt` | Spending charts and category shares by period |
| Plan | `BudgetsScreen.kt` | Three parts: budgets, debts, goals. Also the budget and debt editors |
| Goals (in Plan) | `GoalsSection.kt` | Savings targets, money in and out, history |
| Accounts | `AccountsSection.kt`, `AccountPage.kt` | Wallets, cards, banks, managed money, account history, Match Balance, transfers |
| Settings | `SettingsScreen.kt` | Theme, currency, lock, reminders, categories, automatic & manual backup, CSV, Advanced sub-page, erase |
| Welcome | `WelcomeScreen.kt`, `WelcomePictures.kt`, `ThemePage.kt` | First launch: try it, pick a theme, set up accounts and categories |

## Money rules that must stay true

- **Amounts are `Double`.** Always pass results through `DimeAnalytics.roundToCents`.
- **Dates are epoch days** (whole days since 1970), not timestamps. An entry dated in the future does not count until its day comes.
- **An account stores its starting balance.** What the user sees is that plus income, minus spending, plus or minus transfers up to today (`accountNetFlows`). Never save the shown balance as the starting one.
- **A transfer is neither spending nor income.**
- **Managed accounts** (`isHeld`) hold someone else's money. They stay out of the user's totals, budgets and insights unless included.
- **Decide what counts as the user's own spending with `isOwnEntry` only.** It handles loans, hidden accounts, managed money and spending borrowed from a managed account. Don't write a second version.
- **A debt and its entries change together** through `DebtLedger`, which returns a `LedgerChange` saved in one step. Never edit one without the other.
- **A debt can be made of several entries** (`DebtPart.ORIGIN`): what was borrowed, and expenses added to it from the same managed account. Use `Ledger.originOf` for the one it began with.
- **Repeating debts and series:** only the newest debt of a repeating series holds `debt.repeat`; `DebtLedger.repeatsDue` materializes due repeating entries and debts together. A repeating "They Owe Me" debt (`inSeries = true`) counts as lent in budgets only when its `ORIGIN` entry was logged leaving. Editing or deleting a repeating entry goes through `Series` (`SeriesScope.THIS` / `LATER`).
- **Payday & daily numbers:** `RepeatCycle.TWICE_MONTHLY` and `BudgetPeriod.TWICE_MONTHLY` run on two days 15 days apart (`1..15` and `+15`, clamped in short months). `BudgetStatus.scheduled` sets aside future entries, coming repeating charges and coming repeating loans; `dailySafeAllowance` and `leftToday` account for `scheduled`.
- **System categories** (`DEBT`, `HELD`) are found by `systemKey`, not by name. They can be renamed. Non-system built-in categories can be edited or deleted (moving existing entries to another category of the same type).
- **The PIN is stored only as a salted hash.** It is never in a backup.

## Recipes

**Add a setting:** `AppSettings` → load and save in `SettingsStore` → `SettingsScreen` → `BackupCodec` if it should be backed up → the web app.

**Add a database column:** raise `DB_VERSION` → add it to `CREATE TABLE` → add an `if (oldVersion < N)` step in `onUpgrade` → read and write it → `BackupCodec`. Never change an old step: people update from old versions. Test a new install and an update.

**Change the backup format:** raise its version only when an older app would restore it wrongly. Old backups must still restore. Change the web app's `src/backup.ts` at the same time.

**Change a money rule:** change `DimeAnalytics` or `DebtLedger`, add a test, then make the same change in the web app's `src/analytics.ts` or `src/debtLedger.ts`.

**Add a screen or control:** look in `ui/dime/` first and reuse it. Take colours from the theme, and check all four: Light, Dark, Pink, Coastal.

**Release:** raise both version values → tests → `assembleRelease` → install over the old version on a phone and check the data is still there → update the README's file name.

## Traps

- `ACTION_DATE_CHANGED` never reaches the manifest on Android 8+. Midnight is handled by an alarm.
- Exactly one launcher alias may be enabled. The icon is switched when the app goes to the background, because some launchers close it otherwise.
- Always get the database with `DimeDatabase.get(...)`. A second helper causes locking errors.
- Debug builds of Compose stutter whatever the code does. Judge speed with `assembleSmooth`.
- Release builds are shrunk by R8, so check a release build after adding a library.
- Don't add the internet permission or any tracking. "Zero internet" is a promise to users.

## Tests

`app/src/test/`: `DimeAnalyticsTest` (formatting, budgets, periods), `DebtLedgerTest`, `HeldAccountTest` (managed money), `MoneyFlowTest`, `TransfersGoalsAndDebtsTest`, `RepeatingAndForecastTest`, `AmountsAndAccountsTest`, `CoffeeReminderTest`, `SeriesTest`, `RepeatingDebtTest`, `LeftToSpendTest`, `UsualEntriesTest`. There are no screen tests, so check screens on a phone.

## Before saying it's done

1. The tests pass. If they could not run (no JDK), say so plainly.
2. A money rule or backup change was also made in the web app, or the user was told it still needs it.
3. This file still matches the code.
4. Commit or push only when the user asks.
