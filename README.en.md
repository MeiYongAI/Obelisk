<p align="center">
  <img src="site/assets/obelisk.svg" alt="" width="88" height="88">
</p>
<h1 align="center">Obelisk</h1>
<p align="center">Unofficial HentaiVerse client for Android</p>
<p align="center"><a href="README.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文（台灣）</a> · <a href="README.zh-HK.md">繁體中文（香港）</a> · <strong>English</strong> · <a href="README.ja.md">日本語</a> · <a href="README.ko.md">한국어</a></p>
<p align="center">
  <a href="https://meiyongai.github.io/Obelisk/en/">Home</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/releases/latest">Download APK</a> ·
  <a href="https://meiyongai.github.io/Obelisk/en/screenshots/">Screenshots</a> ·
  <a href="docs/en/quick-start.md">Quick start</a> ·
  <a href="docs/en/battle.md">Create a battle setup</a> ·
  <a href="docs/en/configs.md">Battle setup library</a> ·
  <a href="docs/en/ai-guide.md">AI Skill</a> ·
  <a href="docs/en/CHANGELOG.md">Changelog</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/issues/new/choose">Report an issue</a>
</p>

Obelisk is an unofficial HentaiVerse client built with Kotlin and Jetpack Compose for Android phones and tablets. Switch between Persistent and Isekai, manage your character, gear and market orders, and play manually or run your own rules for the current round.

<p align="center">
  <img src="docs/images/en/battle-start.webp" alt="Pre-battle checks" width="23%">
  <img src="docs/images/en/battle.webp" alt="Battle screen" width="23%">
  <img src="docs/images/en/report.webp" alt="Battle results" width="23%">
  <img src="docs/images/en/battle-history.webp" alt="Battle statistics" width="23%">
</p>

## Get started

Install the [latest APK](https://github.com/MeiYongAI/Obelisk/releases/latest) on Android 8.0 (API 26) or later.

1. Sign in and pick a world. Open **Character**, **Bazaar** or **Battle**.
2. Go to **Settings → Battle → Battle setups**. Create a setup or import the [starter file](https://meiyongai.github.io/Obelisk/en/downloads/starter.obelisk.json).
3. Check rule order and available items, then tap **Apply**. By default, tap **Auto** each round. Enable **Settings → Battle → Start auto-battle on face detection** to start as soon as the front camera detects one face each round, including the first. Complete verification yourself.

## [Guides and examples](docs/en/README.md)

| Task | Guide |
| --- | --- |
| Install, sign in and set up network and background controls | [Quick start](docs/en/quick-start.md) |
| Connect conditions to actions and match by persona, gear and battle mode | [Create a battle setup](docs/en/battle.md) |
| Adjust healing thresholds and spell priorities | [Staff builds](docs/en/staff.md) |
| Generate or edit an importable setup | [AI guide](docs/en/ai-guide.md) · [Download Skill](https://meiyongai.github.io/Obelisk/en/downloads/obelisk-battle-config.zip) |
| Look up JSON fields, expressions and action names | [File format](docs/en/format.md) · [Action list](skills/obelisk-battle-config/references/actions.json) |

## Development

Open the project in Android Studio with JDK 17 or later and Android SDK Platform 37. Run these commands in PowerShell at the repository root.

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

Find the debug APK under `app/build/outputs/apk/debug/`. Browse the [UI](app/src/main/java/com/mitahv/mobile/), [parsers, networking and rules](app/src/main/java/com/mitahv/mobile/data/), [tests](app/src/test/) and [Pages build](site/README.en.md). Remove personal data, cookies, private logs and local SDK paths before submitting an issue or change. Available actions depend on the game server.

## Project status

Obelisk is independent of E-Hentai and HentaiVerse and has no endorsement or support from either. This repository has no license granting permission to redistribute or reuse the project.
