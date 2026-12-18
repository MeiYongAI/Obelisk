# Obelisk Pages 빌드 및 배포

[简体中文](README.md) · [繁體中文（台灣）](README.zh-TW.md) · [繁體中文（香港）](README.zh-HK.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

## Windows에서 미리 보기

Python 3.10 이상인 프로젝트 가상 환경에서 저장소 루트로 이동합니다. 다음 명령을 실행하고 [미리 보기](http://127.0.0.1:4367/)를 엽니다. 수정 후 다시 빌드하고 새로고침하세요. Ctrl+C로 서버를 종료합니다.

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt
.\.venv\Scripts\python.exe site/build.py
.\.venv\Scripts\python.exe -m http.server 4367 --bind 127.0.0.1 --directory build/pages
```

## 번역 동기화

[Android 언어](../app/src/main/res/xml/locales_config.xml)와 [build.py](build.py)의 `LANGUAGES`, [번역 목록](locales/)을 일치시킵니다. 중국어 간체는 루트를 사용하고 나머지는 언어 태그를 씁니다. 언어별로 9개 페이지가 있으며 루트와 `site/`에 README가 있습니다.

`docs/<locale>/`의 색인, 가이드 5개, 변경 기록, `SKILL.md`, `openai.yaml`, `messages.json`을 갱신합니다. 행동 이름과 필드, 자리표시자를 유지하고 변경 기록에는 같은 서명된 APK 링크를 넣습니다. 공통 화면은 [템플릿](templates/)과 [리소스](assets/)에서 수정합니다.

## 스크린샷

로그아웃한 전용 Android SDK 에뮬레이터를 1080 × 2400, 420 dpi, 기본 글꼴 크기, 어두운 테마로 설정합니다. [캡처 도구](capture.py)는 디버그 및 테스트 APK를 설치한 뒤 오프라인 데이터로 중국어 간체 화면을 캡처합니다.

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt Pillow
.\.venv\Scripts\python.exe site/capture.py emulator-5554
```

`build/docs…/images/`의 14장을 확인하고 `docs/images/`에 복사합니다. 다른 언어는 해당 언어 화면을 캡처한 뒤 같은 파일명으로 `docs/images/<locale>/`에 저장합니다. 개인 정보나 로딩 중인 화면을 확인하세요. README, 갤러리, 홈페이지, 가이드가 이미지를 함께 사용합니다.

`docs/images/`에는 검토를 마친 배포용 스크린샷만 둡니다. 교체하기 전에 기존 이미지를 촬영 단위로 저장소 밖에 보관하고 원본과 검토용 이미지는 `build/`에 둡니다. 빌드할 때 언어별 이미지 목록과 참조 경로를 확인합니다.

6개 언어의 스크린샷을 현재 앱과 대조한 후 `site/build.py --approve-screenshots`를 실행하고 [SHA-256 목록](screenshots.json)을 이미지와 함께 커밋합니다. 평소에는 이 옵션을 생략해야 이름이 같은 이전 이미지로 바뀌어도 감지할 수 있습니다.

## 검사 및 배포

빌드할 때 각 Skill의 압축을 풀고 포함된 스크립트로 모든 다운로드 설정을 확인합니다. Android 테스트로 가져오기, 다시 내보내기 및 행동 결정을 검사합니다. 다른 파일을 검사하려면 실행 시 `OBELISK_CONFIG_FILE`에 절대 경로를 지정하세요.

```powershell
.\gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest"
```

`app/build.gradle.kts`의 `releaseVersion`을 `주 버전.부 버전.패치` 형식으로 지정합니다. 각 숫자는 0에서 999 사이의 정수이며 앞에 0을 붙이지 않습니다. Gradle이 `versionCode`를 자동으로 생성합니다. 예를 들어 `1.0.0`을 출시할 때는 `v1.0.0` 태그로 서명한 `Obelisk-1.0.0.apk`와 SHA-256 파일을 게시하고 6개 언어의 변경 기록 맨 위에 APK 링크를 추가합니다. 소스와 이미지를 `main`에 푸시하면 [Pages 워크플로](../.github/workflows/pages.yml)가 `build/pages/`만 배포합니다. 배포 후 언어 전환과 이미지, 다운로드를 확인하세요.

## GitHub Release

6개 언어의 변경 기록에서 최신 버전 제목 아래에 해당 APK와 태그 링크를 한 줄로 작성합니다. 개선 사항과 오류 수정을 구분하고 각 항목의 기능 이름을 굵게 표시합니다. 사이트를 빌드하면 [템플릿](templates/release.md.j2)에 중국어 간체 본문, 다운로드 표, 각 언어의 변경 기록 링크를 넣어 `build/release-v1.0.0.md`를 생성합니다. 출시할 때 `v1.0.0`을 제목으로 쓰고 `--notes-file`로 이 파일을 지정합니다.
