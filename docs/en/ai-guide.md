# Create a setup with AI

Describe your build and turn priorities. The Skill gives an AI assistant the format, examples and a local checker to produce one `.obelisk.json` file. You review and import it yourself. Never send an account, password, cookie or game page to the assistant.

## Install the Skill

[Download the English Skill](https://meiyongai.github.io/Obelisk/en/downloads/obelisk-battle-config.zip) and unzip it.

- If your assistant supports Skills, place the entire `obelisk-battle-config` folder in its skills directory. Keep `SKILL.md`, `references`, `assets`, `scripts` and `agents` together. Reload skills and invoke it by name.
- For file uploads, attach `SKILL.md`, `references/format.md`, `references/actions.json` and `assets/starter.obelisk.json`. Ask the assistant to follow them. Include your exported JSON for edits.

## Try this request

```text
Use $obelisk-battle-config to create an Obelisk setup.
I play one-handed in Persistent Arena with a Health Potion equipped.
Below 40% HP, try the potion. If unavailable, wait for my input.
At 40% or above, attack the enemy with the lowest known HP percentage.
Wait if my HP is unknown. Use no other items or spells.
Deliver a complete .obelisk.json and report the checks you actually ran.
```

Change the world, build, mode and resources. Specify whether equality counts, what to do when an action fails and which enemy to target. If the response is a code block, save just its JSON as UTF-8, without the fences.

## Check the result

Compare the [four-rule reference](https://meiyongai.github.io/Obelisk/en/downloads/arena.obelisk.json) with your file.

| State | Expected action |
| --- | --- |
| HP unknown | Wait for your input |
| 39% HP, potion ready | Drink the potion |
| 39% HP, potion on cooldown | Wait for your input |
| 40% HP or higher | Attack the enemy with the lowest known HP percentage |

Check that the file contains one setup and that the attack comes after healing and waiting. Unknown HP requires its own test. With Python 3.10 or later, run this from the extracted Skill folder, replacing the example path.

```powershell
python scripts/check.py my.obelisk.json
```

The checker verifies structure, field and variable names, tags, thresholds and actions. It is stricter than the importer: it flags extra fields that may be lost on import. Obelisk checks expression syntax on import. Verify your character’s skills, items and cooldowns separately.

## Import and start

1. Choose the right world and open **Settings → Battle → Battle setups → Import**. Select the JSON, not the ZIP.
2. Tap the name and review **Rule order**. Edit and save on the [canvas](battle.md) if needed.
3. Tap **Apply** or configure **Auto-match**. By default, start each round with **Auto**.

If import fails, check for HTML or Markdown in the file, then ask the assistant to review action names, version and expressions against the [file format](format.md).
