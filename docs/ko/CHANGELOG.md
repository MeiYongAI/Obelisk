# 변경 기록

`1.0.0`부터 버전 번호는 `주 버전.부 버전.패치` 형식을 사용합니다. [모든 버전](https://github.com/MeiYongAI/Obelisk/releases)

## 1.0.1 · 무작위 전투 및 새벽 이벤트 감지 오류 수정

[Android APK 다운로드](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.1/Obelisk-1.0.1.apk) · [출시 노트와 체크섬](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.1)

### 새 기능 및 개선 사항

- **로그인 안내** 전투를 확인할 때 E-Hentai에 다시 로그인해야 하는 경우 안내 메시지가 표시됩니다.

### 오류 수정

- **무작위 전투** 대기 시간이 끝나도 전투를 감지하지 못하는 문제를 수정하고 더 다양한 형식의 전투 링크를 인식하도록 개선했습니다.
- **새벽** 뉴스 페이지를 처음 불러올 때 이벤트가 표시되지 않으면 새벽 이벤트를 놓치는 문제를 수정했습니다.

## 1.0.0 · 장비 강화 시뮬레이션과 전투 화면 개선

[Android APK 다운로드](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.0/Obelisk-1.0.0.apk) · [출시 노트와 체크섬](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.0)

> **업데이트 안내** 날짜 형식의 버전을 사용 중이라면 APK를 직접 다운로드해 기존 앱 위에 설치하세요. 앱을 삭제할 필요가 없습니다.

### 새 기능 및 개선 사항

- **장비** 강화와 부적 교체를 미리 시도하고 능력치 변화, 필요 재료, 비용과 예상 피해량을 확인할 수 있습니다.
- **공유** 장비 이름의 각 부분에 다른 색을 적용했습니다. 일반 링크나 HVUT 형식의 포럼용 링크를 복사할 수 있습니다.
- **전투** 몬스터 테두리와 번호에 웹 버전과 같은 색상을 적용해 대상을 구분하기 쉬워졌습니다.
- **리들 마스터** 이미지를 회전하거나 확대·축소하고 대비와 선명도를 조절할 수 있습니다.

### 오류 수정

- **무작위 전투** 일부 팝업 링크를 인식하지 못해 전투를 감지하지 못하던 문제를 수정했습니다.
- **능력치** 캐릭터 능력치 배분 화면과 장비 정보에서 일부 수치가 누락되던 문제를 수정했습니다.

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
