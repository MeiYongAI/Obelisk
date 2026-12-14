# 전투 설정 파일 형식

UTF-8 `.obelisk.json` 파일 하나에 설정 하나만 넣습니다. 최대 크기는 1 MiB(1,048,576바이트)입니다. 필수 항목을 유지하고 식별자의 대소문자를 구분하세요. [입문 예시](../../skills/obelisk-battle-config/assets/starter.obelisk.json)

## 파일과 태그

최상위 항목은 `format`, `version`, `program`입니다. `format`은 `obelisk-battle-program`입니다. 모든 규칙이 켜져 있으면 정수 `5`를 쓰며 `enabled`는 생략할 수 있지만 `false`일 수 없습니다. 꺼진 규칙이 있으면 `6`을 쓰고 모든 규칙에 불리언 `enabled`를 넣습니다. `program.name`은 양끝 공백을 빼고 비어 있으면 안 됩니다. 각 태그 배열에는 중복 없는 문자열이 하나 이상 필요합니다.

| 필드 | 허용 값 |
| --- | --- |
| `worldTags` | `Persistent`, `Isekai` |
| `buildTags` | `OneHanded`, `TwoHanded`, `DualWield`, `Niten`, `Staff`, `Unarmed`, `OneHandedMage`, `TwoHandedMage`, `DualWieldMage`, `NitenMage` |
| `sceneTags` | `General`, `Arena`, `Battle1000`, `Item`, `Tower`, `Colosseum`, `Encounter` |

`General`은 단독으로 씁니다. 태그는 용도 설명이며 자동 매칭은 앱에서 지정합니다. 로컬 `id`, 캔버스 `layout`, 계정, 페르소나 및 장비 세트 연결은 제외합니다. 공통 설정이 없으면 `variables`는 `{}`입니다. `blocks`는 우선순위 순서의 배열입니다. 빈 배열은 저장만 가능하며 적용할 수 없습니다.

## 규칙 필드

| 필드 | 의미 |
| --- | --- |
| `enabled` | `true`이면 검사하고 `false`이면 유지한 채 건너뜁니다. |
| `conditions` | 세 요소로 된 조건을 모두 만족해야 합니다. 기준이 없으면 `[]`입니다. |
| `move`, `choice` | 행동 유형과 이름입니다. 이름이 비어 있어도 `choice`가 필요합니다. |
| `aim` | 첫 적 `First`, 마지막 적 `Last`, 알려진 HP 비율이 가장 낮은 적 `Lowest`입니다. 자신에게 쓰는 행동은 `First`입니다. |
| `group` | 공통 설정 키입니다. 그룹이 없으면 빈 문자열입니다. |
| `when` | 플레이어 기준의 표현식 문자열입니다. `conditions`와 함께 적용하며 추가 조건이 없으면 `"true"`입니다. |
| `scores` | 대상 평가식 배열입니다. `[]`이면 `aim`을 사용합니다. 순서대로 비교해 처음 차이가 나는 값이 큰 적을 선택하고 동점이면 먼저 나온 적을 고릅니다. |
| `reason` | `Wait`에 표시할 문구입니다. 그 외에는 빈 문자열입니다. |

선택 필드 `target`은 각 적을 거르고 `scope`는 전투 스타일, `scene`은 특정 전투 유형을 제한합니다. 쓰지 않으면 생략하세요. 이때 `General`은 모든 유형을 뜻하지 않습니다. 세계를 제한하려면 `when`에 `world("Persistent")`를 씁니다.

`[["Health", "Below", 40], ["Enemies", "AtLeast", 2]]` 는 HP 40% 미만이고 선택할 수 있는 적이 둘 이상이라는 뜻입니다. `Below`는 미만, `AtLeast`는 이상입니다. `Health`, `Mana`, `Spirit`, `Charge`는 0~100 사이 정수 백분율이고 `Enemies`와 `Round`는 음이 아닌 정수입니다. 알 수 없는 값은 조건을 통과하지 못합니다.

## 행동 이름

| `move` | `choice` |
| --- | --- |
| `Attack`, `Defend`, `Focus`, `Spirit`, `Wait` | `""` 순서대로 공격, 방어, 집중, 태세 전환, 직접 조작 대기입니다. |
| `Item` | `Health Potion`, `Mana Draught`, `Spirit Gem` |
| `Skill` | `Shield Bash`, `Great Cleave`, `Scan`, `Flee` |
| `Spell` | `Cure`, `Regen`, `Imperil`, `Elemental tier 3` |

[전체 행동 목록](../../skills/obelisk-battle-config/references/actions.json) 에서 행동 유형에 맞는 이름을 정확히 선택하세요. `Attack`, `Flee` 외의 스킬과 적에게 쓰는 주문에 대상이 필요합니다. `Elemental tier 1`부터 `Elemental tier 3`까지는 장비의 마법 피해가 가장 높은 속성을 사용합니다. 행동이 불가능하거나 대상이 없으면 다음으로 넘어갑니다. `Wait`는 사용자에게 조작을 넘기며 일치하는 규칙이 없으면 아무것도 보내지 않습니다.

## 표현식과 대상

표현식마다 최대 256토큰, 파서 재귀 깊이는 최대 40입니다. 0은 거짓입니다. 알려진 값이면서 0이 아닌 조건만 통과합니다. JSON 안의 문자열 인수에 쓰는 큰따옴표는 이스케이프하세요. 다음 연산자와 괄호를 사용합니다.

`and` `or` `not` `==` `!=` `<` `<=` `>` `>=` `+` `-` `*` `/` `%` `( )`

```json
{
  "when": "mp >= 25 and scene(\"Arena\")",
  "target": "known(targetHP) and targetHP > 0",
  "scores": ["boss", "-targetHP"]
}
```

아레나에서 MP가 25% 이상이면 보스를 우선하고 다음으로 HP 비율이 낮은 적을 고릅니다. 평가값 하나라도 알 수 없으면 그 적을 제외합니다. `hp`는 자신, `targetHP`는 적을 뜻합니다.

- `hp`, `mp`, `sp`, `oc`는 백분율입니다. `health`, `mana`, `spirit`, `maxHealth`, `maxMana`, `maxSpirit`는 실제 수치입니다. `stance`는 태세 활성 여부입니다.
- `alive`는 선택 가능한 적 수, `enemies`는 전체 적 수입니다. `round`, `rounds`, `left`는 현재, 전체, 이후 라운드 수입니다. `slot`, `targetHP`, `targetMP`, `targetSP`, `boss`, `effect("Imperiled")`는 적 정보가 필요합니다. 플레이어 조건은 `count(boss) > 0`처럼 씁니다.
- `ready("Cure")`는 사용 가능 여부, `cooldown("Cure")`는 재사용 대기시간을 확인합니다. `buff("Regen")`과 `effect("Imperiled")`는 남은 턴 수를 반환합니다. 효과가 없으면 -1, 영구 또는 자동 시전은 9999, 기간을 읽지 못하면 알 수 없는 값입니다. 효과가 없을 때는 `buff("Regen") < 0`을 씁니다.
- `known(x)`로 알 수 없는 값과 0을 구분합니다. `default(x, y)`는 알 수 없을 때 `y`를 씁니다. `between(x, a, b)`는 양끝을 포함하고 `if(test, yes, no)`는 조건에 따라 값을 고릅니다.

## 공통 설정

아래는 `program.variables` 전체입니다. `group`이 `""`인 규칙에서 `when`에 `"需要治疗"`를 쓸 수 있습니다.

```json
{
  "": {
    "values": [{"scope": "let", "name": "需要治疗", "value": "hp <= 40"}],
    "guards": ["known(hp)"]
  }
}
```

각 그룹에는 `values`와 `guards` 배열이 필요합니다. 변수는 참조하기 전에 순서대로 선언합니다. 이름은 문자나 밑줄로 시작하고 이후에는 숫자도 허용합니다. 한자를 쓸 수 있지만 이름이 중복되거나 내장 필드와 논리 키워드를 덮어쓰면 안 됩니다. 조건 하나라도 통과하지 못하면 조건 없는 공격을 포함해 그룹 전체를 건너뜁니다.

`let`은 판단할 때마다 계산합니다. `wave`는 이번 라운드, `fight`는 전투 종료까지, `slotvar`는 적별로 이번 라운드 동안 상태를 유지합니다. `prior("name")`은 상태 변수의 이전 값을 읽습니다. 첫 값은 모를 수 있으므로 `default(prior("lastHP"), hp)`처럼 처리합니다.
