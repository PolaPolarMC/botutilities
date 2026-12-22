# Bot Utilities 3.1.5 — custom command storage audit

## Changes
- Added `/botrank` for custom Void-rank profile CRUD, nick pools, kit/items, faction, skin, natural-rank weight and manual spawn.
- Added `/botspawntype` for reusable spawn presets, rank linkage, PvPBot type, BotNick mode, faction/kit, enabled state and 0-1 rarity.
- Added `/botspawnarea` for repeating spawn areas saved outside `config.yml`.
- Added `CustomContentStore` with three independent files: `custom-ranks.yml`, `custom-spawn-types.yml`, `custom-spawn-areas.yml`.
- Wired external rank profiles into rank normalization, nick resolution, weighted natural Void rank selection, skin, unarmed state, kit and custom item application.
- Wired external spawn presets into `NaturalSpawns.resolveSpawnSpec()` and tab completion.
- Wired external spawn areas into the natural-spawn scheduler, status, manual trigger and enable/disable paths.
- File-backed spawn areas run independently of `natural-spawns.enabled`; use `/botspawnarea enable <name> on|off` to control them.
- Preserved legacy `/nullkit` and `/botnatural` behavior for existing config-backed profiles/areas.
- Preserved bundled `src/main/resources/config.yml` byte-for-byte from 3.1.4 source archive.
- Removed no existing config keys or comments. Schematic4J remains absent.

## Validation
- Java 21 compiler parser: 0 syntax errors across Java sources.
- `CustomContentStore.java` compiled against minimal Bukkit API stubs to validate its own Java types/switch syntax.
- `plugin.yml` parses as YAML; all 3 new commands are declared.
- `config.yml` parses as YAML and was not edited by this change.
- Full Gradle/Paper/WorldEdit/ProtocolLib compile not run: Gradle and dependency JARs unavailable in this environment.
- Live Paper 1.21.11 + PvPBot runtime test not run.

## Known runtime requirements
- All 3 new commands require `botnick.admin`.
- Actual PvPBot spawn requests still require an online player with `pvpbot.admin` due to PvPBot command restrictions.
- Custom Void ranks require `invisible-spawns.enabled: true`.
- File-backed spawn areas require PvPBot enabled; they are controlled independently of `natural-spawns.enabled`.
