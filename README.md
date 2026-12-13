# Barya (₱)

> **Barya** is a fast, minimalist, 100% offline **Budget, Expense & Debt Tracker** for Android — crafted as a 1:1 native Android counterpart to [Dime](https://github.com/rarfell/dimeApp), optimized for **90Hz/120Hz+ displays**, and built with **Kotlin**, **Jetpack Compose (Material 3)**, and **SQLite**.

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-4285F4?logo=jetpackcompose&logoColor=white)
![Privacy](https://img.shields.io/badge/Privacy-100%25%20Offline%20%C2%B7%20Zero%20Permissions-000000)

---

## Description

**Barya** (*Tagalog for "coins / small change"*) brings clean, distraction-free personal finance tracking to Android with Philippine Peso (`₱`) defaults, multi-currency support, dual-tone tabular typography, OLED-true dark mode, budgets with daily safe-spend pacing, and two-way debt tracking (**They Owe Me** & **I Owe**) — all in a ~2 MB R8-minified APK with **zero internet permissions**, **zero ads**, and **zero trackers**.

---

## Key Features

### 1. Minimalist Ledger (`Log`)
- **Interactive Hero Summary**: Tap to cycle between **Spent**, **Earned**, and **Net total** across `Today`, `This Week`, `This Month`, `This Year`, or `All Time`.
- **Instant Search & Filters**: Filter logs by category, timeframe, transaction type, recurring templates, or upcoming scheduled entries.
- **Recurring & Upcoming Logs**: Automatic recurring generation (`Daily`, `Weekly`, `Monthly`, `Yearly`) with a dedicated `UPCOMING` preview section.
- **Fast Custom Keypad**:
  - Supports both **Type 1 (Shift Cents)** and **Type 2 (Decimal Point)** number entry modes.
  - Built-in **`÷ × − + =` inline calculator bar** for splitting bills on the fly.
  - Horizontal swipe on the amount display to toggle between **Expense** and **Income**, plus smart note autocomplete chips.

### 2. Visual Analytics (`Insights`)
- **Floating Period Stepper**: Step backward and forward across weeks, months, or years (`< December 2026 >`).
- **Spending & Income Trend Charts**: Custom Canvas bar charts with compact value labels and dashed period-average reference lines.
- **Interactive Donut Breakdown**: Tap any ring slice or category card to inspect exact category totals, percentages, and top transactions.

### 3. Budgets & Two-Way Debt Tracker (`Plan`)
- **Overall & Category Budgets**: Weekly or Monthly limits with custom **Starts on / Ends on** cycle boundaries (choose any day of the month `1`–`31` with automatic short-month clamping, or any day of the week `Mon`–`Sun`), elapsed-time pace tick marks, over-budget badges, and live **safe-to-spend per day** calculations.
- **Two-Way Debt Tracker (`They Owe Me` & `I Owe`)**:
  - Track both **other people's debt** (*They Owe Me*) and **your own debt** (*I Owe*) with an instant **Net Debt Position** summary card.
  - Filter by `Active`, `They Owe Me`, `I Owe`, or `Settled`, with 1-tap quick chips for recurring contacts and optional due dates with overdue alerts.
  - Record partial repayments (`50%` or custom amount) or `Settle` / `Reopen` in one tap.
  - Optional **"Also log in Transactions"** switch to automatically mirror loans and repayments into your expense/income ledger.

### 4. Clean Settings, Customization & Privacy
- **Structured Hierarchy**: Clean 4-section root (`General`, `Appearance & Feel`, `Reminders`, `Privacy & Data`) with dedicated drill-down sub-pages for `Categories`, `Ledger & Input`, and `Display & Feedback`.
- **Budget Reminder Notifications**: Daily check-in notification at a chosen time or a **random time each day** (9:00 AM–8:59 PM), with quick actions to set a budget or log an expense.
- **Two Home-Screen Widgets**: **Quick Log** (today's spending + 1-tap Expense/Income) and **Insights** (monthly spend, budget pace bar, and top categories).
- **Multi-Currency**: `PHP (₱)`, `USD ($)`, `EUR (€)`, `GBP (£)`, `JPY (¥)`, `SGD (S$)`, `AUD (A$)`, and `KRW (₩)`.
- **Themes & Typography**: Light (`#FFFFFF` / `#F6F6F6`), OLED-Black Dark (`#000000` / `#2C2C2E`), or System theme; bundled **Rounded (`Allo`)**, **Atkinson Hyperlegible**, or **System Sans** fonts.
- **Security & Portability**: Optional 4-digit **App Lock (PIN)** and 1-tap **CSV Export**.

### 5. Engineered for High-FPS (90Hz / 120Hz+) Screens
- Requests the display panel's highest native-resolution refresh rate in `MainActivity`.
- **SQLite Write-Ahead Logging (`WAL`)** with all database and `SharedPreferences` I/O serialized off the main thread (`Dispatchers.IO`) and analytics computed on `Dispatchers.Default`.
- Compose compiler stability configuration (`compose_stability.conf`), flattened `LazyColumn` row recycling with `contentType`s, `O(1)` entity lookups, and GPU draw-phase (`graphicsLayer`) spring press feedback with zero recomposition overhead.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin `2.2` (Java 17 bytecode target) |
| **UI** | Jetpack Compose + Material 3 (`Compose BOM 2026.02.01`), Edge-to-Edge |
| **Architecture** | Single-Activity MVVM (`DimeViewModel` + reactive `StateFlow` + `OfflineFirstBaryaRepository`) |
| **Persistence** | Native Android `SQLiteOpenHelper` (WAL mode, zero ORM overhead) + `SharedPreferences` |
| **Build & Shrinker** | Android Gradle Plugin `9.5.2`, Gradle `9.6`, R8 code shrinking & resource shrinking (~2.0 MB release APK) |

---

## Project Structure

```text
app/src/main/
├── java/com/dime/tracker/
│   ├── MainActivity.kt               # Edge-to-edge host, 120Hz display mode, custom bottom bar & PIN lock
│   ├── DimeViewModel.kt              # Reactive UI state pipeline (Budgets, Debts, Ledger, CSV export)
│   ├── data/
│   │   ├── DimeDatabase.kt           # SQLite WAL database (categories, transactions, budgets, debts)
│   │   └── DimeRepository.kt         # Off-main-thread repository implementation
│   ├── model/
│   │   └── Models.kt                 # Immutable domain models, 24-color palette & pure analytics engine
│   ├── reminders/
│   │   ├── BaryaReminderScheduler.kt # Daily/random budget-check notification & alarm scheduling
│   │   └── BaryaReminderReceiver.kt  # Alarm, boot & time-change receiver
│   ├── widgets/
│   │   ├── BaryaWidgetUpdater.kt     # Shared RemoteViews renderer for both widgets
│   │   ├── QuickLogWidgetProvider.kt # Quick Log widget (today's spend + 1-tap log)
│   │   └── InsightsWidgetProvider.kt # Insights widget (budget pace + top categories)
│   └── ui/
│       ├── components/
│       │   └── CommonComponents.kt   # Charts, number pad, budget meters & draw-phase press modifiers
│       ├── screens/
│       │   ├── LogScreen.kt          # Ledger hero summary, search, filters & flattened transaction list
│       │   ├── AddTransactionSheet.kt# Custom modal keypad, inline calculator & category creation
│       │   ├── InsightsScreen.kt     # Trend bar chart, interactive donut chart & floating period stepper
│       │   ├── BudgetsScreen.kt      # Plan tab: Overall/Category Budgets + Two-Way Debts tracker
│       │   └── SettingsScreen.kt     # 4-section Settings root + Categories / Ledger / Display sub-pages
│       └── theme/
│           └── Theme.kt              # Light & OLED-Black color tokens, typography & reduced-motion support
└── res/
    ├── drawable/                     # Vector iconography & 3D metallic Peso (₱) adaptive launcher icon
    └── font/                         # Bundled Allo Rounded & Atkinson Hyperlegible Next font families
```

---

## Getting Started

### Prerequisites
- **Android Studio** (Meerkat / Ladybug or newer) with **JDK 17+**
- **Android SDK 37** (`minSdk = 26`, Android 8.0+)

### Run Unit Tests & Build Release APK

```powershell
# Windows (PowerShell)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat testDebugUnitTest assembleRelease
```

```bash
# macOS / Linux
./gradlew testDebugUnitTest assembleRelease
```

The minified release APK is generated at:
```text
app/build/outputs/apk/release/app-release.apk
```

### Install via ADB
```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

---

## Credits & Inspiration

Visual design language and core expense-tracking workflows are inspired by [**Dime**](https://github.com/rarfell/dimeApp) by [Rafael Soh](https://github.com/rarfell). Rebuilt natively from scratch for Android in Kotlin & Jetpack Compose as **Barya**.
