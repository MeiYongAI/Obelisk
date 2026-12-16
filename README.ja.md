<p align="center">
  <img src="site/assets/obelisk.svg" alt="" width="88" height="88">
</p>
<h1 align="center">Obelisk</h1>
<p align="center">HentaiVerse の非公式 Android クライアント</p>
<p align="center"><a href="README.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文（台灣）</a> · <a href="README.zh-HK.md">繁體中文（香港）</a> · <a href="README.en.md">English</a> · <strong>日本語</strong> · <a href="README.ko.md">한국어</a></p>
<p align="center">
  <a href="https://meiyongai.github.io/Obelisk/ja/">ホーム</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/releases/latest">APK をダウンロード</a> ·
  <a href="https://meiyongai.github.io/Obelisk/ja/screenshots/">スクリーンショット</a> ·
  <a href="docs/ja/quick-start.md">はじめに</a> ·
  <a href="docs/ja/battle.md">戦闘設定を作成する</a> ·
  <a href="docs/ja/configs.md">戦闘設定ライブラリ</a> ·
  <a href="docs/ja/ai-guide.md">AI Skill</a> ·
  <a href="docs/ja/CHANGELOG.md">更新履歴</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/issues/new/choose">問題を報告</a>
</p>

Obelisk は Kotlin と Jetpack Compose で作られたスマートフォン・タブレット向けアプリです。通常世界と異世界を切り替え、キャラクター、装備、アイテム、市場の注文を管理できます。戦闘では自分で行動を選ぶことも、作成したルールで今のラウンドを進めることもできます。

<p align="center">
  <img src="docs/images/ja/character.webp" alt="キャラクター概要" width="23%">
  <img src="docs/images/ja/battle.webp" alt="戦闘画面" width="23%">
  <img src="docs/images/ja/rule-canvas-zh.png" alt="ルールのキャンバス" width="23%">
  <img src="docs/images/ja/report.webp" alt="戦闘結果" width="23%">
</p>

## 使い始める

Android 8.0（API 26）以降で[最新の APK](https://github.com/MeiYongAI/Obelisk/releases/latest) を開いてください。

1. ログイン後、上部で世界を選び、キャラクターや市場、戦闘の画面を開きます。
2. **設定 → 戦闘 → 戦闘設定** で新しく作成するか、[入門用の設定](https://meiyongai.github.io/Obelisk/ja/downloads/starter.obelisk.json)をインポートします。
3. 順序と所持品を確認して **適用** を押します。通常は毎ラウンド **オート** を押します。**設定 → 戦闘 → 顔の検出で自動戦闘を開始** をオンにすると、初回から毎ラウンド、顔を1人分だけ検出するとすぐに開始します。認証は手動で行ってください。

## [ガイドと設定例](docs/ja/README.md)

| やりたいこと | ガイド |
| --- | --- |
| インストール、ログイン、通信、バックグラウンド操作 | [はじめに](docs/ja/quick-start.md) |
| 条件を行動につなぎ、ペルソナ、装備、戦闘の種類で切り替える | [戦闘設定を作成する](docs/ja/battle.md) |
| 回復の基準と魔法の順序を調整する | [杖の設定例](docs/ja/staff.md) |
| AI でインポート用の設定を作成・編集する | [AI の使い方](docs/ja/ai-guide.md) · [Skill をダウンロード](https://meiyongai.github.io/Obelisk/ja/downloads/obelisk-battle-config.zip) |
| 項目、式、行動名を調べる | [ファイル形式](docs/ja/format.md) · [行動名一覧](skills/obelisk-battle-config/references/actions.json) |

## 開発環境

JDK 17 以降と Android SDK Platform 37 を用意し、Android Studio で開きます。プロジェクト直下の PowerShell で実行します。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

デバッグ版 APK は `app/build/outputs/apk/debug/` に生成されます。[画面](app/src/main/java/com/mitahv/mobile/)、[解析・通信・戦闘ルール](app/src/main/java/com/mitahv/mobile/data/)、[単体テスト](app/src/test/)、[Pages のビルド](site/README.ja.md)を参照してください。不具合報告や変更の提出前にアカウント情報、Cookie、個人情報を含むログ、ローカルの SDK パスを取り除いてください。利用できる操作はサーバーの応答によります。

## プロジェクトについて

Obelisk は E-Hentai および HentaiVerse とは独立したプロジェクトで、両者の公認や支援を受けていません。再配布や再利用を許可するライセンスは付属していません。
