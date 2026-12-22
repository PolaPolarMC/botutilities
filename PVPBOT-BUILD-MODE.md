# PvPBot-native schematic building (Bot Utilities 3.1.1)

## Enable

Set this in `plugins/BotNick/config.yml`:

```yaml
construction:
  paste-mode: pvpbot
  builder-radius: 64
  pvpbot-max-volume: 75000
  pvpbot-placement-preparation-blocks-per-tick: 2000
  pvpbot-scaffold-material: COBBLESTONE
  insta-supply: true
```

Existing configs are not overwritten when the plugin updates. Set `paste-mode: pvpbot` manually if your current config still says `direct` or `bot`.

## Modes

- `pvpbot`: use PvPBot's own AI building controller. Bots navigate, clear obstructions, restock required blocks, place blockstates and remove their scaffolds.
- `direct` or `blimp`: paste blockstates in bounded Bukkit batches (512 blocks/tick by default). This is fast bulk paste, not physical bot construction.
- `bot`: retain Bot Utilities' legacy visual bot-placement mode.

PvPBot must be installed and enabled. WorldEdit is still required by Bot Utilities for schematic clipboard reading and blockstate conversion. The bridge uses reflection against PvPBot's public 1.2.0 runtime API; no decompiled PvPBot classes or PvPBot JAR are bundled in this project.

`pvpbot-max-volume` defaults to 75,000 and is clamped at 150,000. PvPBot's `BuildJob.fromPlacements` constructs and sorts task data synchronously, so this cap helps prevent long main-thread stalls. Increase only after measuring server performance. Placement-payload preparation itself is spread across ticks.

## Verification status

The public API shape was checked against the supplied PvPBot 1.2.0 remapped JAR using `javap`. The new reflection bridge compiles against minimal Bukkit API stubs. YAML parses and Java source has no parser/syntax diagnostics. Full Gradle build and live Paper 1.21.11 testing were not possible in this environment because Gradle and Paper/WorldEdit/ProtocolLib API JARs were unavailable.
