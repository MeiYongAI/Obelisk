"""Extract string dictionaries without evaluating the source userscript."""
from argparse import ArgumentParser
from pathlib import Path
import json
import re


class JsRegex:
    def __init__(self, pattern, flags):
        self.pattern, self.flags = pattern, flags


class Expression:
    def __init__(self, text):
        self.text = text


class LiteralReader:
    """Read the userscript's data literals; never evaluate JavaScript."""
    def __init__(self, source, variable):
        self.source = source
        self.pos = re.search(r'const\s+' + variable + r'\s*=\s*', source).end()

    def skip(self):
        while True:
            match = re.match(r'\s+|//[^\n]*|/\*[\s\S]*?\*/', self.source[self.pos:])
            if not match:
                return
            self.pos += len(match.group())

    def string(self):
        quote = self.source[self.pos]
        self.pos += 1
        result = []
        while self.pos < len(self.source):
            char = self.source[self.pos]
            self.pos += 1
            if char == quote:
                return ''.join(result)
            if char != '\\':
                result.append(char)
                continue
            char = self.source[self.pos]
            self.pos += 1
            if char in 'ux':
                size = 4 if char == 'u' else 2
                result.append(chr(int(self.source[self.pos:self.pos + size], 16)))
                self.pos += size
            elif char not in '\r\n':
                result.append({'n': '\n', 'r': '\r', 't': '\t', 'b': '\b', 'f': '\f', 'v': '\v'}.get(char, char))
        raise ValueError('Unterminated string')

    def regex(self):
        self.pos += 1
        start = self.pos
        in_class = False
        while self.pos < len(self.source):
            char = self.source[self.pos]
            if char == '\\':
                self.pos += 2
                continue
            if char == '[':
                in_class = True
            elif char == ']':
                in_class = False
            elif char == '/' and not in_class:
                pattern = self.source[start:self.pos].replace(r'\/', '/')
                self.pos += 1
                flags = re.match('[gimsuy]*', self.source[self.pos:]).group()
                self.pos += len(flags)
                return JsRegex(pattern, flags)
            self.pos += 1
        raise ValueError('Unterminated regex')

    def expression(self):
        start = self.pos
        stack = []
        while self.pos < len(self.source):
            char = self.source[self.pos]
            if char in "'\"`":
                self.string()
                continue
            if self.source.startswith(('//', '/*'), self.pos):
                self.skip()
                continue
            if char in '([{':
                stack.append(char)
            elif char in ')]}':
                if not stack:
                    break
                stack.pop()
            elif char in ',;' and not stack:
                break
            self.pos += 1
        return Expression(self.source[start:self.pos].strip())

    def value(self):
        self.skip()
        char = self.source[self.pos]
        if char in "'\"":
            return self.string()
        if char == '/':
            return self.regex()
        if char == '{':
            self.pos += 1
            result = {}
            while True:
                self.skip()
                if self.source[self.pos] == '}':
                    self.pos += 1
                    return result
                if self.source[self.pos] in "'\"":
                    key = self.string()
                else:
                    key = re.match(r'[A-Za-z_$][\w$]*', self.source[self.pos:]).group()
                    self.pos += len(key)
                self.skip()
                assert self.source[self.pos] == ':', self.source[self.pos:self.pos+80]
                self.pos += 1
                result[key] = self.value()
                self.skip()
                if self.source[self.pos] == ',':
                    self.pos += 1
                elif self.source[self.pos] != '}':
                    raise ValueError(self.source[self.pos:self.pos+80])
        if char == '[':
            self.pos += 1
            result = []
            while True:
                self.skip()
                if self.source[self.pos] == ']':
                    self.pos += 1
                    return result
                result.append(self.value())
                self.skip()
                if self.source[self.pos] == ',':
                    self.pos += 1
                elif self.source[self.pos] != ']':
                    raise ValueError(self.source[self.pos:self.pos+80])
        expression = self.expression()
        if re.fullmatch(r'\d+', expression.text):
            return int(expression.text)
        return expression


# Native labels and the source userscript's battle-log sentences, represented as data.
# Only explicitly typed game-term captures are translated; actor/persona names stay literal.
NATIVE_TERMS = {
    'Primary Stat Bonus Limit': '主要属性奖励上限', 'Trophy Value Offered': '累计献祭奖杯价值', 'Rules': '规则',
    'Equip Winner': '装备中奖者', 'Core Winner': '核心中奖者', 'Winner': '获奖者',
    'Current Drawing': '本期彩票',
    'Character': '角色', 'Bazaar': '集市', 'Battle': '战斗', 'Armory': '军械库',
    'Stat Fusion': '属性融合', 'Arena': '竞技场', 'Persistent': '永久世界', 'Isekai': '异世界',
    'Credits': 'Credits', 'Credit': 'Credits', 'Attribute Points': '属性点',
    'Attributes': '属性', 'Proficiencies': '熟练度',
    'Equipment': '装备', 'Inventory': '物品栏', 'Persona': '人格', 'Personas': '人格',
    'Battle Rounds': '战斗场次', 'World Level': '道具界等级', 'Monster LVL': '怪物等级',
    'World Seeds': '世界之种', 'Difficulty': '难度', 'Health': '生命', 'Magic': '魔力',
    'N/A': '不适用',
    'Elemental': '元素', 'Protection': '保护', 'Warding': '护佑', 'Swiftness': '迅捷', 'Focus': '专注',
    'hit': '击中', 'hits': '击中', 'crit': '暴击', 'crits': '暴击',
    'glance': '擦过', 'glances': '擦过', 'glanced': '擦过', 'dodges': '闪避', 'parries': '招架',
    'partially parries': '部分招架', 'block and partially parry': '格挡并部分招架',
    'block and parry': '格挡并招架', 'partially block and parry': '部分格挡并招架',
    'you block and partially parry the attack': '你格挡并部分招架了攻击',
    'you partially block and partially parry the attack': '你部分格挡并部分招架了攻击',
    'you partially block and resist the attack': '你部分格挡并抵抗了攻击',
    'you partially block the attack': '你部分格挡了攻击', 'you partially parry the attack': '你部分招架了攻击',
    'you resist the attack': '你抵抗了攻击', 'you take': '你受到',
    'Spirit Stance Disabled': '灵动架势已关闭。', 'Spirit Stance Engaged': '灵动架势已开启。',
    'Spirit Stance Exhausted': '灵动架势已耗尽。', 'You have escaped from the battle.': '你已逃离战斗。',
    'Spark of Life fails due to insufficient Spirit!': '生命火花因灵力不足而失效！',
    'You have been defeated.': '你已被击败。', 'You are Victorious!': '你胜利了！',
    'The potential of your equipment has grown!': '你的装备潜能提升了！',
    'Spark of Life saves you from the brink of defeat!': '生命火花将你从败北边缘救回！',
}

# The skill destination and its reset action use the same terms in every page scope.
ABILITY_TEXT = {
    'Abilities': '技能',
    'Reseting this ability is free this time. Proceed?': '本次免费重置此技能，继续吗？',
}

# pattern, Chinese template, game-term capture indices (all other captures remain raw)
# Native page text mirrors the information supplied by the server.
PAGE_TEXT = {
    'Restoratives': '补给',
    'Normal': '普通', 'Hard': '困难', 'Nightmare': '噩梦', 'Hell': '地狱',
    'Nintendo': '任天堂', 'IWBTH': 'I Wanna', 'PFUDOR': '彩虹小马',
    'The Tower is an Isekai-Only battle mode where the goal is to get as high as possible before the end of the season.':
        '塔楼是异世界专属的战斗模式，目标是在赛季结束前登上尽可能高的楼层。',
    'Ranking high in this mode at the end of the season will provide you with some permanent bonuses on HV Persistent.':
        '赛季结束时排名靠前，可在永久区获得永久加成。',
    'The difficulty and monster level in this battle mode is locked to each floor, with an increase in monster level, difficulty or number of rounds for each floor.':
        '每层的难度和怪物等级固定。楼层越高，怪物等级、难度或回合数也会提高。',
    'Here you can choose a custom font instead of the standard HentaiVerse font engine.':
        '可以选择使用自定义字体。',
    'This mostly affects how fast pages will render and how pretty they will look.':
        '字体会影响页面的显示效果和渲染速度。',
    'When you get too powerful to be challenged by the mobs on the normal difficulty, you can increase the Challenge Level here.':
        '普通难度的怪物失去挑战性后，可以在这里提高难度。',
    'Playing on a higher Challenge Level will increase the EXP you get from each mob, but the mobs have increased HP and hit harder':
        '在更高难度下，每只怪物提供的经验更多，生命值和伤害也更高',
    'Additional difficulty levels unlock as you level up.': '提升等级可解锁更多难度。',
    'After selecting a class, select the desired primary attack type of the monster to create it.':
        '选好种族和主要攻击类型后，即可创建怪物。',
    'You will then be able to feed it some crystals and name it to make it active in the game.':
        '给怪物喂食晶石并为它命名后，它就会出现在战斗中。',
}

BATTLE_ENTRY_RULES = {
    'Battle/rb': [
        (r'^You have ([\d,]+) tokens? of blood\.?$', '你有 $1 枚鲜血令牌。'),
        (r'^([\d,]+) tokens?$', '$1 枚鲜血令牌'),
    ],
    'Battle/tw': [
        (r'^([\d,]+)(?:st|nd|rd|th)$', '第 $1 名'),
        (r'^([\d,]+) \(([\d,]+) rounds?\)$', '第 $1 层（$2 回合）'),
    ],
    'Battle/gr': [
        (r'^A Grindfest consists of up to ([\d,]+) rounds? of battle\.$', '压榨界最多可挑战 $1 场。'),
        (r'^([\d,]+) rounds?$', '最多 $1 场'),
        (r'^([\d,]+) Stamina$', '体力消耗 $1'),
        (r'^Starting a Grindfest will consume ([\d,]+) points? of Stamina\.$', '进入压榨界消耗 $1 点体力。'),
        (r'^There is a small credit reward at the end, if you make it all the way through\.$',
         '通关可获得少量 Credits。'),
    ],
    'Battle/iw': [
        (r'^([\d,]+) rounds? · ', '$1 场 · '),
    ],
}

# Capture the full item stack; the client handles quantities inside or outside brackets.
BATTLE_STACK_END = r'((?:(?:an?|five|\d[\d,]*[x×]?) )?\[[^\[\]]+\])[.!]?$'

BATTLE_EFFECT_RULES = [
    {'text': 'Spirit Shield', 'value': '灵力盾'},
    {'pattern': r'^Penetrated Armor \(x(\d+)\)$', 'value': '穿甲 (x$1)'},
    {'pattern': r'^You have reached a high level of attunement with the arcane forces, increasing your (?:spell|magic) damage and crit multiplier by (\d+(?:\.\d+)?)%\.$', 'value': '你与奥术之力高度共鸣，法术伤害和暴击倍率提高 $1%。'},
    {'pattern': r'^You have been blessed by the RiddleMaster\. Your attack and magic damage are temporarily increased by (\d+(?:\.\d+)?)%\.$', 'value': '你获得了御谜士的祝福，攻击伤害和魔法伤害暂时提高 $1%。'},
    {'text': 'Mystical energies have converged on this target. Striking it with any magic spell will consume only half the normal mana.', 'value': '神秘能量汇聚在目标身上。对其施放任何法术只消耗一半魔力。'},
    {'text': 'You are running away.', 'value': '你正在逃离战斗。'},
    {'text': 'The limbs of the target have been frozen, causing slower movement. Wind resistance is lowered.', 'value': '目标的四肢被冻结，行动变慢，疾风抗性降低。'},
    {'pattern': r'^The target has been hastened, increasing its action speed by (\d+(?:\.\d+)?)%\.$', 'value': '目标的行动速度提高 $1%。'},
    {'pattern': r'^You are able to see the flow of life in all living beings, increasing your attack damage and crit multiplier by (\d+(?:\.\d+)?)%\.$', 'value': '你能看见生物体内的生命流动，攻击伤害和暴击倍率提高 $1%。'},
    {'text': 'The target has been imperiled, reducing physical and magical mitigation as well as elemental mitigation.', 'value': '目标陷入危境，物理、魔法和元素伤害减免均降低。'},
    {'text': 'The armor of this target has been breached, reducing its physical defenses.', 'value': '目标的护甲被击穿，物理防御降低。'},
    {'pattern': r'^Places a shield effect on the target, absorbing (\d+(?:\.\d+)?)% of the damage from all attacks\.$', 'value': '护盾可吸收目标受到的所有攻击伤害的 $1%。'},
    {'text': 'The Spirit Restorative is refreshing your spirit.', 'value': '灵力恢复剂正在恢复你的灵力。'},
    {'text': 'The holy effects of the spell are restoring your body.', 'value': '神圣法术正在恢复你的生命。'},
    {'text': 'The Health Restorative is regenerating your body.', 'value': '生命恢复剂正在恢复你的生命。'},
    {'text': 'The Mana Restorative is replenishing your magic reserves.', 'value': '魔力恢复剂正在恢复你的魔力。'},
    {'text': 'The skin of the target has been scorched, inhibiting its attack damage. Cold resistance is lowered.', 'value': '目标的皮肤被灼伤，攻击伤害和冰冷抗性降低。'},
    {'pattern': r'^A veil of shadows surrounds? the target, causing monsters to occasionally whiff, and boosting Evade by (\d+(?:\.\d+)?)%\.$', 'value': '暗影笼罩目标，使怪物的攻击有时会落空，并使目标的回避率提高 $1%。'},
    {'text': 'Any attack that would normally kill the target leaves it alive with a small amount of HP. The buff is removed when triggered.', 'value': '目标受到致命攻击时会保留少量生命值。触发后，此效果消失。'},
    {'pattern': r'^This protective veil activates for powerful blows that damage more than (\d+(?:\.\d+)?)% of your max HP, absorbing the remainder as spirit damage\.$', 'value': '单次攻击造成的伤害超过你生命上限的 $1% 时，灵力盾会将超出的伤害转为灵力损失。'},
    {'text': '(Scroll)', 'value': '（卷轴）'},
    {'text': 'Absorbing Ward', 'value': '吸收结界'},
    {'pattern': r'^Any attack that would normally kill the target leaves it alive with (\d+(?:\.\d+)?)% HP\. The buff is removed when triggered\.$', 'value': '目标受到致命攻击时会保留 $1% 的生命值。触发后，此效果消失。'},
    {'text': 'The next magical attack against the target will be absorbed and partially converted to MP.', 'value': '目标会吸收下一次受到的魔法攻击，并将部分伤害转化为魔力。'},
    {'text': 'The next magical attack against the target has a chance to be absorbed and partially converted to MP.', 'value': '目标有一定几率吸收下一次受到的魔法攻击，并将部分伤害转化为魔力。'},
]

BATTLE_RULES = [
    (r'^Time Bonus: Recovered ([\d,]+) HP, ([\d,]+) MP and ([\d,]+) SP\.$', '快速回答奖励：恢复 $1 点生命、$2 点法力和 $3 点灵力。', []),
    (r'^Your spike shield hits (.+) for ([\d,]+) points of (.+) damage\.$', '你的尖刺盾击中 $1，造成 $2 点$3伤害。', [3]),
    (r'^Your offhand attack ((?:\d+x-)?(?:hits|crits|glances)) (.+?), which (partially parries|parries), causing ([\d,]+) points of (.+) damage\.$', '你的副手攻击$1 $2，但对方$3，造成 $4 点$5伤害。', [1, 3, 5]),
    (r'^Your offhand attack ((?:\d+x-)?(?:hits|crits|glances)) (.+?), causing ([\d,]+) points of (.+) damage\.$', '你的副手攻击$1 $2，造成 $3 点$4伤害。', [1, 4]),
    (r'^You ((?:\d+x-)?(?:hit|crit|glance)) (.+?), which (partially parries|parries), causing ([\d,]+) points of (.+) damage\.$', '你$1 $2，但对方$3，造成 $4 点$5伤害。', [1, 3, 5]),
    (r'^You ((?:\d+x-)?(?:hit|crit|glance)) (.+?), causing ([\d,]+) points of (.+) damage\.$', '你$1 $2，造成 $3 点$4伤害。', [1, 4]),
    (r'^(.+) (hits|crits|glances) you; (.+), and take ([\d,]+) (?:points of )?(.+) damage\.$', '$1$2你；$3，受到 $4 点$5伤害。', [2, 3, 5]),
    (r'^(.+) (hits|crits|glances) you, causing ([\d,]+) points of (.+) damage\.$', '$1$2你，造成 $3 点$4伤害。', [2, 4]),
    (r'^(.+?) ((?:\d+x-)?(?:hits|crits|glances)) (.+?), causing ([\d,]+) points of (.+) damage\.$', '$1$2 $3，造成 $4 点$5伤害。', [2, 5]),
    (r'^(.+?) (?:is )?eviscerated for ([\d,]+) (.+) damage, putting it out of its misery\.?$', '$1被终结，受到 $2 点$3伤害，就此从痛苦中解脱。', [3]),
    (r'^(.+) hits (.+), causing ([\d,]+) additional points of (.+) damage\.$', '$1击中 $2，额外造成 $3 点$4伤害。', [4]),
    (r'^You counter (.+) for ([\d,]+) points of (.+) damage\.$', '你反击 $1，造成 $2 点$3伤害。', [3]),
    (r'^(.+) hits (.+) for ([\d,]+) damage\.$', '$1击中 $2，造成 $3 点伤害。', []),
    (r'^(.+) vigorously whiffs at a shadow, missing you completely\.$', '$1 猛烈挥向影子，完全没有击中你。', []),
    (r'^You gain the effect (.+)\.$', '你获得效果 $1。', [1]),
    (r'^(.+) gains the effect (.+)\.$', '$1 获得效果 $2。', [2]),
    (r'^The effect (.+) on (.+) has worn off\.$', '$2 身上的 $1 效果已消失。', [1]),
    (r'^You drain ([\d,]+) points of (health|magic|spirit) from (.+?)\.?$', '你从 $3 吸取 $1 点$2。', [2]),
    (r'^(.+) has been defeated\.$', '$1 已被击败。', []),
    (r'^(.+) uses (.+), which (hits|crits|glances)! (.+), and take ([\d,]+) (?:points of )?(.+) damage\.$', '$1使用 $2，$3！$4，受到 $5 点$6伤害。', [2, 3, 4, 6]),
    (r'^(.+) uses (.+), which (hits|crits|glances)! You take ([\d,]+) (?:points of )?(.+) damage\.$', '$1使用 $2，$3！你受到 $4 点$5伤害。', [2, 3, 5]),
    (r'^You (block|parry|evade|block and partially parry|block and parry|partially block and parry) the attack from (.+)\.$', '你$1了来自 $2 的攻击。', [1]),
    (r'^(.+) uses (.+) in the general direction of a shadow, missing you completely\.$', '$1对着影子的大致方向使用 $2，完全没有击中你。', [2]),
    (r'^You cast (.+)\.$', '你施放 $1。', [1]),
    (r'^The effect (.+?)\s+has worn off\.$', '$1 效果已消失。', [1]),
    (r'^Cooldown expired for (.+)$', '$1 冷却结束。', [1]),
    (r'^Recovered ([\d,]+) points of (health|magic|spirit)\.$', '恢复 $1 点$2。', [2]),
    (r'^(.+) restores ([\d,]+) points of (health|magic|spirit)\.$', '$1恢复 $2 点$3。', [1, 3]),
    (r'^You are healed for ([\d,]+) Health Points\.$', '你恢复 $1 点生命。', []),
    (r'^You (block|parry|evade|block and partially parry|block and parry|partially block and parry) the attack\.$', '你$1了攻击。', [1]),
    (r'^You use (.+)\.$', '你使用 $1。', [1]),
    (r'^(.+) casts (.+), which (hits|crits|glances)! (.+), and take ([\d,]+) (?:points of )?(.+) damage\.$', '$1施放 $2，$3！$4，受到 $5 点$6伤害。', [2, 3, 4, 6]),
    (r'^(.+) casts (.+), which (hits|crits|glances)! You take ([\d,]+) (?:points of )?(.+) damage\.$', '$1施放 $2，$3！你受到 $4 点$5伤害。', [2, 3, 5]),
    (r'^(.+) (dodges|parries) your attack\.$', '$1$2了你的攻击。', [2]),
    (r'^(.+) uses (.+), but misses the attack\.$', '$1使用 $2，但攻击未命中。', [2]),
    (r'^(.+) casts (.+), but misses the attack\.$', '$1施放 $2，但攻击未命中。', [2]),
    (r'^(.+) casts (.+) in the general direction of a shadow, missing you completely\.$', '$1对着影子的大致方向施放 $2，完全没有击中你。', [2]),
    (r'^Your spirit shield absorbs ([\d,]+) points of damage from the attack into ([\d,]+) points of spirit damage\.$', '你的灵力盾吸收了此次攻击造成的 $1 点伤害，并转化为 $2 点灵力伤害。', []),
    (r'^(.+) has been roused from its sleep\.$', '$1 从睡眠中醒来。', []),
    (r'^The effect (.+) was dispelled\.$', '$1 效果被驱散。', [1]),
    (r'^(.+) partially resists the effects of your spell\.$', '$1 部分抵抗了你的法术效果。', []),
    (r'^(.+) shrugs off the effects of your spell\.$', '$1 无视了你的法术效果。', []),
    (r'^(.+) resists, and was ((?:\d+x-)?(?:hit|crit|glanced)) for ([\d,]+) (.+) damage$', '$1 抵抗，但仍被$2，受到 $3 点$4伤害。', [2, 4]),
    (r'^(.+?)\s+was ((?:\d+x-)?(?:hit|crit|glanced)) for ([\d,]+) (.+) damage$', '$1 被$2，受到 $3 点$4伤害。', [2, 4]),
    (r'^(.+) deftly evades your spell\.$', '$1灵巧地闪避了你的法术。', []),
    (r'^Initializing arena challenge #(\d+) \(Round (\d+) / (\d+)\) \.\.\.$', '初始化竞技场挑战 #$1（第 $2 / $3 回合）...', []),
    (r'^Initializing Grindfest \(Round (\d+) / (\d+)\) \.\.\.$', '初始化压榨界（第 $1 / $2 回合）...', []),
    (r'^Initializing Item World \(Round (\d+) / (\d+)\) \.\.\.$', '初始化道具界（第 $1 / $2 回合）...', []),
    (r'^Spawned Monster ([A-Z]): MID=(\d+) \((.+)\) LV=(\d+) HP=(\d+)$', '生成怪物 $1：MID=$2（$3）等级=$4 生命=$5', []),
    (r'^You (?:received|obtained|obtain|found|gain) ' + BATTLE_STACK_END, '你获得了 [$1]', [1]),
    (r'^A traveling salesmoogle salvages it into ' + BATTLE_STACK_END, '旅行商人莫古力将其分解为 [$1]。', [1]),
    (r'^A traveling salesmoogle gives you \[([\d,]+) Credits\] for it\.$', '旅行商人莫古力给予了你 [$1 Credits]。', []),
    (r'^Battle Clear Bonus! ' + BATTLE_STACK_END, '战斗通关奖励！[$1]', [1]),
    (r'^Arena Extra Bonus! You obtained ' + BATTLE_STACK_END, '竞技场额外奖励！你获得 [$1]', [1]),
    (r'^Arena Token Bonus! ' + BATTLE_STACK_END, '竞技场令牌奖励！[$1]', [1]),
    (r'^You gain ([\d,]+) EXP!$', '你获得 $1 经验！', []),
    (r'^You gain ([\d,]+) Credits!$', '你获得 $1 Credits！', []),
    (r'^You gain ([\d.]+) points of (.+) proficiency\.$', '你获得 $1 点$2熟练度。', [2]),
    (r'^You have reached Level (\d+)!$', '你已达到等级 $1！', []),
]

# Native equivalents of parseBattleEvent/renderBattleEvent in the selected source.
# pattern, source-renderer wording, typed term captures, actor captures.
BATTLE_EVENT_RULES = [
    (r'^(.+?) (uses|casts) (.+?), (?:and |which )?(hits|crits|glances|blasts)(?: you for |! You take )([\d,]+) ([A-Za-z]+) damage[.!]?$', '$1$2 $3，$4你，造成 $5 点$6伤害。', [2, 3, 4, 6], [1]),
    (r'^You cast (.+?), healing (you|.+?) for ([\d,]+) points of health[.!]?$', '你施放了 $1，为 $2 恢复了 $3 点生命。', [1], [2]),
    (r'^Your spirit shield absorbs ([\d,]+) damage from the attack into ([\d,]+) points of spirit(?: damage)?[.!]?$', '你的灵力盾吸收了 $1 点伤害，转化为 $2 点灵力损失。', [], []),
    (r'^(.+?) saves you from the brink of defeat!$', '$1让你从死亡的边缘复活了！', [1], []),
    (r'^(.+?) (hits?|crits?|glances?|blasts) (.+?), which (partially parries|parries), (?:causing|dealing) ([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1$2 $3，但对方$4，造成 $5 点$6伤害。', [2, 4, 6], [1, 3]),
    (r'^(.+?) (\d+)x-(hits?|crits?|glances?|blasts) (.+?), which (partially parries|parries), (?:causing|dealing) ([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1$2 倍$3 $4，但对方$5，造成 $6 点$7伤害。', [3, 5, 7], [1, 4]),
    (r'^(.+?) resists, and was (\d+)x-(hit|crit|glanced|blasted) for ([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1抵抗了部分法术，被$2 倍$3，受到 $4 点$5伤害。', [3, 5], [1]),
    (r'^(.+?) resists, and was (hit|crit|glanced|blasted) for ([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1抵抗了部分法术，被$2，受到 $3 点$4伤害。', [2, 4], [1]),
    (r'^(.+?) (\d+)x-(hits?|crits?|glances?|blasts) (.+?)(?:, causing | for )([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1$2 倍$3 $4，造成 $5 点$6伤害。', [3, 6], [1, 4]),
    (r'^(.+?) (hits?|crits?|glances?|counter|blasts) (.+?)(?:, causing | for )([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1$2 $3，造成 $4 点$5伤害。', [2, 5], [1, 3]),
    (r'^(.+?) (hits?|crits?|glances?|counter|blasts) (.+?)(?:, causing | for )([\d,]+) additional(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1$2 $3，额外造成 $4 点$5伤害。', [2, 5], [1, 3]),
    (r'^(.+?) (hits?|crits?|glances?|counter|blasts) (.+?)(?:, causing | for )([\d,]+) damage[.!]?$', '$1$2 $3，造成 $4 点伤害。', [2], [1, 3]),
    (r'^(.+?) was (hit|crit|glanced|blasted) for ([\d,]+)(?: points of)? ([A-Za-z]+) damage[.!]?$', '$1被$2，受到 $3 点$4伤害。', [2, 4], [1]),
    (r'^(.+?) (uses|casts) (.+?), but (?:it )?is absorbed[.!]?$', '$1$2 $3，但被吸收了。', [2, 3], [1]),
    (r'^(.+?) (uses|casts) (.+?), (?:but misses the attack|(?:in the general direction of a shadow, )?missing you completely)[.!]?$', '$1$2 $3，但没有命中你。', [2, 3], [1]),
    (r'^(.+?) explodes for ([\d,]+) ([A-Za-z]+) damage[.!]?$', '$1爆裂并受到 $2 点$3伤害。', [3], [1]),
    (r'^(.+?) is eviscerated for ([\d,]+) ([A-Za-z]+) damage, putting it out of its misery[.!]?$', '$1被切除了内脏，受到 $2 点$3伤害，随后被击败。', [3], [1]),
    (r'^(You|.+?) (cast|casts|use|uses) ([^,.!?]+)[.!]?$', '$1$2 $3。', [2, 3], [1]),
    (r'^(.+?) gains? the effect (.+?)[.!]?$', '$1获得了状态 $2。', [2], [1]),
    (r'^The effect (.+?) on (.+?) (?:has expired|has worn off)[.!]?$', '$2 身上的状态 $1 已失效。', [1], [2]),
    (r'^The effect (.+?) (?:has expired|has worn off)[.!]?$', '状态 $1 已失效。', [1], []),
    (r'^The effect (.+?) was dispelled[.!]?$', '状态 $1 已被替换。', [1], []),
    (r'^Cooldown expired for (.+?)[.!]?$', '$1 已可使用。', [1], []),
    (r'^(.+?) got knocked out of confuse[.!]?$', '$1从混乱中脱离。', [], [1]),
    (r'^(.+?) has been roused from its sleep[.!]?$', '$1已从睡梦中苏醒。', [], [1]),
    (r'^(.+?) has been defeated[.!]?$', '击败了 $1。', [], [1]),
    (r'^You drain ([\d,]+) (HP|MP|SP|points of health|points of mana|points of spirit) from (.+?)[.!]?$', '你从 $3 身上吸取了 $1 点$2。', [2], [3]),
    (r'^(?:Recovered|You recover) ([\d,]+) (?:points of )?(health|mana|spirit|HP|MP|SP)[.!]?$', '你恢复了 $1 点$2。', [2], []),
    (r'^(.+?) restores ([\d,]+) (?:points of )?(health|mana|spirit)[.!]?$', '$1恢复了你 $2 点$3。', [1, 3], []),
    (r'^(.+?) dropped ' + BATTLE_STACK_END, '$1掉落了 $2。', [2], [1]),
    (r'^(.+?) drops a (.+?) power ?up![.]?$', '$1掉落了 $2。', [2], [1]),
    (r'^Scanning (.+)$', '已扫描 $1', [], [1]),
    (r'^(?:Spawned Monster[^:\n]*:\s*)?MID=(\d+) \((.+)\) LV=(\d+) HP=([\d,]+)$', '生成怪物：MID=$1 ($2) 等级=$3 生命=$4', [], [2]),
]

ATTRIBUTION_RULES = [
    (r'^Rewarded as a Clear Bonus to (.+?) on (\d{4}-\d{2}-\d{2})$', '作为通关奖励授予 $1，于 $2'),
    (r"^Rewarded from Snowflake's Shrine to (.+?) on (\d{4}-\d{2}-\d{2})$", '由雪花祭坛奖励给 $1，于 $2'),
    (r'^Dropped by (.+?) for (.+?) on (\d{4}-\d{2}-\d{2})$', '由 $1 掉落给 $2，于 $3'),
]


# Selectors describe browser DOM, so native screens supply a URL + battle context.
# These groups target browser-only widgets or Battle DOM despite a site-wide URL.
BATTLE_GROUPS = {28, 29, 30, 31, 32, 33}
NATIVE_ROUTE_SCOPES = {
    2: ['Character/ch', 'Character/eq'], 3: ['Character/eq', 'Bazaar/am'],
    15: ['Bazaar/am'], 23: ['Character/eq', 'Bazaar/am'],
    25: ['Bazaar/ss'], 34: ['Battle/*'], 42: ['Bazaar/ml'],
    43: ['Bazaar/ml'], 44: ['Bazaar/ml'], 49: ['Character/ch', 'Character/eq'],
    40: ['Bazaar/am'], 51: ['Bazaar/ss'],
}
BROWSER_ONLY_GROUPS = {21, 36, 37, 38}


# These decorations belong to the userscript's equipment presentation. Native
# screens draw icons separately; only known dictionary values are normalized.
# Never strip symbols from input text or captured player/equipment names.
EQUIPMENT_DECORATIONS = {
    'Main Hand': ('🖐️',), 'Off Hand': ('🤚',),
    'Body': ('🥼',), 'Hands': ('🤲',), 'Legs': ('🦵',), 'Feet': ('👣',),
    'Exquisite': ('✧',), 'Magnificent': ('☆',), 'Legendary': ('✪',),
    'Peerless': ('☯',), 'Ultimate': ('𖣔',), 'Radiant': ('✪',),
    'Axe': ('🪓',), 'Club': ('🦯',), 'Rapier': ('🤺',),
    'Shortsword': ('⚔️',), 'Wakizashi': ('🔪',), 'Dagger': ('🗡️',),
    'Estoc': ('🤺',), 'Longsword': ('⚔️',), 'Katana': ('※',),
    'Scythe': ('𖤠',), 'Mace': ('🔨',), 'Great Mace': ('🔨',),
    'Swordchucks': ('⚔︎',), 'Staff': ('🧙‍♂️',),
    'Buckler': ('🛡️',), 'Kite Shield': ('🔰',), 'Tower Shield': ('🚪',),
    'Cap': ('🪖',), 'Helmet': ('🪖',),
    'Robe': ('🥼',), 'Breastplate': ('🥼',), 'Cuirass': ('🥼',),
    'Power Armor': ('🥼', '*'), 'Phase Armor': ('*',),
    'Shade Armor': ('*',), 'Reactive Armor': ('*',), 'Force Shield': ('*',),
    'Gloves': ('🤲',), 'Gauntlets': ('🤲',),
    'Pants': ('🦵',), 'Leggings': ('🦵',), 'Greaves': ('🦵',),
    'Shoes': ('👣',), 'Boots': ('👣',), 'Sabatons': ('👣',),
}


def plain_text(value):
    from html import unescape
    # Styles/HTML belong to the userscript. Compose controls typography and color.
    value = re.sub(r'<br\s*/?>', '\n', value, flags=re.I)
    value = re.sub(r'</?(?:span|b|strong|i|em|div|p|font|small|a)\b[^>]*>', '', value, flags=re.I)
    return unescape(value).replace('\u00a0', ' ')


def replacement(value):
    if isinstance(value, dict):
        value = value.get('replace')
    if isinstance(value, str):
        return plain_text(value), []
    if isinstance(value, Expression):
        # Lower ONLY template interpolation of parameters (and the source's
        # transItem parameter marker). No JS is invoked, including the callback.
        match = re.fullmatch(r'\(([^)]*)\)\s*=>\s*`([^`]*)`', value.text)
        if not match:
            return None
        params = [p.strip() for p in match[1].split(',')]
        translated = []
        valid = True
        def reference(capture):
            nonlocal valid
            expr = capture[1]
            item = re.fullmatch(r'transItem\((\w+)\)', expr)
            name = item[1] if item else expr
            if name not in params or params.index(name) == 0:
                valid = False
                return ''
            index = params.index(name)
            if item:
                translated.append(index)
            return f'${index}'
        template = re.sub(r'\$\{([^}]+)}', reference, match[2])
        if valid:
            return plain_text(template), translated
    return None


def compact_equipment_terms(groups):
    """Use the same short equipment vocabulary in names, page text and loot messages."""
    equipment = next(group for group in groups if group['id'] == 'equipment-name')
    terms = {rule['text'].strip() for rule in equipment['rules'] if 'text' in rule}
    for group in groups:
        for rule in group['rules']:
            if rule.get('text', '').strip() in terms:
                rule['text'] = rule['text'].strip()
                rule['value'] = re.sub(r'\([^()]*\)|（[^（）]*）', '', rule['value']).strip()

    words = {r['text']: r['value'] for r in equipment['rules'] if 'text' in r}
    bases = {wood + ' Staff': words[wood] + words['Staff'] for wood in ('Oak', 'Redwood', 'Willow', 'Katalox', 'Ebony')}
    materials = 'Silk Gossamer Cotton Ironsilk Drakehide Kevlar Leather Chain Plate Phase Shade Power Reactive'
    pieces = 'Cap Helmet Robe Breastplate Cuirass Armor Gloves Gauntlets Pants Leggings Greaves Shoes Boots Sabatons'
    for material in materials.split():
        for piece in pieces.split():
            bases[f'{material} {piece}'] = words[material] + ('盔甲' if piece == 'Armor' else words[piece])
    groups.append({'id': 'native-equipment-bases', 'priority': 20,
                   'rules': [{'text': key, 'value': value} for key, value in bases.items()]})


def export(source, output):
    """Write the Android translation catalog from static userscript definitions.

    Args:
        source (Path): Userscript containing translations and their scope.
        output (Path): Destination JSON asset.
    Returns:
        None.
    Callers:
        The command-line entry point in extract_hv_zh.py.
    """
    script = source.read_text(encoding='utf-8')
    groups = LiteralReader(script, 'pageTranslations').value()
    result_groups = []
    skipped = []
    callback_count = 0

    def build_rule(key, value, regex=False):
        """Convert a source translation into a native catalog rule.

        Args:
            key (str | JsRegex): Source phrase or match expression.
            value (str | Expression): Source translation or template.
            regex (bool): Whether key describes a pattern.
        Returns:
            dict | None: Exportable rule, or None for an unsupported or empty entry.
        Callers:
            extract_hv_zh.py:export.
        """
        nonlocal callback_count
        parsed = replacement(value)
        if parsed is None:
            skipped.append(value.text if isinstance(value, Expression) else str(value))
            return None
        if isinstance(value, Expression):
            callback_count += 1
        text, captures = parsed
        if not regex:
            text = PAGE_TEXT.get(key.strip(), ABILITY_TEXT.get(key, text))
            for decoration in EQUIPMENT_DECORATIONS.get(key, ()):
                text = text.replace(decoration, '')
            # Equipment Energy is a game resource, not a device battery level.
            # Keep the field and the source's equipment help text consistent.
            if re.search(r'\bEnergy\b', key):
                text = text.replace('电量', '能量')
        if regex and key.pattern in ('^Repair$', '^Salvage$'):
            text = '修理' if key.pattern == '^Repair$' else '分解'
        if not regex and key.strip() == 'Replace Charms & Pouches':
            key, text = key.strip(), '更换护符和护符袋'
        text = re.sub(r'(?<![A-Za-z])credits?(?![A-Za-z])', 'Credits', text, flags=re.I)
        text = re.sub(r'(?<=[\u3400-\u9fff])Credits\b', ' Credits', text, flags=re.ASCII)
        text = re.sub(r'\bCredits(?=[\u3400-\u9fff])', 'Credits ', text, flags=re.ASCII)
        rule = {'value': text}
        if regex:
            rule.update(pattern=key.pattern, flags=key.flags)
            if captures:
                rule['translateGroups'] = captures
        else:
            if not key.strip() or key == text:
                return None
            rule['text'] = key
        return rule

    for index, group in enumerate(groups):
        if index in BROWSER_ONLY_GROUPS:
            continue
        rules = []
        for key, value in group.get('translations', {}).items():
            rule = build_rule(key, value)
            if rule:
                rules.append(rule)
        for pattern in group.get('patterns', []):
            if not isinstance(pattern.get('pattern'), JsRegex) or 'replace' not in pattern:
                continue
            rule = build_rule(pattern['pattern'], pattern['replace'], regex=True)
            if rule:
                rules.append(rule)
        if not rules:
            continue
        metadata = {'id': group.get('id', f'page-{index}'), 'sourceIndex': index,
                    'priority': group.get('priority', 1), 'selector': group.get('selector', ''),
                    'rules': rules}
        conditions = []
        for condition in group.get('conditions', []):
            value = condition.get('match')
            if isinstance(value, JsRegex) and 'hentaiverse' in value.pattern:
                conditions.append({'pattern': value.pattern, 'flags': value.flags})
            elif isinstance(value, str) and 'hentaiverse.org' in value:
                conditions.append({'pattern': '^' + re.escape(value)})
        metadata['conditions'] = conditions
        if index in NATIVE_ROUTE_SCOPES:
            metadata['routes'] = NATIVE_ROUTE_SCOPES[index]
            # These replace DOM selector scope (including obsolete aliases in
            # imported legacy groups); raw original conditions remain recorded.
        if index in BATTLE_GROUPS:
            metadata['battleOnly'] = True
        result_groups.append(metadata)

    for name in ('sysMessages', 'dynamicItemDict'):
        rules = [build_rule(key, value) for key, value in LiteralReader(script, name).value().items()]
        result_groups.append({'id': name, 'priority': 1, 'rules': [r for r in rules if r]})
    sys_rules = []
    for entry in LiteralReader(script, 'sysRegex').value():
        rule = build_rule(entry['reg'], entry['repl'], regex=True)
        if rule:
            sys_rules.append(rule)
    result_groups.append({'id': 'sysRegex', 'priority': 20, 'rules': sys_rules})

    # Native full-sentence adapters keep actor names sealed while translating
    # typed damage/effect/item captures through the selected userscript terms.
    # They are restricted to active battles, not applied to every page.
    result_groups.append({'id': 'native-battle-events', 'priority': 40, 'battleOnly': True,
        'rules': [{'pattern': pattern, 'value': value, 'translateGroups': captures, 'actorGroups': actors}
                  for pattern, value, captures, actors in BATTLE_EVENT_RULES] + [
            {'text': key, 'value': value} for key, value in {
                'hit': '击中了', 'hits': '击中了', 'crit': '暴击了', 'crits': '暴击了',
                'blasts': '暴击了', 'blasted': '暴击了', 'glance': '擦伤了', 'glances': '擦伤了',
                'glanced': '擦伤了', 'counter': '反击了', 'use': '使用了', 'uses': '使用了',
                'cast': '施放了', 'casts': '施放了', 'HP': '生命', 'MP': '魔力', 'SP': '灵力',
                'Spirit': '灵力', 'Spirit Stance': '灵动架势',
                'points of health': '生命', 'points of mana': '魔力', 'points of spirit': '灵力',
            }.items()]})
    result_groups.append({'id': 'native-battle-sentences', 'priority': 30, 'battleOnly': True,
        'rules': [{'pattern': pattern, 'flags': 'i', 'value': value, 'translateGroups': captures}
                  for pattern, value, captures in BATTLE_RULES]})
    result_groups.append({'id': 'native-battle-effects', 'priority': 30, 'battleOnly': True,
        'rules': BATTLE_EFFECT_RULES})
    result_groups.append({'id': 'native-attribution', 'priority': 30,
        'rules': [{'pattern': pattern, 'value': value} for pattern, value in ATTRIBUTION_RULES] + [
            {'pattern': r'^(.+) brought you a gift!$', 'value': '$1 送来了礼物！'}]})
    for route, patterns in BATTLE_ENTRY_RULES.items():
        result_groups.append({'id': 'native-entry-' + route.split('/')[1], 'priority': 30,
            'routes': [route], 'rules': [{'pattern': pattern, 'flags': 'i', 'value': value}
                                         for pattern, value in patterns]})
    result_groups.append({'id': 'native-challenge-cooldown', 'priority': 30,
        'routes': ['Battle/ar', 'Battle/rb'], 'rules': [
            {'pattern': pattern, 'flags': 'i', 'value': value} for pattern, value in [
                (r'^Cooldown:\s*(\d+)H\s*(\d+)M$', '冷却剩余 $1 小时 $2 分钟'),
                (r'^Cooldown:\s*(\d+)H$', '冷却剩余 $1 小时'),
                (r'^Cooldown:\s*(\d+)M$', '冷却剩余 $1 分钟'),
            ]]})
    feed_item = r'([\d,]+)\s*[x×]\s*(Monster Chow|Monster Edibles|Monster Cuisine|Happy Pills?)\b'
    result_groups.append({'id': 'native-armory', 'priority': 30, 'routes': ['Bazaar/am'],
        'rules': [
            {'text': 'CP', 'value': '点'},
            {'text': 'Repair Pouch', 'value': '修理护符袋'},
            {'text': 'Charm Points 不足', 'value': '护符点数不足'},
            {'text': 'Equipment name', 'value': '装备名称'},
            {'text': 'Rename', 'value': '重命名'},
            {'text': 'Replace Charms & Pouches', 'value': '更换护符和护符袋'},
            {'pattern': '^Missing ([\\d,]+)x (.+)$', 'value': '还缺 $1 个$2', 'translateGroups': [2]},
            {'pattern': '^This charm is already attached in Slot (\\d+)\\.$', 'value': '护符栏 $1 已装备该护符'},
            {'pattern': '^This charm cannot be attached due to the charm in Slot (\\d+)\\.$', 'value': '与护符栏 $1 的护符冲突'},
        ]})
    result_groups.append({'id': 'native-monster-lab', 'priority': 30, 'routes': ['Bazaar/ml'],
        'rules': [
            {'pattern': r'^Next upgrade available at powerlevel\s+([\d,]+)\.?$', 'flags': 'i', 'value': '战力达到 $1 后可继续升级'},
            {'pattern': r'^Upgrade Cost:\s*([\d,]+) Chaos Tokens?\s+Stock:\s*([\d,]+)$', 'flags': 'i', 'value': '需要混沌令牌 × $1，库存 $2'},
            {'pattern': r'^Upgrade With:\s*(Crystal of [A-Za-z]+)\s+Cost:\s*([\d,]+)\s+Stock:\s*([\d,]+)$', 'flags': 'i', 'value': '需要$1 × $2，库存 $3', 'translateGroups': [1]},
            {'pattern': r'\bPower\s+(\d+(?:\.\d+)?)\b', 'flags': 'i', 'value': '威力 $1'},
            {'pattern': r'\bSpecial\s+None\b', 'flags': 'i', 'value': '无特殊效果'},
            {'pattern': r'\bSpecial\s+', 'flags': 'i', 'value': '特殊效果 '},
            {'pattern': r'^Needs:\s*([\d,]+) (Chows?|Edibles|Cuisines?|Happy Pills?)$', 'flags': 'i', 'value': '需要$2 × $1', 'translateGroups': [2]},
            {'pattern': r'^(?:Requires|Needs):\s*' + feed_item, 'flags': 'i', 'value': '需要$2 × $1', 'translateGroups': [2]},
            {'pattern': r',\s*' + feed_item, 'flags': 'i', 'value': '、$2 × $1', 'translateGroups': [2]},
            {'pattern': r'^Stock:\s*([\d,]+)$', 'flags': 'i', 'value': '库存 $1'},
        ] + [{'text': key, 'value': value} for key, value in {
            'Hunger': '饱食度',
            'At full hunger': '已吃饱',
            'At full morale': '士气已满',
            'Skill type': '攻击类型',
            'Chow': '怪物饲料',
            'Chows': '怪物饲料',
            'Edibles': '怪物食品',
            'Cuisine': '怪物料理',
            'Cuisines': '怪物料理',
            'Happy Pill': '快乐药丸',
        }.items()]})
    # A complete date keeps ordinal days such as 21st from leaking into Chinese.
    result_groups.append({'id': 'native-level-status', 'priority': 30, 'rules': [
        {'pattern': r'^At\s+max(?:imum)?\s+level[.!]?$', 'flags': 'i', 'value': '已满级'},
    ]})
    # Month names still use the selected userscript's lottery dictionary.
    result_groups.append({'id': 'native-lottery-date', 'priority': 30,
        'routes': ['Bazaar/lt', 'Bazaar/la'], 'rules': [{
            'pattern': r'^Grand Prize for (January|February|March|April|May|June|July|August|September|October|November|December) (\d{1,2})(?:st|nd|rd|th):$',
            'value': '一等奖 · $1 $2 日', 'translateGroups': [1],
        }]})
    # Only app-specific labels missing from the selected catalog are fallbacks.
    imported = {r['text'].strip().lower() for g in result_groups for r in g['rules'] if 'text' in r}
    result_groups.append({'id': 'native-labels', 'priority': 0,
        'rules': [{'text': key, 'value': value} for key, value in NATIVE_TERMS.items()
                  if key.strip().lower() not in imported]})
    # Composite item/equipment names are the only captures that use token
    # translation. Unknown skill/effect names otherwise stay verbatim.
    for group in result_groups:
        for rule in group['rules']:
            pattern = rule.get('pattern', '')
            # Settings dropdown captures are equipment qualities, not user names.
            if group.get('sourceIndex') == 53 and pattern in (r'^Sell (\w+)$', r'^Salvage (\w+)$'):
                rule['translateGroups'] = [1]
            if group['id'] in ('native-battle-sentences', 'native-battle-events') and any(
                token in pattern for token in ('received', 'obtained', 'dropped', 'salvages it into', 'Clear Bonus', 'Token Bonus')
            ):
                rule['compoundGroups'] = rule.get('translateGroups', [])
    compact_equipment_terms(result_groups)
    result = {
        'source': source.name,
        'version': re.search(r'// @version\s+(\S+)', script)[1],
        'author': re.search(r'// @author\s+([^\n]+)', script)[1].strip(),
        'license': re.search(r'// @license\s+(\S+)', script)[1],
        'groups': result_groups,
        'extraction': {'loweredTemplateCallbacks': callback_count, 'skippedDynamicExpressions': skipped,
                       'excludedBrowserOnlyGroups': sorted(BROWSER_ONLY_GROUPS)},
    }
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    count = sum(len(g['rules']) for g in result_groups)
    print(f'Extracted {count} rules in {len(result_groups)} groups; '
          f'{callback_count} static template callbacks; {len(skipped)} unsupported expressions')


if __name__ == '__main__':
    root = Path(__file__).resolve().parents[1]
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path, help='Path to HentaiVerse-Chinese.user.js')
    export(parser.parse_args().source, root / 'app/src/main/assets/hv_zh.json')
