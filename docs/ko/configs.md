# 전투 설정 모음

`.obelisk.json` 파일 하나를 내려받아 **설정 → 전투 → 전투 설정 → 가져오기**에서 여세요. 세계, 장비, 스킬과 소모품을 확인한 후 **적용**을 누르세요. 각 라운드마다 **자동**을 직접 시작해야 합니다.

## JPX 기본 설정

JPX 2026.11.11의 기본 설정 중 네 가지에 규칙이 있으며 나머지 일곱 칸은 비어 있습니다. 지팡이 설정은 마법 피해량에 따라 속성을 선택하므로 장비와 사용 가능한 주문을 먼저 확인하세요.

| 다운로드 | 규칙 수 | 사용 범위 |
| --- | ---: | --- |
| [JPX 한손 기본](https://meiyongai.github.io/Obelisk/ko/downloads/jpx-1h.obelisk.json) | 32 | 일반 세계와 이세계 |
| [JPX 한손 탑](https://meiyongai.github.io/Obelisk/ko/downloads/jpx-1h-tower.obelisk.json) | 32 | 이세계 탑 |
| [JPX 양손 기본](https://meiyongai.github.io/Obelisk/ko/downloads/jpx-2h.obelisk.json) | 45 | 일반 세계와 이세계 |
| [JPX 지팡이 기본](https://meiyongai.github.io/Obelisk/ko/downloads/jpx-staff.obelisk.json) | 34 | 일반 세계와 이세계 |

## 이세계 양손 설정

| 다운로드 | 규칙 수 | 사용 범위 |
| --- | ---: | --- |
| [이세계 양손 1.9 · 수동 판단](https://meiyongai.github.io/Obelisk/ko/downloads/isekai-2h-1.9-manual.obelisk.json) | 86 | 탑과 아이템 세계, 위급할 때 직접 조작 |
| [이세계 양손 1.9 · 자동 회복](https://meiyongai.github.io/Obelisk/ko/downloads/isekai-2h-1.9-auto.obelisk.json) | 86 | 탑과 아이템 세계, 긴급 보급 시도 |
| [이세계 양손 · 그라인드 페스트](https://meiyongai.github.io/Obelisk/ko/downloads/isekai-2h-grindfest.obelisk.json) | 43 | 그라인드 페스트에서 레벨에 따라 보급하고 적의 상태에 맞춰 스킬 선택 |

### 1.9 버전 선택하기

처음에는 **수동 판단**을 권장합니다. HP가 매우 낮고 회복할 수 없으면 멈추고 직접 조작할 수 있습니다. **자동 회복**은 조건에 따라 추가로 두루마리와 영약을 사용합니다. 보호가 부족하면 멈출 수 있습니다. 두 설정 모두 일반 보급에 아이템을 사용합니다.

레벨 차이에 따라 다섯 단계 중 하나를 선택합니다. 공통 설정에서 `autoRecovery`는 긴급 보급을 제어하며 `tier = 0`은 자동 선택입니다. 탑과 아이템 세계는 파일을 공유합니다. 그라인드 페스트 설정은 따로 가져와 연결하세요.

## 변환 안내

편집 가능한 기본 규칙으로 동작하며 JPX 스크립트를 실행하지 않습니다. 대상 선택과 행동을 합치거나 조건을 나누므로 규칙 수가 달라집니다. 오프라인 재생으로 일부 상황을 검증했습니다. 장비, 효과, 기록된 턴에 따라 결과가 달라지므로 익숙한 전투에서 먼저 시험하세요.

[전투 설정 만들기](battle.md) · [AI Skill](ai-guide.md)
