<div align="center">

<h1><img src="https://raw.githubusercontent.com/mjmedina-dev/barya/assets/barya-logo.png" alt="Barya logo" width="36" height="36" align="top" /> Barya</h1>

### Know your money, down to the last coin.

A fast, minimalist, 100% offline **Budget, Expense & Debt Tracker** for Android — built for people who just want to track their money without ads, subscriptions, or sign-ups.

<a href="https://github.com/mjmedina-dev/barya/releases/latest"><img src="https://raw.githubusercontent.com/mjmedina-dev/barya/assets/barya-download.png" alt="Download the APK: free, Android 8.0 or later, about 2.5 MB" width="250" /></a>

[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#download)
[![Privacy](https://img.shields.io/badge/100%25%20Offline-Zero%20Ads-111111?style=for-the-badge)](#what-you-can-do-with-barya)

<br />

<img src="https://raw.githubusercontent.com/mjmedina-dev/barya/assets/barya-preview.png" alt="Barya's screens: the log, weekly insights, budgets, debts, savings goals and the Coastal theme" width="100%" />

**[▶ Watch the 30-second demo video](https://github.com/mjmedina-dev/barya/releases/download/v25.21.11.9/barya-teaser-30s.mp4)** (recorded on an earlier version)

</div>

---

## Why Barya?

Most finance apps either lock basic features behind a monthly subscription, bombard you with ads, or require an account just to log a ₱155 coffee.

**Barya** (*Tagalog for "coins / small change"*) keeps personal finance simple, fast, and completely yours. Everything stays on your phone, opens instantly, and weighs only ~2.5 MB.

---

## What You Can Do with Barya

- **Log expenses in seconds** — Tap, type the amount on a fast custom keypad (with a built-in calculator for splitting bills), and you're done. Supports recurring bills and upcoming subscription reminders.
- **Know what's safe to spend today** — Set weekly or monthly budgets on your own payday cycle and see your exact **daily safe-to-spend** amount update automatically.
- **See where your money actually goes** — Clean category breakdowns and visual spending trends across days, weeks, months, or years.
- **Never forget who owes you** — Built-in two-way debt tracker for **They Owe Me** and **I Owe**, complete with partial payments, due dates, and one-tap settle.
- **Save toward your goals** — Set a target and an optional date, add money as you go, and see how much is left.
- **Track money you manage for others** — Mark an account as *Managed* (class funds, rent collections, family money) to keep it apart from your own totals, budgets and Net Worth. Borrow from it and Barya records what you owe it back.
- **Make it yours** — Switch between Light, OLED Dark, Pink and Coastal themes, with an app icon to match. Customize categories with emojis and colors, pick from 8 currencies (`₱`, `$`, `€`, `£`, `¥`, `S$`, `A$`, `₩`), and add home-screen widgets for quick logging.
- **Get started in a minute** — Try logging, insights and budgets right on the welcome screens, then set up your theme, accounts and categories.
- **Private by design** — No account required. No ads. No trackers. **Zero internet permission.** Protect your ledger with a 4-digit PIN lock (with fingerprint or face unlock), and back up or export your data to CSV anytime.

---

## Download

1. Go to the [**Latest Release**](https://github.com/mjmedina-dev/barya/releases/latest).
2. Download `Barya-v25.21.11.13.apk` (~2.8 MB).
3. Open the file on your Android phone (Android 8.0+) to install. If Android asks, allow your browser or file manager to install apps.

**Updating from v25.21.11.11 or v25.21.11.12?** Install the new APK over the app you have. Your data stays.

**Updating from v25.21.11.10 or older?** Those versions were signed with a different key, so Android won't install the new one over them. In Barya, open **Settings → Back Up** and save the file somewhere outside the app, uninstall Barya, install the new version, then use **Settings → Restore From Backup**. Your theme, PIN and reminders are not in the backup, so set those again.

---

## Building from Source

```bash
# macOS / Linux
./gradlew assembleRelease

# Windows (PowerShell)
.\gradlew.bat assembleRelease
```

---

## Credits & License

Barya's look is inspired by [**Dime**](https://github.com/rarfell/dimeApp) by [Rafael Soh](https://github.com/rarfell).  
Barya is free and open-source software licensed under the **GNU General Public License v3.0** (see [LICENSE](LICENSE)). The bundled fonts are licensed under the SIL Open Font License 1.1 (see [`licenses/`](licenses/)).
