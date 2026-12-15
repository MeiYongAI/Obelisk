# 변경 기록

정식 버전 번호는 `YYYY.MM.DD` 형식으로, 새 버전이 나올 때마다 증가합니다. [모든 버전](https://github.com/MeiYongAI/Obelisk/releases)

## 2026.12.16 · 전투 오류 수정 및 성능 개선

[Android APK 다운로드](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.16/Obelisk-2026.12.16.apk) · [출시 노트와 체크섬](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.16)

- 열 번째 몬스터만 남았을 때 대상을 선택할 수 없어 전투가 멈추는 문제를 수정했습니다.
- **능력 → 배우기**에서 여러 분류를 동시에 불러와 대기 시간을 줄였습니다.
- 테마에서 색상 스타일을 바꿀 때 화면이 더 빠르게 반응합니다.

## 2026.12.15 · 첫 정식 버전

[Android APK 다운로드](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.15/Obelisk-2026.12.15.apk) · [출시 노트와 체크섬](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.15)

- 앱에서 업데이트를 다운로드하고 검증한 후 Android에서 설치를 확인할 수 있습니다.
- [JPX 기본 설정과 이세계 양손 설정 다운로드](configs.md)
- 일반 세계와 이세계를 전환하고 능력치, 능력, 장비, 거래소 주문을 관리합니다.
- 캔버스에서 조건과 논리, 행동을 연결합니다. 규칙 순서와 활성 상태를 바꾸고 페르소나, 장비 세트, 전투 유형별로 설정을 연결할 수 있습니다.
- 알림과 플로팅 패널로 현재 라운드를 조작하고 전투 후 피해량, 턴 수, 수입과 지출을 확인합니다.
- 테마 색상과 탐색 메뉴, 다크 모드를 바꿀 수 있습니다. 한국어, 일본어, 영어, 중국어 간체 및 번체(대만·홍콩)를 지원합니다.
- **문서** · [전투 설정 만들기](battle.md) · [지팡이 설정 예시](staff.md) · [AI Skill 사용법](ai-guide.md)

## 2026년 11월 26일

- 페이지 전환 대기 시간을 줄였습니다. 새로고침 중이거나 로딩에 실패한 후에도 이동할 수 있습니다. [커밋](https://github.com/MeiYongAI/Obelisk/commit/94752b8)

## 2026년 11월 24일

- 주문 대상 선택을 다듬고 자동 전투 대기 시간을 줄였습니다. [커밋](https://github.com/MeiYongAI/Obelisk/commit/074244d)
- 현재 페이지에서 라운드를 갱신해 새로고침 횟수를 줄였습니다. [커밋](https://github.com/MeiYongAI/Obelisk/commit/d702aed)

## 2026년 11월 23일

- 휴대전화에서 능력 분류 탐색, 해제, 강화 과정을 간소화했습니다. [커밋](https://github.com/MeiYongAI/Obelisk/commit/d728824)
- 하단 탐색 메뉴에서 페이지 선택기를 바로 열 수 있습니다. [커밋](https://github.com/MeiYongAI/Obelisk/commit/07f2024)
