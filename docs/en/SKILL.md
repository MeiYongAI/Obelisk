---
name: obelisk-battle-config
description: Create, edit, explain or validate HentaiVerse auto-battle setups for the Obelisk Android client. Translate a build, recovery thresholds, priorities and targeting into importable .obelisk.json rules for the node canvas and obelisk-battle-program format.
---

# Write an Obelisk battle setup

Read the [format](format.md) and [starter](../../skills/obelisk-battle-config/assets/starter.obelisk.json). Start with the user's export or the example. Preserve unrelated rules, groups, toggles and order. Work on data files only. No game connection or sign-in details are needed.

## Model one turn

1. Extract world, build, mode and resources. Ask together about missing details that change decisions, including equality at thresholds and whether to attack or wait if recovery is unavailable. For a sample, state assumptions.
2. List conditions, actions and targets in priority order. Only the first matching available action runs. Check for unconditional actions masking later rules and conditions that repeatedly spend resources. Add consumables, fleeing or manual stops only when requested.
3. Use `conditions` for simple thresholds, `when` for compound tests and `target` and `scores` for enemies. Check `move` and `choice` against the case-sensitive [action list](../../skills/obelisk-battle-config/references/actions.json). Ask for an in-game name or export if unsure.
4. Trace below and at the threshold, cooldown, missing target readings and no usable action. To prevent low-HP attacks, follow recovery with a `Wait` under the same condition before attacking. Confirm unknown HP separately. See the [Arena example](../../skills/obelisk-battle-config/assets/arena.obelisk.json).

## Validate and deliver

- Deliver one UTF-8 `name.obelisk.json` and summarize priorities. For text, give one complete JSON block with saving instructions. Return only JSON when requested.
- With Python 3.10+ run `python scripts/check.py <path>` from the Skill directory, using the project interpreter when available. Fix errors and rerun. This checks structure and action names. Expression parsing and character resources require separate checks.
- With Obelisk source and a test environment, set `OBELISK_CONFIG_FILE` to the absolute candidate path and run `gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest.checkSelectedFile" --rerun-tasks`. Restore the variable. Report only checks actually run.
- Give **Settings → Battle → Battle setups → Import**. Ask the user to check resources and order, apply the setup and start each round. Verification and auto-match assignments stay manual.
