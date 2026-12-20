# Changelog

Starting with `1.0.0`, releases use `major.minor.patch` version numbers. [All releases](https://github.com/MeiYongAI/Obelisk/releases)

## 1.1.1 · Battle setups and pre-battle checks

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.1.1/Obelisk-1.1.1.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.1.1)

### Features and improvements

- **Battle setups** Import a setup once to use it across all accounts and worlds on this device. Each account keeps separate automatic assignments and manual selections for Persistent and Isekai.

- **Migration and restore** Upgrading merges existing libraries and keeps setups with the same name but different rules. Restoring a backup replaces assignments and manual selections only for the current account in the selected worlds.

- **Pre-battle checks** Equipped items and slots appear first, followed by details such as condition and energy.

- **Setup list** Removed the panel behind the setup actions. The buttons stay at the bottom as you scroll.

## 1.1.0 · Sign-in, app updates and battle rules

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.1.0/Obelisk-1.1.0.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.1.0)

### Features and improvements

- **Sign-in** The redesigned screen groups account, cookie and web sign-in options and lets you choose a language before signing in. The app now uses the Sky icon.

- **Disclaimer** Open the Disclaimer above About in Settings to read it in the app and return to Settings.

- **Updates** The update dialog shows both versions, the download size and release notes in your language. If you’re up to date, it shows just the result.

### Bug fixes

- **Battle rules** Fixed missed and repeated casts when spell and effect names differ, including Haste, Absorb and several debuffs. New matching conditions check for a missing effect by default. Saved conditions are unchanged.

- **Multiple targets** Hidden effects are now tracked separately for monsters with identical names. Fixed expiry and stack updates when all status slots are full.

## 1.0.9 · Pre-battle checks, status effects and training plans

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.9/Obelisk-1.0.9.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.9)

### Features and improvements

- **Pre-battle checks** Potion counts appear as soon as inventory loads. Equipment and inventory parsing is faster, and condition, energy and repair costs are still checked live.

- **Battle status bar** HP, MP and SP stay at the same height as the enemy count changes. The three potion effects now use the original game icons.

### Bug fixes

- **Training plans** Fixed false warnings about unconfirmed charges or unavailable courses and prices when course names differed in capitalization.

- **Status effects** Added missing translations for potion, scroll and spell descriptions that appeared in English in other languages.

## 1.0.8 · Mail alerts, training plans and navigation

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.8/Obelisk-1.0.8.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.8)

### Features and improvements

- **MoogleMail** The unread badge tracks each account and world separately. The first check records existing unread mail silently. Tap a new mail notification to open the inbox in the right world.

- **Notifications** Manage encounter, training and mail alerts under **Settings → Notifications**. Background mail checks are off by default. When enabled, Android schedules them periodically.

- **Training plans** Changing the target level recalculates the spending limit for the remaining levels. A level already paid for is counted only once.

- **Navigation** The back button stays in place as you enter and leave subpages. Quickly closing a section while it opens reverses the animation of both the arrow and the content.

## 1.0.7 · Battle HUD and multilingual layouts

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.7/Obelisk-1.0.7.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.7)

### Features and improvements

- **Battle HUD** See your build at a glance. If you have a spell damage bonus, the element with the highest bonus appears alongside it, as in “Staff · Wind”. No pop-up or bonus percentage.

- **Narrow screens and larger text** The log button and turn interval now line up with the rest of the HUD. Auto-match and the character overview give scene and setup names the space they need, moving the setup name to the next line when necessary.

- **Languages** Pre-battle supplies and theme options use shorter labels. Purchase confirmations still show full item names. Battle conditions now follow natural Japanese and Korean word order.

- **Website** The home page, gallery and guides now show screenshots from 1.0.7 in all six languages.

## 1.0.6 · Smaller APK and data compatibility

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.6/Obelisk-1.0.6.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.6)

### Features and improvements

- **Download size** The universal APK is about 65% smaller, down from 20.1 MiB to 7.1 MiB. We removed unused code, icons and resources while keeping all four CPU architectures and all six interface languages.

- **Upgrades and backups** Install the update over your existing app without uninstalling it. Battle history, battle progress and equipment data use the same formats. Backups for one or both worlds still work.

## 1.0.5 · Training plans, cross-world mail and battle configurations

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.5/Obelisk-1.0.5.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.5)

### Features and improvements

- **Training plans** Set a target level and confirm the spending limit to continue training one level at a time in the background. Notifications show progress. Training stops if funds run short, the next level would exceed the budget or a charge cannot be confirmed.

- **Mail** Pick a recent recipient, enter quantities and unit prices, then review subtotals and the cash-on-delivery amount. With “Collect in Persistent”, a payment request with 1 C attached goes out in Persistent first. A second message delivers the items in Isekai without a charge. Each message incurs postage.

- **Battle configurations** View and change scene bindings for the current persona and equipment set in the character overview. After applying a configuration manually, resume automatic matching at the top of the configuration list.

- **Item icons** Distinct portraits for 34 figurines make them easier to identify in the market, mail attachments, shrine and battle results.

- **Page performance** Reduced repeated work when parsing the Monster Lab, abilities and mail composition pages.

### Bug fixes

- **Battle logs** View and export all entries recorded during the current battle, not just the last 100.

- **Rule editor** Enemy status choices no longer include spell names, so the `Imperiled` status is distinct from the `Imperil` spell.

- **Text fields** Fixed an issue where the bottom action bar could cover the focused field when the keyboard opened.

## 1.0.4 · Pre-battle checks, battle statistics and backups for both worlds

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.4/Obelisk-1.0.4.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.4)

### Features and improvements

- **Pre-battle checks** Check supplies and equipment in the challenge start window. Buy potions or repair gear before confirming the battle.

- **Battle statistics** Filter the new statistics page by date and battle mode. Review stamina use, grouped loot and individual results. Delete one record or all filtered results.

- **Battle logs** Enable log saving in Settings. Export live or saved logs as TXT files. Items now show icons and equipment names use quality colors.

- **Backup and restore** Manage battle records, configurations and bindings, monster gifts and display preferences for both worlds on one page. Use local JSON files or WebDAV and preview each backup before restoring it.

- **Latency** Test the site connection next to the visit button to see a color-coded result in milliseconds.

### Bug fixes

- **Random encounters** Encounters now count toward statistics and show a results page. Back returns to the page where you started the encounter. Reminders now use a bell icon.

- **Display and translations** Fixed the gesture navigation area clipping statistics and the layout shifting when opening results with a log. Completed Chinese translations for crystals, Soul Fragments, damaged equipment and partial parries. Unified equipment names and colors. Vector pony examples have smoother edges in dark mode.

## 1.0.3 · Smoother battle turns and a floating window fix

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.3/Obelisk-1.0.3.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.3)

### Features and improvements

- **Battle turns** Obelisk processes battle results faster and does less layout work when monster resource bars change, reducing the pause between actions.

### Bug fixes

- **Floating battle window** Fixed duplicate floating windows. Tapping Full screen returns you to Obelisk and removes the floating window. Only when you switch away again does a single draggable window reappear at its last position.

## 1.0.2 · Battle screen and face-triggered auto-battle

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.2/Obelisk-1.0.2.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.2)

### Features and improvements

- **Battle screen** Monster cards show health, mana and spirit together. Status effects no longer change card height. Face detection status and the cancel button now appear in the top bar.
- **Start auto-battle on face detection** Enable this in Settings → Battle to start each round, including the first, when the front camera detects one face. Background detection has its own switch. Both are off by default. Camera images are never saved or uploaded.

### Bug fixes

- **Cooldowns** Skill, spell and item cooldowns now carry over to the next round in both the quick bar and action panels. Starting a round does not consume a turn.

## 1.0.1 · Random encounter and Dawn detection fixes

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.1/Obelisk-1.0.1.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.1)

### Features and improvements

- **Sign-in** Encounter checks now tell you when E-Hentai requires you to sign in again.

### Bug fixes

- **Random encounters** Fixed missed encounters after the cooldown ended. The app now recognizes more battle link formats.
- **Dawn** Fixed an issue where the app could miss Dawn if the event did not appear on the first load of the news page.

## 1.0.0 · Equipment upgrade simulator and battle improvements

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.0/Obelisk-1.0.0.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.0)

> **Upgrading from a date-based version?** Download the APK manually and install it over the existing app. No uninstall is needed.

### Features and improvements

- **Equipment** Preview upgrades and charm changes alongside stat changes, material requirements, costs and estimated damage.
- **Sharing** Equipment names are color-coded by part. Copy a plain link or an HVUT forum link.
- **Battle** Monster borders and numbers now match the colors on the game website.
- **RiddleMaster** Rotate or zoom the image and adjust contrast and sharpness.

### Bug fixes

- **Random encounters** Fixed missed encounters when the entry link opens a pop-up window.
- **Stats** Fixed missing values in the character attribute form and equipment stats.

## 2026.12.16 · Battle fix and performance improvements

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.16/Obelisk-2026.12.16.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.16)

- Fixed a battle stall that prevented you from targeting the tenth monster when it was the last one left.
- **Abilities → Learn** now loads several categories at once to reduce waiting time.
- Switching between Standard, Vivid and Muted color styles is faster.

## 2026.12.15 · First stable release

[Download the Android APK](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.15/Obelisk-2026.12.15.apk) · [Release notes and checksum](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.15)

- Download and verify updates in the app, then confirm installation in Android.
- [Download JPX defaults and Isekai two-handed setups](configs.md)
- Switch between Persistent and Isekai, manage attributes, abilities and equipment, and review market orders.
- Connect conditions, logic and actions on the canvas. Reorder or disable individual rules and match setups by persona, gear set and mode.
- Control this round from notifications or the floating panel. Review damage, turns, income and expenses after battle.
- Customize theme colors, navigation and dark mode. Choose English, Simplified Chinese, Traditional Chinese (Taiwan or Hong Kong), Japanese or Korean.
- **Guides** · [Create a setup](battle.md) · [Staff builds](staff.md) · [Generate a setup with AI](ai-guide.md)

## November 26, 2026

- Switch pages faster and keep navigating while a refresh is running or after it fails. [Commit](https://github.com/MeiYongAI/Obelisk/commit/94752b8)

## November 24, 2026

- Refined spell targeting and shortened the wait between automatic actions. [Commit](https://github.com/MeiYongAI/Obelisk/commit/074244d)
- Rounds can update on the current page with fewer reloads. [Commit](https://github.com/MeiYongAI/Obelisk/commit/d702aed)

## November 23, 2026

- Simplified browsing ability categories, unlocking and upgrading on phones. [Commit](https://github.com/MeiYongAI/Obelisk/commit/d728824)
- Open the page picker directly from bottom navigation. [Commit](https://github.com/MeiYongAI/Obelisk/commit/07f2024)
