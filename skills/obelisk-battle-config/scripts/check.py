"""检查 Obelisk 原生战斗配置的文件结构，使用标准库，无需联网。"""

import argparse
import json
from pathlib import Path

MESSAGES = json.loads(Path(__file__).with_name('messages.json').read_text(encoding='utf-8'))
ACTIONS = json.loads((Path(__file__).resolve().parents[1] / 'references/actions.json').read_text(encoding='utf-8'))
WORLDS = {'Persistent', 'Isekai'}
BUILDS = {'OneHanded', 'OneHandedMage', 'TwoHanded', 'TwoHandedMage', 'DualWield',
          'DualWieldMage', 'Niten', 'NitenMage', 'Staff', 'Unarmed'}
SCENES = {'General', 'Arena', 'Encounter', 'Colosseum', 'Battle1000', 'Item', 'Tower'}
PERCENT = {'Health', 'Mana', 'Spirit', 'Charge'}


def require(valid: bool, message: str) -> None:
    """遇到不符合格式的值时报告原因并停止。

    Args:
        valid (bool): 约束是否成立。
        message (str): 定位到字段的错误说明。
    Returns:
        None: 满足约束时返回。
    Callers:
        check.py 的 validate、check_block、unique_object。
    """
    if not valid:
        raise ValueError(message)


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
    for key in ('move', 'choice', 'aim', 'group', 'when', 'reason'):
        require(isinstance(row.get(key), str), label + key + ' ' + MESSAGES['string'])
    require(row['choice'] in ACTIONS.get(row['move'], []), label + MESSAGES['action'])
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
    for test in row['conditions']:
        require(isinstance(test, list) and len(test) == 3, label + MESSAGES['triple'])
        reading, op, n = test
        require(isinstance(reading, str) and reading in PERCENT | {'Enemies', 'Round'}, label + MESSAGES['reading'])
        require(op in ('Below', 'AtLeast'), label + MESSAGES['operator'])
        require(type(n) is int and 0 <= n <= (100 if reading in PERCENT else 2147483647), label + MESSAGES['threshold'])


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
    version = root.get('version')
    require(type(version) is int and version in (5, 6), MESSAGES['version'])
    data = root.get('program')
    require(isinstance(data, dict) and expressions([data.get('name')]), MESSAGES['name'])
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
        names = set()
        for entry in obj['values']:
            require(isinstance(entry, dict) and entry.get('scope') in ('let', 'wave', 'fight', 'slotvar')
                    and expressions([entry.get('name'), entry.get('value')]), MESSAGES['declaration'].format(group=group))
            require(entry['name'] not in names, MESSAGES['repeated'].format(group=group))
            names.add(entry['name'])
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
