# AI로 전투 설정 만들기

캐릭터와 전투 방식을 설명하면 AI가 Skill의 명세, 예시, 검사 도구를 사용해 `.obelisk.json` 파일을 만듭니다. 내용을 직접 확인하고 Obelisk로 가져오세요. 계정, 비밀번호, 쿠키, 게임 페이지는 AI에 보내지 마세요.

## Skill 설치하기

[한국어 Skill](https://meiyongai.github.io/Obelisk/ko/downloads/obelisk-battle-config.zip)을 받아 압축을 풉니다.

- Skill을 지원하는 도우미라면 `obelisk-battle-config` 폴더 전체를 스킬 디렉터리에 넣습니다. `SKILL.md`, `references`, `assets`, `scripts`, `agents`의 상대 위치를 유지하고 스킬을 다시 불러와 이름으로 호출하세요.
- 파일을 올릴 수 있다면 `SKILL.md`, `references/format.md`, `references/actions.json`, `assets/starter.obelisk.json`을 첨부하고 해당 명세를 따르도록 요청하세요. 기존 설정을 수정하려면 내보낸 JSON도 첨부합니다.

## 요청 예시

```text
$obelisk-battle-config로 Obelisk 전투 설정을 만들어 주세요.
일반 세계 아레나에서 한손을 사용하고 체력 물약을 장착했습니다.
HP가 40% 미만이면 물약을 시도하고, 쓸 수 없으면 직접 조작을 기다리세요.
40% 이상이면 HP 비율을 알 수 있는 적 중 비율이 가장 낮은 적을 공격하세요.
내 HP를 알 수 없을 때도 기다리세요. 다른 아이템이나 주문은 쓰지 마세요.
완전한 .obelisk.json 파일을 주고 실제로 실행한 검사를 알려 주세요.
```

세계와 전투 스타일, 전투 유형, 자원을 상황에 맞게 바꾸세요. 경계값 포함 여부와 행동이 불가능할 때의 처리 방법, 대상 우선순위를 명시합니다. 코드 블록을 받으면 표시 기호를 빼고 JSON 본문만 UTF-8로 저장하세요.

## 결과 확인하기

[규칙 4개가 담긴 예시](https://meiyongai.github.io/Obelisk/ko/downloads/arena.obelisk.json)와 비교하세요.

| 상황 | 예상 행동 |
| --- | --- |
| HP를 알 수 없음 | 직접 조작 대기 |
| HP 39%, 물약 사용 가능 | 물약 사용 |
| HP 39%, 물약 재사용 대기 중 | 직접 조작 대기 |
| HP 40% 이상 | HP 비율을 알 수 있는 적 중 가장 낮은 적을 공격 |

파일에 설정이 하나만 있고 공격이 회복과 대기 뒤에 있는지 확인합니다. HP를 읽지 못하는 상황은 별도 조건이 필요합니다. Python 3.10 이상이 있다면 압축을 푼 Skill 폴더에서 실제 파일 경로로 바꿔 실행하세요.

```powershell
python scripts/check.py my.obelisk.json
```

검사 도구는 구조, 태그, 기준값, 행동 이름을 확인합니다. 표현식 문법은 Obelisk가 가져올 때 검사합니다. 스킬과 아이템 수량, 재사용 대기시간은 직접 확인하세요.

## 가져와서 시작하기

1. 해당 세계에서 **설정 → 전투 → 전투 설정 → 가져오기**로 JSON을 선택하세요. Skill ZIP 파일은 가져올 수 없습니다.
2. 이름을 눌러 **규칙 순서**를 확인하고 필요하면 [캔버스](battle.md)에서 수정한 뒤 저장하세요.
3. **적용**을 누르거나 **자동 매칭**을 지정합니다. 기본적으로 라운드마다 **자동**을 누릅니다.

가져오지 못하면 파일에 HTML이나 Markdown이 섞였는지 살핀 뒤 AI에 [파일 형식](format.md)에 맞춰 행동 이름과 버전, 표현식을 검토하도록 요청하세요.
