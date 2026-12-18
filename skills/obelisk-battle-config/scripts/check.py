"""检查 Obelisk 原生战斗配置的文件结构，使用标准库，无需联网。"""

import argparse
import json
import re
from pathlib import Path

MESSAGES = json.loads(Path(__file__).with_name('messages.json').read_text(encoding='utf-8'))
ACTIONS = json.loads((Path(__file__).resolve().parents[1] / 'references/actions.json').read_text(encoding='utf-8'))
WORLDS = {'Persistent', 'Isekai'}
BUILDS = {'OneHanded', 'OneHandedMage', 'TwoHanded', 'TwoHandedMage', 'DualWield',
          'DualWieldMage', 'Niten', 'NitenMage', 'Staff', 'Unarmed'}
SCENES = {'General', 'Arena', 'Encounter', 'Colosseum', 'Battle1000', 'Item', 'Tower'}
PERCENT = {'Health', 'Mana', 'Spirit', 'Charge'}

# BattleProgramStore.readProgramDraft excludes TacticSyntax.fields and logical operators.
RESERVED = set(("hp mp sp oc health mana spirit maxHealth maxMana maxSpirit alive enemies defeated level "
                "round rounds left floor stance slot enemyLevel targetHP targetMP targetSP targetHealth targetMax "
                "power age boss bosses activeBosses defeatedBosses lastSlot timed monsterLevel bonus true false "
                "and or not").split())
BLOCK_KEYS = {'enabled', 'conditions', 'move', 'choice', 'aim', 'group', 'when', 'scores', 'reason',
              'target', 'scope', 'scene'}


def require(valid: bool, message: str) -> None:
    """遇到不符合格式的值时报告原因并停止。

    Args:
        valid (bool): 约束是否成立。
        message (str): 定位到字段的错误说明。
    Returns:
        None: 满足约束时返回。
    Callers:
        check.py 的 validate、check_block、unique_object、check_keys。
    """
    if not valid:
        raise ValueError(message)


def check_keys(obj: dict, allowed: set[str], path: str) -> None:
    """定位不属于交换格式、导入后可能丢失的字段。

    Args:
        obj (dict): 已确认类型的配置对象。
        allowed (set[str]): 当前层级可导出的字段名。
        path (str): 对象路径或规则编号。
    Returns:
        None: 所有字段均属于交换格式时返回。
    Callers:
        check.py:validate、check_block。
    """
    extra = obj.keys() - allowed
    require(not extra, f'{path}: ' + MESSAGES['unknown'].format(keys=', '.join(sorted(extra))))


def unique_object(pairs: list) -> dict:
    """拒绝重复的 JSON 键，避免后一个值覆盖前一个值。

    Args:
        pairs (list): 当前对象的键值对。
    Returns:
        dict: 已检查的对象。
    Callers:
        check.py:validate 通过 json.loads 调用。
    """
    result = {}
    for key, value in pairs:
        require(key not in result, MESSAGES['duplicate'].format(key=key))
        result[key] = value
    return result


def expressions(values: object) -> bool:
    """判断表达式数组是否由非空字符串构成。

    Args:
        values (object): JSON 字段值。
    Returns:
        bool: 字段是否满足类型约束，不检查表达式语法。
    Callers:
        check.py 的 validate、check_block。
    """
    return isinstance(values, list) and all(isinstance(x, str) and x.strip() for x in values)


def check_block(row: dict, index: int, version: int, groups: dict) -> None:
    """检查单条规则的必填字段、动作及阈值。

    Args:
        row (dict): 一条动作规则。
        index (int): 从 1 开始的规则编号。
        version (int): 配置文件版本。
        groups (dict): 可用的共用设置。
    Returns:
        None: 规则结构检查通过时返回。
    Callers:
        check.py:validate。
    """
    label = MESSAGES['rule'].format(index=index) + ' '
    require(isinstance(row, dict), label + MESSAGES['object'])
    check_keys(row, BLOCK_KEYS, label.rstrip())
    for key in ('move', 'choice', 'aim', 'group', 'when', 'reason'):
        require(isinstance(row.get(key), str), label + key + ' ' + MESSAGES['string'])
    require(row['choice'] in ACTIONS.get(row['move'], []),
            label + f"{row['move']!r} / {row['choice']!r}: " + MESSAGES['action'])
    require(row['aim'] in ('First', 'Last', 'Lowest'), label + MESSAGES['aim'])
    require(row['group'] == '' or row['group'] in groups, label + MESSAGES['group'])
    require(row['when'].strip() != '' and expressions(row.get('scores')), label + MESSAGES['expression'])
    require('target' not in row or expressions([row['target']]), label + MESSAGES['target'])
    for key, allowed in [('scope', BUILDS), ('scene', SCENES)]:
        require(key not in row or isinstance(row[key], str) and row[key] in allowed, label + key + ' ' + MESSAGES['invalid'])
    if version == 6:
        require(type(row.get('enabled')) is bool, label + MESSAGES['enabled'])
    else:
        require(row.get('enabled', True) is True, label + MESSAGES['disabled'])
    require(isinstance(row.get('conditions'), list), label + MESSAGES['array'])
    for pos, test in enumerate(row['conditions']):
        field = f'{label}conditions[{pos}]: '
        require(isinstance(test, list) and len(test) == 3, field + MESSAGES['triple'])
        reading, op, n = test
        require(isinstance(reading, str) and reading in PERCENT | {'Enemies', 'Round'}, field + MESSAGES['reading'])
        require(op in ('Below', 'AtLeast'), field + MESSAGES['operator'])
        require(type(n) is int and 0 <= n <= (100 if reading in PERCENT else 2147483647), field + MESSAGES['threshold'])


def validate(path: Path) -> int:
    """检查一个拟交付的文件，失败时抛出带字段名的异常。

    Args:
        path (Path): 候选配置文件。
    Returns:
        int: 文件中的规则数，包含停用的规则。
    Callers:
        check.py 命令行入口。
    """
    require(path.stat().st_size <= 1048576, MESSAGES['size'])
    root = json.loads(path.read_text(encoding='utf-8-sig'), object_pairs_hook=unique_object)
    require(isinstance(root, dict) and root.get('format') == 'obelisk-battle-program', MESSAGES['format'])
    check_keys(root, {'format', 'version', 'program'}, '$')
    version = root.get('version')
    require(type(version) is int and version in (5, 6), MESSAGES['version'])
    data = root.get('program')
    require(isinstance(data, dict) and expressions([data.get('name')]), MESSAGES['name'])
    check_keys(data, {'name', 'worldTags', 'buildTags', 'sceneTags', 'variables', 'blocks'}, 'program')
    for key, allowed in [('worldTags', WORLDS), ('buildTags', BUILDS), ('sceneTags', SCENES)]:
        tags = data.get(key)
        require(expressions(tags) and len(tags) > 0 and len(set(tags)) == len(tags) and set(tags) <= allowed,
                key + ' ' + MESSAGES['tags'])
    require('General' not in data['sceneTags'] or len(data['sceneTags']) == 1, MESSAGES['general'])
    groups = data.get('variables')
    require(isinstance(groups, dict), MESSAGES['variables'])
    for group, obj in groups.items():
        require(isinstance(obj, dict) and expressions(obj.get('guards')) and isinstance(obj.get('values'), list),
                MESSAGES['values'].format(group=group))
        prefix = f'program.variables[{group!r}]'
        check_keys(obj, {'guards', 'values'}, prefix)
        names = set()
        for pos, entry in enumerate(obj['values']):
            field = f'{prefix}.values[{pos}]'
            require(isinstance(entry, dict) and entry.get('scope') in ('let', 'wave', 'fight', 'slotvar')
                    and expressions([entry.get('name'), entry.get('value')]),
                    f'{field}: ' + MESSAGES['declaration'].format(group=group))
            check_keys(entry, {'scope', 'name', 'value'}, field)
            name = entry['name']
            require((name[0].isalpha() or name[0] == '_') and re.fullmatch(r'\w+', name) is not None
                    and name not in RESERVED, f'{field}.name: {name!r} ' + MESSAGES['invalid'])
            require(name not in names, f'{field}.name: {name!r} ' + MESSAGES['repeated'].format(group=group))
            names.add(name)
    rows = data.get('blocks')
    require(isinstance(rows, list) and len(rows) > 0, MESSAGES['empty'])
    for index, row in enumerate(rows, 1):
        check_block(row, index, version, groups)
    return len(rows)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=MESSAGES['help'])
    parser.add_argument('files', type=Path, nargs='+')
    for filename in parser.parse_args().files:
        try:
            count = validate(filename)
        except (OSError, ValueError) as error:
            parser.error(f'{filename} — {error}')
        print(MESSAGES['passed'].format(filename=filename, count=count))
