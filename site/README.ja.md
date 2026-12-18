# Obelisk Pages のビルドと公開

[简体中文](README.md) · [繁體中文（台灣）](README.zh-TW.md) · [繁體中文（香港）](README.zh-HK.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

## Windows でプレビューする

Python 3.10 以降のプロジェクト仮想環境を使います。リポジトリ直下で実行して[プレビュー](http://127.0.0.1:4367/)を開きます。変更後は再ビルドして更新し、終了時は Ctrl+C を押します。

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt
.\.venv\Scripts\python.exe site/build.py
.\.venv\Scripts\python.exe -m http.server 4367 --bind 127.0.0.1 --directory build/pages
```

## 各言語を同期する

[Android の言語](../app/src/main/res/xml/locales_config.xml)、[build.py](build.py) の `LANGUAGES`、[翻訳](locales/)を一致させます。簡体字中国語はルート、それ以外は言語タグを使います。各言語に 9 ページあり、ルートと `site/` に README があります。

`docs/<locale>/` の索引、ガイド 5 本、更新履歴、`SKILL.md`、`openai.yaml`、`messages.json` を更新します。行動名、項目名、プレースホルダーを保ち、更新履歴には同じ署名済み APK のリンクを使います。共通部分は[テンプレート](templates/)と[アセット](assets/)で編集します。

## スクリーンショット

未ログインの専用 Android SDK エミュレーターを 1080 × 2400、420 dpi、標準の文字サイズ、ダークテーマにします。[撮影ツール](capture.py)はデバッグ版とテスト用 APK をインストールし、オフラインデータで簡体字中国語の画面を撮影します。

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt Pillow
.\.venv\Scripts\python.exe site/capture.py emulator-5554
```

`build/docs…/images/` の 14 枚を確認して `docs/images/` にコピーします。他の言語は対応する画面を撮影し、同名で `docs/images/<locale>/` に保存します。個人情報や表示途中の画面がないことを確認します。README、ギャラリー、ホーム、ガイドで共用します。

`docs/images/` には確認済みの公開用画像だけを置きます。更新前の画像は撮影単位でリポジトリの外に保管し、原本と確認用の画像は `build/` に残します。ビルド時に各言語の画像一覧と参照先を確認します。

6 言語の画像を現在のアプリと照合したら、`site/build.py --approve-screenshots` を実行し、画像と [SHA-256 一覧](screenshots.json) を一緒にコミットします。通常のビルドではこのオプションを省き、同名の古い画像への差し替えを検出します。

## 検証と公開

ビルド時に各 Skill を展開し、同梱スクリプトで すべてのダウンロード用設定を確認します。Android テストはインポート、再出力、行動を検証します。別のファイルを検証する場合は実行時の `OBELISK_CONFIG_FILE` に絶対パスを指定します。

```powershell
.\gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest"
```

`app/build.gradle.kts` の `releaseVersion` を `メジャー.マイナー.パッチ` 形式で指定します。各項目は 0～999 の整数で、先頭にゼロを付けません。`versionCode` は Gradle が自動生成します。例えば `1.0.0` では、タグ `v1.0.0` で署名済みの `Obelisk-1.0.0.apk` と SHA-256 ファイルを公開し、6 言語の更新履歴の先頭に APK のリンクを追加します。ソースと画像を `main` にプッシュすると [Pages ワークフロー](../.github/workflows/pages.yml)が `build/pages/` のみを公開します。公開後に言語切り替え、画像、ダウンロードを確認します。

## GitHub Release

6 言語の更新履歴で、最新の見出しの下に同じバージョンの APK とタグへのリンクを 1 行で記載します。改善と修正を分け、各項目の先頭に機能名を太字で記載します。サイトのビルド時に[テンプレート](templates/release.md.j2)から簡体字中国語の本文、ダウンロード表、各言語の更新履歴へのリンクを含む `build/release-v1.0.0.md` が生成されます。公開時は `v1.0.0` をタイトルにし、`--notes-file` でこのファイルを指定します。
