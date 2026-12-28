JAWMS gives every player one persistent mana pool for Electroblob's Wizardry. Wand spells draw mana from the player instead of from each wand, mana regenerates over time, Wizardry equipment improves the player's mana capabilities, and a configurable bar shows the current amount.

There are already good mods that add player mana to Wizardry, including [Wizardry Player Mana](https://www.curseforge.com/minecraft/mc-mods/wizardry-player-mana) and [Wizardry Player Mana Tweaked](https://www.curseforge.com/minecraft/mc-mods/wizardryplayermanatweaked). Those solutions work well for their intended scope. JAWMS focuses on a more extensive system for players, modpack creators, and addon developers who want detailed control over the complete mana economy.<br>

<span style="color:#d6a100">**AI usage disclaimer:** This mod was developed with AI-agent assistance using [this agent workflow](https://github.com/mahghuuuls/minecraft-1.12.2-mod-agent-workflow). The project owner reviewed the work during development.</span>

## For Players

### What Changes While Playing

- You start with full mana. All your wands share that pool, and you keep your remaining mana through death, dimension changes and reconnects.
- Raising your maximum mana doesn't refill the pool. If changing gear or wands lowers your maximum, you lose any mana above the new limit.
- In Survival, wand spells draw on player mana. Demonic Seal can cover a shortfall with hunger for eligible casts. Scrolls don't use player mana.
- Mana crystals still work for crafting and charging Wizard armor, but no longer recharge wands.
- Mana regenerates naturally, but regeneration normally pauses briefly after casting and while channeling a continuous spell.
- Wizardry armor and robes increase maximum mana and mana regeneration.
- Mana flasks restore player mana, with any configured remainder going to eligible Wizard armor.
- Wizardry upgrades, artefacts, Demonic Seal, and Font of Mana have been adapted to interact with player mana.

Wizardry's spell selection, tiers, cooldowns, progression, charge-up behavior, and spell effects remain in place. JAWMS replaces the mana resource rather than replacing Wizardry's complete casting system.

### Mana Bar and Companion Addons

The built-in blue bar hides at full mana by default. Cast a spell that spends mana in Survival to see it. Creative casting doesn't spend mana. You can change the numbers, position, size and fill direction, or turn the bar off.

**[Just Some Bars](https://www.curseforge.com/minecraft/mc-mods/just-some-bars)**

Just Some Bars (JSB) can automatically display your mana in place of the built-in bar. JSB controls where and when it appears. When the server rejects a wand cast for insufficient mana, the bar can flash red. Without server support for that notification, the bar still works but won't flash.

You don't need to disable the built-in bar. If JSB hides a full bar, JAWMS keeps it hidden. When JSB hands control back, for example in Creative mode, your built-in settings apply again. If you see two mana bars, check whether another HUD addon is drawing its own.

Players can customize or extend JAWMS with companion addons:

- [JAWMS Hud Styles](https://www.curseforge.com/minecraft/mc-mods/jawms-hud-styles) replaces the basic bar with compact configurable HUD styles beside the hotbar.
- [JAWMS Classic Bar Integration](https://www.curseforge.com/minecraft/mc-mods/jawms-classic-bar) displays JAWMS mana as part of Classic Bar Legacy's HUD stack.
- [JAWMS Additions](https://www.curseforge.com/minecraft/mc-mods/jawms-additions) expands the mana system with new potions, enchantments, and Baubles.
- [JAWMS Integrations](https://www.curseforge.com/minecraft/mc-mods/jawms-integrations) adds optional compatibility between JAWMS and other mods.

### Requirements

Required:

- Electroblob's Wizardry `4.3.20` or newer
- MixinBooter `10.7` or newer (provided by Cleanroom; install separately on standard Forge)

Optional:

- Baubles `1.5.2` or newer for equipped Baubles-slot effects
- Just Some Bars on the client for the alternative mana display. The server doesn't need JSB.

If you use Wizardry 4.3.19, update Wizardry before starting JAWMS 1.6.1. Wizardry versions newer than 4.3.20 are untested. For multiplayer, install the same version of JAWMS on the client and server.

## For Modpack Creators

JAWMS is designed so that its default balance can be replaced without writing another mod. A pack can configure:

- Base maximum mana, mana regeneration, and the delay before regeneration resumes.
- The mana added by each Wizardry armor slot.
- A general spell-cost formula based on the original Wizardry cost and spell tier.
- Base cost overrides for individual spells.
- The strength of diminishing-return Spell Efficiency.
- Mana flask restoration and Wizard armor overflow behavior.
- Mana properties granted by any registered item while worn, equipped as a Bauble, or held in either hand.
- The player-mana behavior of Wizardry upgrades, artefacts, Demonic Seal, and Font of Mana.
- The local appearance and visibility of the built-in mana bar.
- Which registered addon modifier providers a server permits.

### Addon-managed Cast Costs

An addon that registers a cast-cost participant can charge its own resource alongside mana. It can refuse an unaffordable cast or stop a continuous spell after its final effect and payment.

### Configuration Files and Reloading

JAWMS generates three files:

- `config/jawms/jawms.cfg` controls the shared mana economy, spell costs, flasks, Wizardry armor defaults, Spell Efficiency, configured item modifiers, and addon-provider controls.
- `config/jawms/integrations/ebwizardry.cfg` controls Wizardry upgrades, artefacts, Demonic Seal, and Font of Mana.
- `config/jawms/jawms-client.cfg` controls the local HUD.

Server operators can apply valid server-side changes with `/jawms reload`. See the [Command Reference](https://github.com/mahghuuuls/jawms/blob/main/docs/COMMANDS.md) for permissions and troubleshooting tools. If an integration file contains an invalid value, JAWMS keeps the previous valid integration rules instead of partially applying a broken revision. The detailed reference below explains the defaults, formulas, and configured-item rule format.

## For Mod Developers

JAWMS includes a documented API for addons. Developers can find setup instructions and the full technical reference in the [Addon Development Guide](https://github.com/mahghuuuls/jawms/blob/main/docs/ADDON-DEVELOPMENT.md).

## Detailed System Reference

### Mana Stats and Modifier Arithmetic

JAWMS uses these distinct concepts:

- **Mana:** The player's current casting resource.
- **Maximum Mana:** The size of the player's mana pool.
- **Mana Regen:** Mana restored per second when regeneration is allowed.
- **Mana Regen Delay:** How long regeneration is blocked after casting.
- **Spell Efficiency:** Diminishing-return points that reduce spell costs.
- **Spell Cost Multiplier:** An independent global or element-specific factor that can raise or lower spell costs.

Maximum mana, mana regeneration, and regeneration delay all use the same ordering:

```text
max(0, configured base + sum(flat bonuses))
    * (1 + sum(percentage increases) / 100)
    * product(1 - each percentage reduction / 100)
```

Percentage increases add together. Each percentage reduction is a separate remaining-value multiplier. After those factors, maximum mana is rounded down and bounded to at least `1`. Mana regeneration remains non-negative and can accumulate fractional mana internally. Regeneration delay remains non-negative and is rounded upward only when converted to game ticks.

Permissions such as regenerating during the post-cast delay or during continuous casting are separate from the numerical regeneration rate.

### Default Mana and Wizardry Armor

The default values in `config/jawms/jawms.cfg` are:

```properties
mana {
    S:baseMaximum=60
    S:baseRegeneration=2.4
    S:regenerationLockoutSeconds=2.0
}

wizardry_armor_defaults {
    B:enabled=true
    S:helmetMaximum=10
    S:helmetFlatRegeneration=0.4
    S:chestMaximum=10
    S:chestFlatRegeneration=0.4
    S:legsMaximum=10
    S:legsFlatRegeneration=0.4
    S:bootsMaximum=10
    S:bootsFlatRegeneration=0.4
}
```

An unequipped player therefore has `60` maximum mana and `2.4` mana regen. Every equipped Wizardry armor or robe piece adds `10` maximum mana and `0.4` mana regen, producing `100` maximum mana and `4` mana regen with a full set.

### Adding Mana Properties to Existing Items

The `item_modifiers.rules` list can assign mana properties to any registered item without writing an addon. A rule uses this format:

```text
namespace:item[@metadata-or-*]=field:value;field:value
```

The item contributes only while equipped as armor or a Bauble, or held in the main hand or offhand. Items elsewhere in the inventory do nothing. Separate active slots contribute separately. `@*` matches every metadata value; use a number such as `@3` to target one variant. NBT matching is not supported.

For example:

```properties
item_modifiers {
    S:rules <
        minecraft:diamond_chestplate@*=flat_maximum:20;flat_regeneration:0.5
        minecraft:blaze_rod@*=maximum_increase:25;regeneration_increase:50;global_efficiency:20;cost_multiplier_fire:0.75
     >
}
```

The chestplate gives `+20 Mana` and `+0.5 Mana regen` while worn. The held blaze rod gives `+25% Mana`, `+50% Mana regen`, `+20 Spell efficiency`, and `-25% Fire spell mana cost`.

JAWMS automatically adds synchronized values to the matched item's tooltip. Helpful changes appear in blue; penalties such as lower mana, lower regeneration, a longer regeneration delay, or higher spell cost appear in red. Editing the rule and running `/jawms reload` updates both server behavior and connected-client tooltips.

Available fields include:

- `flat_maximum`, `maximum_increase`, and `maximum_reduction`
- `flat_regeneration`, `regeneration_increase`, and `regeneration_reduction`
- `flat_lockout`, `lockout_increase`, and `lockout_reduction`
- `global_efficiency` and element-specific values such as `efficiency_fire`
- `global_cost_multiplier` and element-specific values such as `cost_multiplier_fire`
- `regenerate_during_lockout` and `regenerate_during_continuous`

A configured item rule is authoritative for that item: it replaces the complete built-in Wizardry armor or addon-provided item contribution instead of silently stacking with it.

### Spell Costs

The general spell-cost formula uses each spell's original Wizardry mana cost and tier. Individual spell overrides take precedence when the original balance does not fit the player-mana economy.

The default configuration is:

```properties
spells {
    S:formula=min(original_cost, tier * 25)

    S:overrides <
     >
}
```

`original_cost` is the spell's cost before Wizardry applies its mana consumption multiplier. `tier` is `1` for novice, `2` for apprentice, `3` for advanced, and `4` for master. The default formula keeps inexpensive spells at their original cost while capping the configured base cost by tier at `25`, `50`, `75`, or `100` mana.

For example, a novice spell with an original cost of 20 keeps a base cost of 20 even when Wizardry's mana consumption multiplier is set to 2. A JAWMS override of 7 sets its base cost to 7. Wizardry's cooldown multiplier still applies once.

The expression language supports numbers, both variables, parentheses, and these operations:

- Addition and multiplication: `original_cost + tier * 5`
- Subtraction and division: `(original_cost - 2) / tier`
- Remainder and exponentiation: `(tier ^ 2) % 5`
- Minimum and maximum: `min(original_cost, tier * 25)` and `max(1, original_cost)`
- Absolute value: `abs(original_cost - 50)`
- Rounding down or up: `floor(original_cost / 3)` and `ceil(original_cost / 3)`
- Nearest whole number: `round(original_cost / 3)`

Overrides use a full spell registry ID and a non-negative whole-number cost:

```properties
spells {
    S:formula=min(original_cost, tier * 25)

    S:overrides <
        ebwizardry:black_hole=120
        ebwizardry:magic_missile=4
     >
}
```

Spell books show the server's base cost. Spell Efficiency and other modifiers can change what you pay.

An override always wins over the formula. Invalid formulas or results fall back safely to the affected spell's original cost, while an unknown override is ignored with a warning.

Spell Efficiency is not a percentage. With configured scale `K`, its cost factor is:

```text
K / (K + applicable efficiency)
```

With the default scale of `100`, `100` efficiency makes spells cost half as much, `200` makes them cost one third, and `300` makes them cost one quarter. Global and matching-element cost multipliers then multiply independently with the efficiency factor and Wizardry's retained contextual cost factor before the final cost is rounded upward.

Continuous spells consume their configured per-second cost in half-second portions. If the next portion cannot be paid, casting stops without making mana negative.

### Electroblob's Wizardry Integration

Wizardry armor and robes give flat maximum mana and mana regeneration by default, so a prepared wizard benefits more from later percentage bonuses. Their original spell-cost reductions are replaced by school-matching Spell Efficiency.

JAWMS gives configurable player-mana behavior to Wizardry mechanics that previously depended on wand mana:

- **Storage:** increases maximum mana while an upgraded wand is held.
- **Condenser:** increases mana regeneration while an upgraded wand is held.
- **Siphon:** restores mana after qualifying kills.
- **Melee:** spends player mana to enhance successful wand melee attacks.
- **Ring of Condensing:** each active ring adds 0.5 mana per second by default. With Baubles, equip rings in ring slots. Without Baubles, Wizardry selects active rings from your hands and hotbar. Only the selected rings stack.
- **Ring of Siphoning:** improves Siphon's mana restoration.
- **Ring of Extraction:** restores mana after attributable Wizardry sorcery kills.
- **Perfectionist:** refunds the player mana paid for a Force Arrow that misses.
- **Demonic Seal:** can cover a mana shortfall with hunger while retaining a configurable minimum hunger level.
- **Font of Mana:** grants mana regeneration and can permit regeneration during the post-cast delay.

Each replacement can be enabled, disabled, and tuned independently. Disabling one never brings obsolete wand-mana behavior back. Unrelated Wizardry behavior, such as Font cooldown reduction and Wizard armor's separate defensive mana, remains intact.

Mana flasks restore player mana first, then send any remaining configurable restoration to eligible Wizard armor. They never refill wand mana, and their tooltips show the configured amount and behavior.

### Built-in HUD Reference

The built-in HUD can:

- Be enabled or disabled.
- Hide while mana is full.
- Show no number, current mana, maximum mana, or both values.
- Change text scale, bar length, and thickness.
- Use any of nine screen anchors with positive or negative offsets.
- Fill left-to-right, right-to-left, bottom-to-top, or top-to-bottom.

Changes apply without restarting Minecraft. The bar renders below chat so messages remain readable. Addons can claim only the built-in rendering callback and draw a completely different HUD while continuing to receive synchronized mana data.

Source code: [github.com/mahghuuuls/jawms](https://github.com/mahghuuuls/jawms)
