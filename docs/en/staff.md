# Staff builds for Persistent

Both setups use the General tag. Open **Settings → Battle → Battle setups → Import**, pick a file and tap its name to inspect the rules. New to the canvas? Try the [two-rule tutorial](battle.md) first.

## Choose a setup

| File | How it works |
| --- | --- |
| [Standard · 32 rules](https://meiyongai.github.io/Obelisk/en/downloads/永久区杖法通用.obelisk.json) | Picks the element with the highest spell damage on your current gear. Tries tiers 3, 2 and 1 in order, then a normal attack. |
| [Advanced · 66 rules](https://meiyongai.github.io/Obelisk/en/downloads/永久区杖法进阶.obelisk.json) | Uses battle mode, boss status and remaining HP to prioritize buffs, effects and targets. Review extra enemy readings and shared variables. |

![Standard and advanced setups in the setup list](../images/en/staff-library.png)

## Change the healing threshold

In the standard setup, **Shared settings** defines `需要治疗` as `hp <= 40`. This includes exactly 40%, unlike the starter example. For earlier healing, change the expression to `hp <= 50` and review all actions using this variable.

## Check action order

1. In **Rule order**, keep recovery and status rules above offensive actions. Disable unavailable actions without moving them.
2. Check target filters and priorities. If the equipped gear does not identify a strongest element, the corresponding action is skipped.
3. If you want to take over when resources run low, add a conditional **Wait for your input** before the normal attack.
4. Tap **Save**, then **Apply** or assign a persona, gear set and mode under **Auto-match**. Tap **Auto** in battle to start this round.

Export a copy before editing. Change one condition at a time and compare the actual action with your prediction. For bulk edits, give the [AI Skill](ai-guide.md) your export and specify which actions to keep.
