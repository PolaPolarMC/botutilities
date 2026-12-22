# Bot Utilities dependencies

Target: Paper 1.21.11 / Java 21. Bot Utilities release: 3.1.3.

## Litematica reader

Bot Utilities uses its own bounded Java NBT reader for `.litematic` / `.litematica` files. It handles gzip-compressed and uncompressed NBT, region offsets, signed region dimensions, block-state palettes, and packed block-state indexes. Parsing is size/volume-limited before blocks are queued for placement. If the built-in reader rejects a file, Bot Utilities may try the WorldEdit reader already installed on the server.

**Schematic4J is not used.** Its Gradle dependency, Paper `libraries:` entry, imports, parser fallback, and runtime download declaration have been removed. Bot Utilities does not download or load Schematic4J. The VirusTotal screenshot showed one vendor flag out of 64; that alone does not prove malware, but the dependency is removed to avoid the risk and uncertainty.

## WorldEdit

WorldEdit remains an optional runtime integration for `.schem` / `.schematic` clipboard loading and paste operations. Built-in Litematica parsing does not require WorldEdit. If WorldEdit is absent or rejects a Litematica file, the bounded built-in reader remains the only Litematica parser.

## PvPBot builder integration

BotNick does not compile against or bundle PvPBot classes. In `construction.paste-mode: pvpbot`, it uses reflection against PvPBot 1.2.0 public API (`PvPBotPlugin`, `BotManager`, `BuildJob.fromPlacements`, and each bot's `BuildController.assign`). This keeps PvPBot optional at compile time while reusing its navigation, scaffold planning/teardown, obstruction mining, inventory restock, and block placement. BotNick registers the `BuildJob` in PvPBot's build-job registry so PvPBot's normal scheduler ticks it. Placement-list preparation is spread across ticks; `construction.pvpbot-max-volume` limits the final synchronous task conversion/sort. `construction.insta-supply` seeds the reserve from `BuildJob.bill()` so paired blocks are not overcounted.

The public API shape was checked against the user-supplied PvPBot 1.2.0 remapped JAR/source. This is not a live server test. Set `construction.paste-mode: pvpbot` in existing `config.yml`; old configs are not overwritten by Bukkit config migration. Use `direct` for Blimp-style bulk placement or `bot` for legacy BotNick movement mode.
