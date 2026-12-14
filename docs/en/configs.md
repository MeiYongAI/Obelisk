# Battle setup library

Download one `.obelisk.json` file. Open **Settings → Battle → Battle setups → Import** and select it. Check the world, gear, skills and consumables before tapping **Apply**. Start **Auto** manually each round.

## JPX defaults

Four default profiles in JPX 2026.11.11 contain rules. The other seven slots are empty. The staff profile picks an element based on spell damage, so check your equipment and spells first.

| Download | Rules | Use for |
| --- | ---: | --- |
| [JPX One-handed](https://meiyongai.github.io/Obelisk/en/downloads/jpx-1h.obelisk.json) | 32 | Persistent and Isekai |
| [JPX One-handed · Tower](https://meiyongai.github.io/Obelisk/en/downloads/jpx-1h-tower.obelisk.json) | 32 | Isekai Tower |
| [JPX Two-handed](https://meiyongai.github.io/Obelisk/en/downloads/jpx-2h.obelisk.json) | 45 | Persistent and Isekai |
| [JPX Staff](https://meiyongai.github.io/Obelisk/en/downloads/jpx-staff.obelisk.json) | 34 | Persistent and Isekai |

## Isekai two-handed

| Download | Rules | Use for |
| --- | ---: | --- |
| [Isekai 2H 1.9 · Manual recovery](https://meiyongai.github.io/Obelisk/en/downloads/isekai-2h-1.9-manual.obelisk.json) | 86 | Tower and Item World, pause for emergencies |
| [Isekai 2H 1.9 · Automatic recovery](https://meiyongai.github.io/Obelisk/en/downloads/isekai-2h-1.9-auto.obelisk.json) | 86 | Tower and Item World, try emergency supplies |
| [Isekai 2H · Grindfest](https://meiyongai.github.io/Obelisk/en/downloads/isekai-2h-grindfest.obelisk.json) | 43 | Grindfest, with level-based supplies and skills chosen by enemy status |

### Which 1.9 setup should I use?

Start with **Manual recovery**. It hands control back at critically low HP when healing is unavailable. **Automatic recovery** tries extra scrolls and elixirs when conditions allow. It can still pause if protection is insufficient. Both variants use routine supplies.

Both files select one of five tiers by level difference. In shared settings, `autoRecovery` controls emergency supplies and `tier = 0` selects the tier automatically. One file covers Tower and Item World. Import and bind Grindfest separately.

## Conversion notes

These editable rules run without JPX scripts. Target selection can share a block with an action, while script branches may require several blocks. Offline replays cover selected scenarios. Gear, effects and recorded turns affect the result, so try a familiar battle first.

[Create a battle setup](battle.md) · [AI Skill](ai-guide.md)
