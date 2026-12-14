# Obelisk

[简体中文](README.md) · [Website](https://meiyongai.github.io/Obelisk/) · [Download APK](https://github.com/MeiYongAI/Obelisk/releases/latest) · [Screenshots](https://meiyongai.github.io/Obelisk/screenshots/) · [Changelog](CHANGELOG.md) · [AI Skill](docs/AI配置助手.md)

Obelisk is an unofficial native Android client for HentaiVerse. It presents supported game pages in a mobile-first Jetpack Compose interface while using the game's web services for account sessions, page data, and actions.

## Features

- Native navigation for Character, Bazaar, and Battle pages across Persistent and Isekai worlds.
- Mobile layouts for character management, equipment, inventory, shops, market, mail, Monster Lab, and other supported pages.
- A focused battle screen with a scrollable enemy list, action selection, and controls placed for portrait use.
- English, Simplified Chinese, Traditional Chinese (Taiwan and Hong Kong), Japanese, and Korean interface options.
- Searchable selectors, dialogs, and confirmation prompts for supported forms and consequential actions.
- Jsoup and OkHttp handle game pages and actions. Optional forum sign-in uses a WebView.

Supported actions and page availability depend on the response returned by HentaiVerse. Obelisk is not affiliated with, endorsed by, or supported by E-Hentai or HentaiVerse.

## Requirements

- Android 8.0 (API 26) or later.
- Development requires Android Studio, JDK 17 or later, and Android SDK Platform 37.

## Build on Windows

1. Clone this repository and open the project directory in Android Studio, or open a PowerShell terminal in the project directory.
2. Install Android SDK Platform 37 with Android Studio's SDK Manager.
3. Build the debug APK from the repository root.

   ```powershell
   .\gradlew.bat assembleDebug
   ```

The APK is written to `app/build/outputs/apk/debug/`. Run the local unit tests with the Gradle wrapper.

```powershell
.\gradlew.bat testDebugUnitTest
```

## Sign In and Use

1. Download the APK from the [latest release](https://github.com/MeiYongAI/Obelisk/releases/latest) and open it on your device. If you have a debug build, export your battle configurations for each account and world before uninstalling it. The release build uses a different signing key.
2. Sign in with your credentials, imported cookies, or the forum web login. Obelisk keeps one session on this device. To use a different login, sign out in **Obelisk settings** first.
3. Tap **Character**, **Bazaar**, or **Battle** to switch sections. The section bar sits at the bottom on phones and moves to the left on wide layouts. Use the scrollable tabs at the top to open a page. Switching sections brings you back to the last tab you visited in that section.
4. The top bar contains the world selector, stamina, and wallet. The Persistent wallet holds **Credits**, **Hath**, and **GP**. Isekai has its own **Credits** balance. A dash means the game has not supplied that balance. Battle controls appear when the server returns an active encounter.

The gear icon in the battle top bar opens **Obelisk settings**. Under **Battle**, open **Battle configurations** to select the configuration for the current account and world. Use Back to return to the encounter.

To connect through a proxy, open **Proxy** on the sign-in page or under **Network** in **Obelisk settings**. Enable it, choose **HTTP** or **SOCKS5**, enter the host and port, then save. For an HTTP proxy that requires a username and password, use account or cookie sign-in. SOCKS5 supports anonymous connections.

### Learn, equip, and upgrade abilities

Open **Character → Abilities**.

- In **Learn**, select a category or use the grid button to browse all categories. Tap an ability’s name to inspect its effects. **Unlock** and **Upgrade** spend the AP shown on the button. For a learned ability, tap **Equip** and choose a compatible slot.
- In **Slots**, tap a slot to change its assignment. Locked slots show the mastery points needed to unlock them.
- In **Upgrades**, review available upgrades for equipped abilities across all categories. Tap **Upgrade** on the ability you want to improve.

### Create and edit battle rules

Open a saved configuration or choose **New configuration**. The rule editor uses a node canvas. Add an action and connect conditions using **All**, **Any** or **Not**. **Rule order** shows priority and lets you pause individual rules without deleting their settings. Paused rules retain their connections and position. In **Auto-match**, select a persona and an equipment set, assign a configuration to each battle scene, and save. **Not set** clears a scene. **Apply** pins one configuration until you choose **Resume auto-match**. During a fight, tap **Auto** to start execution.

[Follow the Chinese tutorial](docs/战斗配置入门.md), [download the example](skills/obelisk-battle-config/assets/starter.obelisk.json), or [create a file with the AI Skill](skills/obelisk-battle-config/SKILL.md).

### Run rules during a fight

Tap **Auto** to run the selected rules. Obelisk submits one action at a time and uses the server’s reply to choose the next move. **Pause** is available while a combat action is in flight. By default, leaving the foreground pauses the strategy. **Auto-advance rounds** loads the next wave, where you can tap **Auto** again.

In **Settings → Battle**, you can enable either or both background controls.

- **Battle notifications** asks for notification permission. Expand the battle notification and tap **Start this round** or **Pause**. Ordinary updates are quiet. A pony verification encountered in the background alerts once according to your Android notification settings. Tap **Answer riddle** to open the form. The notification disappears when the battle ends.
- **Floating battle controls** asks for permission to display over other apps. The window appears when you switch to the home screen or another app and hides when you return to Obelisk. Drag it to move, tap **Start auto** to begin the round, or tap **Solve** to open the verification form.

Each new round waits for a manual start, even when **Auto-advance rounds** loads it in the background. After you submit a verification answer, a running strategy can resume within the same round. A paused strategy waits for you to start it again.

A **Wait for manual action** block lets you take one turn manually. After the server responds, the program evaluates the new turn.

## Development

The Android app is under `app/`. Kotlin UI code is in `app/src/main/java/com/mitahv/mobile/`; parsers and networking code are in its `data/` package. Unit tests and sanitized HTML fixtures are under `app/src/test/`.

Before opening a pull request, run the relevant unit tests and Android lint checks.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug
```

Keep test fixtures free of personal information and live session data. Do not include credentials, cookies, local SDK configuration, generated build output, or private device logs in a change.

## License

This repository does not currently include a license file. Until a license is added, no permission to redistribute or reuse this project is granted.
