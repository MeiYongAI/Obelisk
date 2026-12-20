# Quick start

Obelisk is an unofficial HentaiVerse client for Android 8.0 (API 26) and later. It supports English, Simplified Chinese, Traditional Chinese for Taiwan and Hong Kong, Japanese and Korean.

## Install and update

1. Open the [latest release](https://github.com/MeiYongAI/Obelisk/releases/latest). Under **Assets**, download the `.apk`.
2. To check the download, compare its SHA-256 digest with the `.sha256` file from the same release. Open the APK on your device and follow the installation prompts.
3. Open **Settings → About → Check for updates**, then tap **Download**. After verification, tap **Install**. Allow installations from Obelisk if prompted and confirm the update in Android.

## Sign in and choose a world

Sign in with your account, a cookie or the forum web page. Obelisk keeps one session on the device. Sign out in **Settings** before switching accounts. Keep passwords, cookies and sign-in pages out of AI prompts and issue reports.

To use a proxy, open **Proxy** on the sign-in screen or **Settings → Network → Proxy**. Select HTTP or SOCKS5, enter the host and port and save. For an authenticated HTTP proxy, use account or cookie sign-in. SOCKS5 supports anonymous connections.

Switch between Persistent and Isekai in the top bar. A dash in your wallet means the game has yet to report that balance. All accounts and both worlds share one setup library on this device. Each account saves its own automatic assignments and manual selection separately for Persistent and Isekai.

## Manage your character and items

- Open **Abilities → Learn** to review costs before unlocking or upgrading. Equip abilities under **Slots**. **Upgrades** lists equipped abilities you can improve.
- Check shops, market orders, mail, the Monster Lab and equipment upgrades. Verify quantities, materials and costs before confirming an order or upgrade.
- Under **Settings → Appearance**, choose a language, theme and navigation layout. Wide layouts move navigation to the side.

## Run one round

Go to **Settings → Battle → Battle setups** or tap the gear in battle. You can [build rules on the canvas](battle.md) or [generate a setup with AI](ai-guide.md).

1. Create or import a setup. Tap its name to review priorities. Check that you have unlocked the required abilities and equipped and stocked the items.
2. Tap **Apply** to keep this setup selected or use **Auto-match** to assign setups by persona, equipment set and battle mode.
3. To start manually, tap **Auto** in battle. Obelisk waits for the server's response before choosing the next action. **Pause** stops future actions. An action already sent cannot be recalled.

**Auto-start the next round** loads the next round. By default, tap **Auto** each round. Complete any verification manually. If asked to refresh, check the last turn's result before continuing.

**Settings → Battle → Start auto-battle on face detection** is off by default and requires front camera support for system face detection. Grant camera access and enter a battle. The selected rules start as soon as the camera detects a single face, without tapping **Auto**. Each subsequent round requires a new check. A check lasts up to 10 seconds and never starts a round without a match. After you cancel or pause, tap **Auto** to resume manually. Checks run in the foreground by default. Obelisk uses local detection results only and does not track gaze, save images or upload them.

[Download JPX defaults, the two-handed mace setup and the Isekai Grindfest setup](configs.md)

## Background controls

By default, leaving the app pauses automatic actions. Enable battle notifications under **Settings → Notifications** or floating controls under **Settings → Battle**. Grant the corresponding permissions when prompted.

Under **Settings → Notifications**, you can also manage encounter alerts, training progress, mail notifications and the unread badge. To check mail while away, allow new mail notifications and enable **Check mail in background**. Android schedules these checks, so alerts may be delayed.

- Expand **Battle notifications** to start or pause this round. Tap a verification alert to return to the app.
- **Floating battle controls** require permission to display over other apps. Drag the panel to move it, control the current round or return to battle.

To check while using another app, enable face detection and either control above, then turn on **Allow face detection in the background** (off by default). Open the battle in Obelisk before switching apps. Enable **Auto-start the next round** to load new rounds automatically. Pause from the notification or overlay. A locked or dark screen, or a missing face, prevents automatic continuation.

## Build from source

Open the [repository](https://github.com/MeiYongAI/Obelisk) in Android Studio with JDK 17 or later. Install Android SDK Platform 37 in SDK Manager. After sync, run this in PowerShell at the project root and install `app/build/outputs/apk/debug/app-debug.apk` on your device.

```powershell
.\gradlew.bat assembleDebug
```

Debug and release builds use different signing keys and cannot be installed over each other. Uninstalling clears local data. Export your shared battle setups outside the app directory first.
