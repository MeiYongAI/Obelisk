# Build and publish Obelisk Pages

[简体中文](README.md) · [繁體中文（台灣）](README.zh-TW.md) · [繁體中文（香港）](README.zh-HK.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

## Preview on Windows

Use a project virtual environment with Python 3.10 or later. Run from the repository root. Open [the preview](http://127.0.0.1:4367/) after building. Rebuild and refresh after changes. Stop the server with Ctrl+C.

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt
.\.venv\Scripts\python.exe site/build.py
.\.venv\Scripts\python.exe -m http.server 4367 --bind 127.0.0.1 --directory build/pages
```

## Keep translations in sync

Match [Android locales](../app/src/main/res/xml/locales_config.xml), `LANGUAGES` in [build.py](build.py) and the [catalogs](locales/). Simplified Chinese uses the root. Other languages use their locale tags. Each language has nine pages and a README at the repository root and in `site/`.

Update `docs/<locale>/` with the index, five guides, changelog, `SKILL.md`, `openai.yaml` and `messages.json`. Keep action names, fields and placeholders unchanged. Each changelog must link to the same signed APK. Edit [templates](templates/) and [assets](assets/) for shared navigation and layouts.

## Screenshots

Use a dedicated, signed-out Android SDK emulator at 1080 × 2400, 420 dpi, default font and dark theme. The [capture tool](capture.py) installs the debug and test APKs and captures Simplified Chinese using offline data.

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt Pillow
.\.venv\Scripts\python.exe site/capture.py emulator-5554
```

Review the 14 images in `build/docs…/images/` before copying them to `docs/images/`. For each other locale, capture the corresponding UI and place the reviewed set under `docs/images/<locale>/` with the same filenames. Check for personal information and incomplete dialogs. Images are shared between the README, gallery, homepage and guides.

Keep only approved screenshots in `docs/images/`. Archive previous batches outside the repository and keep raw captures and review copies in `build/`. The build checks the screenshot inventory and references for each locale.

After reviewing all six locales against the current app, run `site/build.py --approve-screenshots` and commit the [SHA-256 manifest](screenshots.json) with the images. Omit this option for routine builds to detect unreviewed replacements, even under the same filename.

## Verify and publish

The build extracts each Skill ZIP and checks all downloadable setups with its own script. Use the Android tests to verify parsing, round trips and decisions. To test an additional file, set `OBELISK_CONFIG_FILE` to its absolute path for this run.

```powershell
.\gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest"
```

Set `releaseVersion` in `app/build.gradle.kts` to `major.minor.patch`. Each number ranges from 0 to 999 with no leading zeros. Gradle generates `versionCode`. For `1.0.0`, publish the signed `Obelisk-1.0.0.apk` and its SHA-256 file under `v1.0.0`. Add the APK link at the top of all six changelogs. Push the site sources and reviewed assets to `main`. The [Pages workflow](../.github/workflows/pages.yml) publishes only `build/pages/`. Check language switching, screenshots and downloads after deployment.

## GitHub Release

Put the matching APK and tag links on one line under the first version heading in each changelog. Group improvements and fixes separately, starting each bullet with the component in bold. The site build uses the [release template](templates/release.md.j2) to combine the Simplified Chinese entry, download table and six localized links in `build/release-v1.0.0.md`. Use `v1.0.0` as the title and pass the file to the GitHub CLI with `--notes-file`.
