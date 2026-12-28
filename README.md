# Hisab

A quiet finance tracker for Android. It reads your bank messages and statements, tells you what's left to spend, and reminds you when you haven't synced for a while.

Everything stays on the phone. The app doesn't have Android's internet permission, so it can't send your data anywhere.

![Home, where the money went, the running total, and one category](docs/screens-light.webp)

![Choosing which accounts to track, and what gets left out](docs/screens-accounts.webp)

![The same app in the dark tea green theme](docs/screens-dark.webp)

![Setting up in three short steps](docs/screens-setup.webp)

Everything shown in these pictures is made up.

## What it does

**Getting started**
- A short guided setup: bring in your payments, set a monthly limit, turn on reminders. Any step can be skipped

**Tracking**
- Add spending, income and transfers by hand, with accounts, categories and notes
- Search and filter by shop, amount, date, type, category or account

**Syncing**
- Reads payment messages from Indian banks, cards and wallets. It skips OTPs, offers, due dates, payment requests and failed payments
- Imports statements from Excel (`.xlsx` and old `.xls`), CSV and PDF, including PDFs locked with a password
- Lets you choose which accounts to track, combine a debit card with its account, and ignore the rest
- Leaves out messages that aren't everyday money, such as TDS, deposits, loans and companies confirming a payment, and says why
- Counts money moved between your own accounts as a transfer, not as spending and income
- Shows what it found before saving, and lets you fix the columns if a file has an unusual layout
- Recognises the same payment in a message and a statement, so it isn't added twice
- Keeps a history of every sync, and any recent one can be undone
- Works without message permission too: paste a bank message, or share one to Hisab

**Reminders and alerts**
- "Not synced for 4 days", with how many transactions are waiting. You choose after how many days, how often and at what time
- Budget levels you set for each budget, such as 50, 80 and 100%
- Early warning when you're heading over budget, a daily limit, large payments, upcoming bills and a weekly summary

**Cost analysis**
- A ring of where the money went, with every category opening to its trend, places and payments
- The running total against last week, month or year, and money in beside money out
- What each of the last six weeks, months or years was made of, in your categories' own colours
- All of it for one account or for all of them
- What changed, top places, spending by weekday, and where the month is heading
- Regular costs and subscriptions, found from your payments, with what they add up to in a year

**Make it yours**
- Five colour themes, your wallpaper's colours, light, dark or pure black
- Choose what the home screen shows and in what order
- Months that start on payday, weeks that start on any day, financial years
- Any currency sign, lakh or million grouping
- Your own categories, icons, accounts and sorting rules
- Any colour for any category, from 24 ready-made ones or mixed yourself, used everywhere that category appears
- App lock, hidden amounts, backup and restore, CSV export

## Install

Download the APK from [Releases](https://github.com/gourav221b/finance-tracker-android-app/releases). Needs Android 8.0 or newer.

Android is strict about apps from outside the Play Store that ask to read messages, so you may meet two checks.

**1. Play Protect may block the install.** In India and some other countries, it blocks apps that ask for message access when they're installed from a browser, chat app or file manager. Installing over USB is the dependable way:

```
adb install hisab-1.3.0.apk
```

**2. On Android 15 and newer, the SMS permission may be greyed out.** Open the phone's Settings, then Apps, then Hisab. Tap the three dots, choose **Allow restricted settings**, and then allow SMS under Permissions.

## Build it

You need JDK 17 and the Android SDK (API 35).

```
./gradlew testDebugUnitTest     # tests
./gradlew assembleDebug         # an APK for trying things out
./gradlew assembleRelease       # the small, optimised APK
```

The release APK is unsigned unless there's a `keystore.properties` file in the project folder:

```
storeFile=hisab-release.jks
storePassword=...
keyAlias=hisab
keyPassword=...
```

Both files are ignored by git. Keep the keystore safe, because Android only installs an update signed with the same key.

## How it's put together

Kotlin, Jetpack Compose, Room and WorkManager, in one module.

| Folder | What's in it |
| --- | --- |
| `core` | Message, spreadsheet and statement reading, duplicate matching, budgets and insights. Plain Kotlin with no Android code, and covered by tests |
| `data` | Database, settings, backup |
| `sync` | The message inbox, files, notifications, background work |
| `ui` | Screens and theme |

To support another bank's wording, add the message to `SmsParserTest` and adjust the patterns in `SmsParser`.

## Credits

Set in [Anek Latin](https://github.com/EkType/Anek) by Ek Type, under the SIL Open Font License (`licenses/AnekLatin-OFL.txt`). PDF reading by [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android), Apache License 2.0.
