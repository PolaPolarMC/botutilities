# Bot Utilities 3.1.5 — custom rank, spawn type and spawn area commands

Command-created content is stored outside `config.yml`. The plugin creates these files inside `plugins/BotNick/` when first used:

- `custom-ranks.yml` — custom Void rank profiles, faction defaults, nicks, kit/items, skin and natural-rank weight.
- `custom-spawn-types.yml` — reusable spawn presets and per-attempt rarity.
- `custom-spawn-areas.yml` — repeating spawn areas, location mode, interval and bot cap.

Existing `config.yml` stays as-is. Existing `/nullkit` and `/botnatural` config-backed commands remain available for backwards compatibility.

## 1. Create custom rank

```text
/botrank create nightwatch nightwatch
/botrank addnick nightwatch NightWatch_01
/botrank addnick nightwatch NightWatch_02
/botrank set nightwatch faction nightwatch
/botrank set nightwatch kit nightwatch-kit
/botrank set nightwatch weight 0.5
/botrank set nightwatch unarmed false
/botrank additem nightwatch NETHERITE_SWORD:1
/botrank additem nightwatch GOLDEN_APPLE:8
/botrank info nightwatch
/botrank spawn nightwatch
```

Faction is passed to PvPBot. PvPBot creates faction automatically if it does not exist when bots spawn. Rank profiles are Void-only. `weight` controls share of `soulkeepers.natural-void-rank-chance`; it is not a direct percentage.

Other rank commands:

```text
/botrank list
/botrank set nightwatch enabled false
/botrank removenick nightwatch NightWatch_02
/botrank clearitems nightwatch
/botrank delete nightwatch
```

Supported `set` fields: `faction`, `kit`, `weight`, `enabled`, `unarmed`, `skin-value`, `skin-signature`.

## 2. Create spawn type

```text
/botspawntype create nightwatch-rare rank:nightwatch 0.03
/botspawntype set nightwatch-rare faction nightwatch
/botspawntype set nightwatch-rare kit nightwatch-kit
/botspawntype info nightwatch-rare
```

`0.03` = 3% chance per spawn attempt. Supported base types: `normal`, `random`, `void`, `neutral`, `frozen`, `invisible`, `soul`, `null-generals`, `null-commanders`, or `rank:<id>` for custom ranks.

```text
/botspawntype list
/botspawntype set nightwatch-rare rarity 0.01
/botspawntype set nightwatch-rare enabled false
/botspawntype delete nightwatch-rare
```

Supported `set` fields: `type`, `rank`, `mode`, `faction`, `kit`, `rarity`, `enabled`.

## 3. Create spawn area without config.yml

```text
/botspawnarea create nightwatch-zone here nightwatch-rare nightwatch nightwatch-kit 45 20
```

Args: `<name> <here|player> <type> [faction] [kit] [intervalSeconds] [maxBots]`.

- `here` saves current world + coordinates.
- `player` follows a random online non-bot player.
- `45` = attempt interval in seconds.
- `20` = maximum bots in area.
- Spawn areas live in `custom-spawn-areas.yml`, not `config.yml`.
- File-backed areas have their own `enabled` flag and run independently of `natural-spawns.enabled`; toggle each with `/botspawnarea enable <name> on|off`.

More commands:

```text
/botspawnarea list
/botspawnarea info nightwatch-zone
/botspawnarea spawn nightwatch-zone
/botspawnarea enable nightwatch-zone off
/botspawnarea delete nightwatch-zone
```

Existing `/botnatural create` still writes legacy areas to `config.yml`. Use `/botspawnarea create` to avoid touching it.

## Permissions and requirements

All new commands require `botnick.admin`. Actual spawning additionally requires an online player sender with `pvpbot.admin`, matching existing PvPBot spawn restrictions. BotNick's invisible-spawn subsystem must be enabled for custom Void ranks. PvPBot must be enabled for natural spawn areas.
