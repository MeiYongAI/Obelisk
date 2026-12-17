<p align="center">
  <img src="site/assets/obelisk.svg" alt="" width="88" height="88">
</p>
<h1 align="center">Obelisk</h1>
<p align="center">HentaiVerse 비공식 Android 클라이언트</p>
<p align="center"><a href="README.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文（台灣）</a> · <a href="README.zh-HK.md">繁體中文（香港）</a> · <a href="README.en.md">English</a> · <a href="README.ja.md">日本語</a> · <strong>한국어</strong></p>
<p align="center">
  <a href="https://meiyongai.github.io/Obelisk/ko/">홈</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/releases/latest">APK 다운로드</a> ·
  <a href="https://meiyongai.github.io/Obelisk/ko/screenshots/">스크린샷</a> ·
  <a href="docs/ko/quick-start.md">시작하기</a> ·
  <a href="docs/ko/battle.md">전투 설정 만들기</a> ·
  <a href="docs/ko/configs.md">전투 설정 모음</a> ·
  <a href="docs/ko/ai-guide.md">AI Skill</a> ·
  <a href="docs/ko/CHANGELOG.md">변경 기록</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/issues/new/choose">문제 신고</a>
</p>

Obelisk는 Kotlin과 Jetpack Compose로 만든 휴대전화와 태블릿용 앱입니다. 일반 세계와 이세계를 전환하며 캐릭터, 장비, 아이템, 거래소 주문을 관리하세요. 전투에서는 직접 행동을 고르거나 만든 규칙으로 이번 라운드를 진행할 수 있습니다.

<p align="center">
  <img src="docs/images/ko/battle-start.webp" alt="전투 전 점검" width="23%">
  <img src="docs/images/ko/battle.webp" alt="전투 화면" width="23%">
  <img src="docs/images/ko/report.webp" alt="전투 결과" width="23%">
  <img src="docs/images/ko/battle-history.webp" alt="전투 통계" width="23%">
</p>

## 시작하기

Android 8.0(API 26) 이상에서 [최신 APK](https://github.com/MeiYongAI/Obelisk/releases/latest)를 설치하세요.

1. 로그인 후 상단에서 세계를 선택하고 캐릭터, 시장, 전투 화면을 엽니다.
2. **설정 → 전투 → 전투 설정**에서 새 설정을 만들거나 [입문 설정](https://meiyongai.github.io/Obelisk/ko/downloads/starter.obelisk.json)을 가져옵니다.
3. 순서와 보유 자원을 확인한 뒤 **적용**을 누르세요. 기본적으로 매 라운드마다 **자동**을 누릅니다. **설정 → 전투 → 얼굴 감지 시 자동 전투 시작**을 켜면 첫 라운드부터 매 라운드마다 얼굴이 하나만 감지되는 즉시 시작됩니다. 인증은 직접 진행하세요.

## [문서 및 예시](docs/ko/README.md)

| 할 일 | 가이드 |
| --- | --- |
| 설치, 로그인, 네트워크 및 백그라운드 조작 설정 | [시작하기](docs/ko/quick-start.md) |
| 조건과 행동 연결 및 페르소나, 장비 세트, 유형별 설정 선택 | [전투 설정 만들기](docs/ko/battle.md) |
| 회복 기준과 주문 우선순위 조정 | [지팡이 설정 예시](docs/ko/staff.md) |
| AI로 가져올 수 있는 파일 생성 및 수정 | [AI 설정 도우미](docs/ko/ai-guide.md) · [Skill 다운로드](https://meiyongai.github.io/Obelisk/ko/downloads/obelisk-battle-config.zip) |
| 필드, 표현식, 행동 이름 확인 | [파일 형식](docs/ko/format.md) · [행동 목록](skills/obelisk-battle-config/references/actions.json) |

## 개발 환경

JDK 17 이상과 Android SDK Platform 37을 준비한 후 Android Studio에서 프로젝트를 엽니다. 저장소 루트의 PowerShell에서 실행하세요.

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

디버그 APK는 `app/build/outputs/apk/debug/`에 생성됩니다. [화면](app/src/main/java/com/mitahv/mobile/), [파싱, 네트워크 및 전투 규칙](app/src/main/java/com/mitahv/mobile/data/), [단위 테스트](app/src/test/), [Pages 빌드](site/README.ko.md)를 참조하세요. 오류나 변경 사항을 제출하기 전에 계정 정보, 쿠키, 개인 로그와 로컬 SDK 경로를 제거하세요. 사용할 수 있는 행동은 게임 서버 응답에 따라 달라집니다.

## 프로젝트 안내

Obelisk는 E-Hentai 및 HentaiVerse와 독립된 프로젝트이며 두 서비스의 공식 승인이나 지원을 받지 않습니다. 재배포나 재사용을 허용하는 라이선스가 포함되어 있지 않습니다.
