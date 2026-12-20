# Create a battle setup

Build two rules to try a Health Potion below 40% HP and otherwise attack the first enemy. [Download the finished setup](https://meiyongai.github.io/Obelisk/en/downloads/starter.obelisk.json) or follow the steps on your phone.

## Create and tag the setup

After signing in, open **Settings → Battle → Battle setups → New setup**. Tap **Name and tags**, enter a name and select a world, build and battle mode. For this example choose Persistent, one-handed and **General**. Adjust these to suit your character.

All three tags are required. General covers all modes. Tags describe the setup. Select it with **Apply** or assign it with **Auto-match**.

## Add the potion and attack rules

1. Tap **Add rule → Use item** and select Health Potion. The action node shows what this rule will do.
2. Choose **Add condition → HP**, select **below** and enter `40`. Confirm that the condition connects to the action.
3. Tap **＋** at the top and choose **Attack → First enemy**. Leave this rule unconditional.
4. In **Rule order**, put the potion above the attack using the drag handle or move controls. Tap **Save**.

![HP below 40% connected to the potion action](../images/en/rule-canvas-zh.png)

Each turn starts at the first enabled rule. Only the first matching, available action runs. If an action or target is unavailable, evaluation continues. An unconditional attack at the top can prevent the potion rule from ever running.

## Test the boundaries

| Situation | Decision |
| --- | --- |
| 39% HP, potion available | Drink the potion |
| Exactly 40% HP, potion available | Attack. The comparison is strict |
| 39% HP, potion on cooldown or unequipped | Try to attack |
| Unknown HP | Skip the HP check and try to attack |
| No usable action or target | Stop without sending an action |

To take over at low HP when the potion is unavailable, insert **Wait for your input** between the two rules with the same HP threshold. To take over when HP is unknown as well, add a separate wait rule before the attack using **More battle conditions** and `not known(hp)`.

## Edit nodes and priorities

Each canvas represents one action rule. Tap a condition to edit its reading, comparison or value. Tap an action to change it or choose a target. Dragging a node moves it. To rewire it, drag an output dot to an input dot.

- Combine all inputs to require both HP below 40% and at least two enemies.
- Accept any input to wait when HP is below 30% or MP is below 15%.
- **Not** reverses a test. With known HP, reversing “below 40%” gives “at least 40%”.

Disable rules on their action nodes or in **Rule order** without losing connections or priority. If all are disabled, no action is sent. If saving fails, check the name, tags, disconnected nodes and missing logic inputs.

## Apply or auto-match

**Apply** keeps a setup selected until you choose **Resume auto-match**. Under **Battle setups → Auto-match**, select a persona and gear set, then assign a setup for Arena, GrindFest, Item World, Tower, Colosseum or Encounter. Choose **Not set** to clear an assignment. Tap **Save**.

![Assignments by persona, gear set and battle mode](../images/en/binding.webp)

These selectors edit assignments only. In battle, the actual persona, gear set and mode must be known and match an assignment. By default, tap **Auto** to start each round.

## Import and share

Use **Export** to save a `.obelisk.json` file. On another device go to **Settings → Battle → Battle setups → Import** and review the rules. A duplicate name creates a separate setup. Exports preserve rules, order, disabled states and shared settings. Canvas positions and assignments and manual selections for each account and world stay on the device.

Try the [staff builds](staff.md) or [use the AI Skill](ai-guide.md) to tailor a file to your character.
