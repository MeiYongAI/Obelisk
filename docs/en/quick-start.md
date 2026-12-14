# Quick start

Obelisk is an unofficial HentaiVerse client for Android 8.0 (API 26) and later. It supports English, Simplified Chinese, Traditional Chinese for Taiwan and Hong Kong, Japanese and Korean.

## Install and update

1. Open the [latest release](https://github.com/MeiYongAI/Obelisk/releases/latest). Under **Assets**, download the `.apk`. Versions use the release date, such as `2026.12.14`.
2. To check the download, compare its SHA-256 digest with the `.sha256` file from the same release. Open the APK on your device and follow the installation prompts.
3. For future updates, go to **Settings → About**. Install the new release over the existing release.

**Switching from a debug build?** Export the setups for each account and world outside the app directory and check that you can read them. The signing keys differ, so uninstall the debug build before installing the release. Uninstalling clears local data. Sign in again and import the appropriate setups in each world.

## Sign in and choose a world

Sign in with your account, a cookie or the forum web page. Obelisk keeps one session on the device. Sign out in **Settings** before switching accounts. Keep passwords, cookies and sign-in pages out of AI prompts and issue reports.

To use a proxy, open **Proxy** on the sign-in screen or **Settings → Network → Proxy**. Select HTTP or SOCKS5, enter the host and port and save. For an authenticated HTTP proxy, use account or cookie sign-in. SOCKS5 supports anonymous connections.

Switch between Persistent and Isekai in the top bar. A dash in your wallet means the game has yet to report that balance. Setups are stored locally per account and world. Check your selection after switching.

## Manage your character and items

- Open **Abilities → Learn** to review costs before unlocking or upgrading. Equip abilities under **Slots**. **Upgrades** lists equipped abilities you can improve.
- Check shops, market orders, mail, the Monster Lab and equipment upgrades. Verify quantities, materials and costs before confirming an order or upgrade.
- Under **Settings → Appearance**, choose a language, theme and navigation layout. Wide layouts move navigation to the side.

## Run one round

Go to **Settings → Battle → Battle setups** or tap the gear in battle. You can [build rules on the canvas](battle.md) or [generate a setup with AI](ai-guide.md).

1. Create or import a setup. Tap its name to review priorities. Check that you have unlocked the required abilities and equipped and stocked the items.
2. Tap **Apply** to keep this setup selected or use **Auto-match** to assign setups by persona, equipment set and battle mode.
3. Tap **Auto** in battle. Obelisk waits for the server's response before choosing the next action. **Pause** stops future actions. An action already sent cannot be recalled.

**Auto-start the next round** loads the next round. Tap **Auto** yourself each round and complete any verification manually. If asked to refresh, check the last turn's result before continuing.

## Background controls

By default, leaving the app pauses automatic actions. In **Settings → Battle**, you can enable either control separately and grant the corresponding permission.

- Expand **Battle notifications** to start or pause this round. Tap a verification alert to return to the app.
- **Floating battle controls** require permission to display over other apps. Drag the panel to move it, control the current round or return to battle.

Turn either option off in the same menu. Each new round still needs a manual start.

## Build from source

Open the [repository](https://github.com/MeiYongAI/Obelisk) in Android Studio with JDK 17 or later. Install Android SDK Platform 37 in SDK Manager. After sync, run this in PowerShell at the project root and install `app/build/outputs/apk/debug/app-debug.apk` on your device.

```powershell
.\gradlew.bat assembleDebug
```
