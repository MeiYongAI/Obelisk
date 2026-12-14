---
name: obelisk-battle-config
description: Obelisk Android용 HentaiVerse 자동 전투 설정(.obelisk.json)을 만들고 수정하거나 설명하고 검사한다. 전투 스타일, 회복 기준, 행동 우선순위, 대상 선택을 노드 캔버스에서 가져올 수 있는 obelisk-battle-program 형식으로 변환한다.
---

# Obelisk 전투 설정 작성

[형식](format.md)과 [입문 예시](../../skills/obelisk-battle-config/assets/starter.obelisk.json)를 읽는다. 사용자가 내보낸 설정이나 예시를 바탕으로 요청에 없는 규칙, 그룹, 활성 상태와 순서를 유지한다. 데이터 파일만 다룬다. 게임 연결이나 로그인 정보는 필요 없다.

## 한 턴의 판단 구성

1. 세계, 전투 스타일, 전투 유형, 사용 가능한 자원을 확인한다. 경계값 포함 여부와 회복 불가 시 공격할지 기다릴지 등 결과에 영향을 주는 누락 정보를 한 번에 묻는다. 예시를 원하면 가정을 밝힌다.
2. 조건, 행동, 대상을 우선순위대로 정리한다. 조건에 맞고 실행 가능한 첫 행동만 선택한다. 무조건 행동이 뒤의 규칙을 가리는지, 자원이 반복 소모되는지 확인한다. 소모품, 도주, 직접 조작 대기는 요청한 경우에 추가한다.
3. 단순 기준은 `conditions`, 복합 조건은 `when`, 대상은 `target`과 `scores`를 쓴다. `move`와 `choice`는 [행동 목록](../../skills/obelisk-battle-config/references/actions.json)과 대소문자까지 대조한다. 모르는 이름은 게임 내 표기나 내보낸 파일을 요청한다.
4. 기준 미만과 같은 값, 재사용 대기, 대상 정보 누락, 실행 불가를 검토한다. 낮은 HP에서 공격하지 않도록 하려면 회복 직후에 같은 조건의 `Wait`를 넣고 그 뒤에 공격을 둔다. HP를 모를 때의 처리는 별도로 확인한다. [아레나 예시](../../skills/obelisk-battle-config/assets/arena.obelisk.json)를 참고한다.

## 검사 및 전달

- UTF-8 `이름.obelisk.json` 하나와 우선순위 요약을 제공한다. 텍스트라면 전체 JSON 블록 하나와 저장 방법을 제공한다. JSON만 요청하면 JSON만 출력한다.
- Python 3.10 이상에서 Skill 폴더의 `python scripts/check.py <path>`를 실행하고 오류를 수정한 뒤 재검사한다. 프로젝트 가상 환경이 있다면 사용한다. 구조와 행동 이름을 확인하며 표현식 해석과 보유 자원은 별도로 확인한다.
- 소스와 테스트 환경이 있다면 `OBELISK_CONFIG_FILE`에 절대 경로를 설정하고 `gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest.checkSelectedFile" --rerun-tasks`를 실행한다. 환경 변수를 복구하고 실제 실행한 검사 결과만 보고한다.
- **설정 → 전투 → 전투 설정 → 가져오기** 경로를 안내한다. 자원과 순서 확인, 적용, 매 라운드 시작, 인증 및 자동 매칭 연결은 사용자가 직접 진행한다.
