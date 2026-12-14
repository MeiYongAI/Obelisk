# Battle setup file format

Each UTF-8 `.obelisk.json` file holds one setup up to 1 MiB (1,048,576 bytes). Keep all required fields and use exact, case-sensitive identifiers when editing the [starter setup](../../skills/obelisk-battle-config/assets/starter.obelisk.json).

## File and tags

The root has `format`, `version` and `program`. Set `format` to `obelisk-battle-program`. Use integer `5` when all rules are enabled. In version 5, `enabled` can be omitted but cannot be `false`. If any rule is disabled, use `6` and include a Boolean `enabled` on every rule. Trim `program.name` and keep it nonempty. Each tag array requires unique strings and at least one entry.

| Field | Allowed values |
| --- | --- |
| `worldTags` | `Persistent`, `Isekai` |
| `buildTags` | `OneHanded`, `TwoHanded`, `DualWield`, `Niten`, `Staff`, `Unarmed`, `OneHandedMage`, `TwoHandedMage`, `DualWieldMage`, `NitenMage` |
| `sceneTags` | `General`, `Arena`, `Battle1000`, `Item`, `Tower`, `Colosseum`, `Encounter` |

Use `General` alone. Tags describe the setup. Configure auto-match in the app. Omit local `id`, canvas `layout`, account, persona and gear assignments. Use `{}` for unused `variables`. The `blocks` array is in priority order. An empty array can be saved but cannot be applied.

## Rule fields

| Field | Meaning |
| --- | --- |
| `enabled` | `true` evaluates this rule. `false` retains it but skips evaluation. |
| `conditions` | All triples must pass. Use `[]` for no thresholds. |
| `move`, `choice` | Action type and name. Include `choice` even when empty. |
| `aim` | `First` or `Last` enemy, or `Lowest` known HP percentage. Use `First` for self actions. |
| `group` | Shared settings key or the empty string. |
| `when` | Player expression string, combined with `conditions`. Use `"true"` for no extra test. |
| `scores` | Array of target expressions. Use `[]` for `aim`. Compare scores in order. The first higher score wins, with earlier enemies winning ties. |
| `reason` | Message shown for `Wait`, otherwise an empty string. |

Optional `target` filters each enemy, `scope` limits the build and `scene` limits a specific mode. Omit unused filters. `General` is not a wildcard here. Use `world("Persistent")` in `when` to restrict the world.

`[["Health", "Below", 40], ["Enemies", "AtLeast", 2]]` requires HP under 40% and at least two eligible enemies. `Below` excludes equality and `AtLeast` includes it. `Health`, `Mana`, `Spirit` and `Charge` use integer percentages from 0 to 100. `Enemies` and `Round` use nonnegative integers. Unknown readings fail the test.

## Action names

| `move` | `choice` |
| --- | --- |
| `Attack`, `Defend`, `Focus`, `Spirit`, `Wait` | `""` for attack, defense, focus, stance toggle and manual input respectively |
| `Item` | `Health Potion`, `Mana Draught`, `Spirit Gem` |
| `Skill` | `Shield Bash`, `Great Cleave`, `Scan`, `Flee` |
| `Spell` | `Cure`, `Regen`, `Imperil`, `Elemental tier 3` |

[Full action list](../../skills/obelisk-battle-config/references/actions.json) contains the exact choices for each move. Only `Attack`, skills other than `Flee` and offensive spells need targets. `Elemental tier 1` through `Elemental tier 3` use the highest spell damage element on equipped gear. Skip unavailable actions and missing targets. `Wait` yields the turn to the user. With no match, send nothing.

## Expressions and targeting

Allow at most 256 tokens and 40 parser recursion levels per expression. Zero is false. Only known nonzero conditions pass. Escape double quotes around string arguments inside JSON. Supported operators and grouping follow.

`and` `or` `not` `==` `!=` `<` `<=` `>` `>=` `+` `-` `*` `/` `%` `( )`

```json
{
  "when": "mp >= 25 and scene(\"Arena\")",
  "target": "known(targetHP) and targetHP > 0",
  "scores": ["boss", "-targetHP"]
}
```

With at least 25% MP in Arena, prefer bosses, then lower HP percentages. Any unknown score excludes the enemy. Use `hp` for the player and `targetHP` for the enemy.

- Player percentages are `hp`, `mp`, `sp`, `oc`. Absolute readings are `health`, `mana`, `spirit`, `maxHealth`, `maxMana`, `maxSpirit`. `stance` indicates whether Spirit Stance is active.
- `alive` counts eligible enemies and `enemies` counts all. `round`, `rounds` and `left` describe the current round, total and subsequent rounds. `slot`, `targetHP`, `targetMP`, `targetSP`, `boss` and `effect("Imperiled")` need an enemy context. Use `count(boss) > 0` in a player test.
- `ready("Cure")` checks availability and `cooldown("Cure")` reads cooldown. `buff("Regen")` and `effect("Imperiled")` give turns remaining, -1 when absent, 9999 for permanent or auto-cast effects and unknown for unreadable duration. Test absence with `buff("Regen") < 0`.
- `known(x)` distinguishes missing data from zero. `default(x, y)` uses `y` when unknown. `between(x, a, b)` includes both bounds. `if(test, yes, no)` selects a value.

## Shared settings

This is a complete `program.variables` value. A rule with `group` set to `""` can use `"需要治疗"` in `when`.

```json
{
  "": {
    "values": [{"scope": "let", "name": "需要治疗", "value": "hp <= 40"}],
    "guards": ["known(hp)"]
  }
}
```

Each group needs `values` and `guards` arrays. Declare variables in order before referencing them. Start names with a letter or underscore. Subsequent characters may include digits. Chinese characters are allowed. Avoid duplicates, built-ins and logic keywords. If any guard fails, skip the entire group, including unconditional attacks.

`let` evaluates per decision. `wave` persists for a round, `fight` for the whole battle and `slotvar` per enemy for this round. `prior("name")` reads a stateful variable and can be unknown at first. For example, `default(prior("lastHP"), hp)` handles a missing previous reading.
