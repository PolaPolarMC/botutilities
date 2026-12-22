# Custom factions, spawn types, and rarity

Bot Utilities can use existing or new PvPBot factions/kits in reusable spawn presets. It can also define custom Void rank profiles (same role as Null Generals/Null Commanders) with their own nick pool, faction, kit/items, skin, and spawn weight.

**Existing server configs are not overwritten or auto-merged.** Add only new sections/keys shown below to your current `config.yml`; keep your existing settings and values unchanged. New default keys are included in the plugin JAR for fresh installs.

## 1. Create custom Void rank

Add under `soulkeepers.custom-ranks` in `config.yml`:

```yaml
soulkeepers:
  custom-ranks:
    nightwatch:
      enabled: true
      spawn-weight: 0.5
      faction: nightwatch
      nicks:
        - NightWatch_01
        - NightWatch_02
        - NightWatch_03
      kit: nightwatch-kit
      items:
        - NETHERITE_SWORD:1
        - GOLDEN_APPLE:8
      skin-value: ""
      skin-signature: ""
      unarmed: false
```

Rules:
- `enabled: true` enables profile.
- `nicks` must be unique across all Soul/Null/custom-rank pools; 3–16 chars, letters/numbers/underscore. Duplicate/reserved names are skipped.
- `faction` names target PvPBot faction. PvPBot mass-spawn creates faction automatically if it does not already exist.
- PvPBot mass-spawn argument order is `<count> <kit> <faction>`; Bot Utilities fills `none` placeholders when either is blank.
- `kit` is optional PvPBot kit. `items` adds configured inventory items after rank spawn.
- `unarmed: false` preserves weapons/shields. `true` strips swords/shields like existing Null ranks.
- `skin-value` + `skin-signature` can override profile skin; leave both empty for built-in fallback.
- `spawn-weight: 0` disables this custom rank from random natural Void-rank assignment. Positive weight adds it to the weighted pool.

Custom rank commands:

```text
/nullkit custom:nightwatch list
/nullkit custom:nightwatch kit nightwatch-kit
# Legacy shorthand also works:
/nullkit custom:nightwatch nightwatch-kit
/nullkit custom:nightwatch add NETHERITE_SWORD:1 GOLDEN_APPLE:8
/nullkit custom:nightwatch spawn
/nullkit custom:nightwatch spawn nightwatch
```

The `spawn` action uses PvPBot's Void spawn command. Custom ranks remain Void bots, not Soul bots. The player issuing the command needs `pvpbot.admin` because PvPBot mass-spawn commands are player-only.

## 2. Create reusable custom spawn type

Add under `natural-spawns.custom-types`:

```yaml
natural-spawns:
  custom-types:
    nightwatch-rare:
      enabled: true
      pvpbot-type: void
      faction: nightwatch
      kit: ""
      rarity: 0.03
      rank: nightwatch
      botnick-mode: none
```

This preset means:
- Try spawn as `nightwatch` faction.
- Use custom `nightwatch` Void-rank profile and its configured kit/items.
- `rarity: 0.03` = 3% chance per spawn attempt.
- Rank profiles always spawn as PvPBot Void bots. `pvpbot-type` is ignored/forced to `void` when `rank` is set.

For an ordinary custom faction spawn with no special rank:

```yaml
natural-spawns:
  custom-types:
    red-guard:
      enabled: true
      pvpbot-type: normal
      faction: red
      kit: guard-kit
      rarity: 0.15
      rank: ""
      botnick-mode: none
```

Supported `pvpbot-type`: `normal`, `random`, `void`, `neutral`, `frozen`.
Supported `botnick-mode`: `none`, `invisible`, `soul`. Rank presets ignore `botnick-mode` so rank bots cannot accidentally become Soul bots.

## 3. Use custom type in spawn area or loop

Commands:

```text
/botnatural create nightwatch-spawn here nightwatch-rare
/botnatural area nightwatch-spawn on
/botnatural spawn nightwatch-spawn
/botnatural loop here red-guard
```

Or configure area directly:

```yaml
natural-spawns:
  areas:
    nightwatch-spawn:
      enabled: true
      mode: coordinates
      world: world
      x: 0.5
      y: 80
      z: 0.5
      type: nightwatch-rare
      faction: ""
      kit: ""
      count: 4
      max-bots: 12
      interval-seconds: 60
      min-radius: 6
      radius: 24
      require-player-within: 64
      # Optional override of custom type rarity:
      rarity: 0.03
```

Area `faction` overrides preset faction. Area `kit` overrides preset kit unless rank profile defines its own non-empty kit (rank-profile kit wins); if rank kit is blank, area/preset kit is used. Area `rarity`, when present, overrides preset rarity. Otherwise preset rarity applies to each attempt. `0` disables spawn attempts; `1` means 100% chance.

## 4. Tune Null General / Null Commander rarity and faction

```yaml
soulkeepers:
  natural-void-rank-chance: 0.25
  null-generals:
    spawn-weight: 2.0
    faction: generals
  null-commanders:
    spawn-weight: 1.0
    faction: commanders
  custom-ranks:
    nightwatch:
      enabled: true
      spawn-weight: 0.5
      faction: nightwatch
```

`natural-void-rank-chance` is chance that an otherwise unclaimed natural PvPBot Void bot receives any rank. `spawn-weight` values control relative split among available rank pools, not independent percentages. With weights `2 : 1 : 0.5`, rank assignments split roughly `57.1% General`, `28.6% Commander`, `14.3% Nightwatch`, while names remain available. Set a weight to `0` to remove that rank from random assignment without disabling explicit spawns. `faction` sets default PvPBot faction for that rank; command or spawn-area faction overrides it. PvPBot creates unknown faction names on mass-spawn.

All probabilities are clamped to `0.0–1.0`; invalid non-finite values fall back safely. Existing Null General/Commander config remains supported.

## Command-managed profiles outside config.yml

See `CUSTOM-COMMANDS.md` for `/botrank`, `/botspawntype` and `/botspawnarea`. These commands write to `custom-ranks.yml`, `custom-spawn-types.yml` and `custom-spawn-areas.yml` under `plugins/BotNick/`; `config.yml` is not edited. Use `/botspawnarea create` rather than `/botnatural create` when the repeating spawn area must also stay outside `config.yml`.
