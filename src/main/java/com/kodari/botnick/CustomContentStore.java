package com.kodari.botnick;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Stores command-created ranks and spawn types outside config.yml. */
final class CustomContentStore {
    private final BotNick plugin;
    private final File ranksFile;
    private final File spawnTypesFile;
    private final File spawnAreasFile;
    private YamlConfiguration ranks = new YamlConfiguration();
    private YamlConfiguration spawnTypes = new YamlConfiguration();
    private YamlConfiguration spawnAreas = new YamlConfiguration();

    CustomContentStore(BotNick plugin) {
        this.plugin = plugin;
        this.ranksFile = new File(plugin.getDataFolder(), "custom-ranks.yml");
        this.spawnTypesFile = new File(plugin.getDataFolder(), "custom-spawn-types.yml");
        this.spawnAreasFile = new File(plugin.getDataFolder(), "custom-spawn-areas.yml");
        reload();
    }

    void reload() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("Could not create BotNick data folder for custom content.");
        }
        ranks = YamlConfiguration.loadConfiguration(ranksFile);
        spawnTypes = YamlConfiguration.loadConfiguration(spawnTypesFile);
        spawnAreas = YamlConfiguration.loadConfiguration(spawnAreasFile);
    }

    ConfigurationSection rank(String id) {
        String key = findKey(ranks, "ranks", id);
        return key == null ? null : ranks.getConfigurationSection("ranks." + key);
    }

    ConfigurationSection spawnType(String id) {
        String key = findKey(spawnTypes, "types", id);
        return key == null ? null : spawnTypes.getConfigurationSection("types." + key);
    }

    List<String> rankIds() { return keys(ranks, "ranks"); }
    List<String> spawnTypeIds() { return keys(spawnTypes, "types"); }
    ConfigurationSection spawnArea(String id) {
        String key = findKey(spawnAreas, "areas", id);
        return key == null ? null : spawnAreas.getConfigurationSection("areas." + key);
    }
    List<String> spawnAreaIds() { return keys(spawnAreas, "areas"); }

    boolean hasRank(String id) {
        ConfigurationSection section = rank(id);
        return section != null && section.getBoolean("enabled", true);
    }

    boolean createRank(String id, String faction) {
        return createRank(id, faction, "invis");
    }

    boolean createRank(String id, String faction, String spawnType) {
        String key = cleanId(id);
        if (key == null || Set.of("general", "commander", "null-general", "null-generals", "null-commander", "null-commanders").contains(key)
                || rank(key) != null) return false;
        String path = "ranks." + key;
        String resolvedType = normalizeRankType(spawnType);
        ranks.set(path + ".enabled", true);
        ranks.set(path + ".faction", faction == null || faction.isBlank() ? key : faction.trim());
        ranks.set(path + ".type", resolvedType);
        ranks.set(path + ".spawn-type", resolvedType);
        ranks.set(path + ".kit", "");
        ranks.set(path + ".spawn-weight", 1.0);
        ranks.set(path + ".unarmed", true);
        ranks.set(path + ".nicks", new ArrayList<String>());
        ranks.set(path + ".items", new ArrayList<String>());
        ranks.set(path + ".skin-value", "");
        ranks.set(path + ".skin-signature", "");
        return saveRanks();
    }

    String rankType(String id) {
      ConfigurationSection s = rank(id);
      String raw = s == null ? "invis" : s.getString("type", "invis");
      return normalizeRankType(raw);
   }

   boolean setRankType(String id, String type) {
      String key = findKey(ranks, "ranks", id);
      if (key == null) return false;
      ranks.set("ranks." + key + ".type", normalizeRankType(type));
      return saveRanks();
   }

   static String normalizeRankType(String type) {
      if (type == null || type.isBlank()) return "invis";
      String t = type.trim().toLowerCase(Locale.ROOT);
      return switch (t) {
         case "invis", "invisible" -> "invis";
         case "soul", "soulkeeper", "soulkeepers" -> "soul";
         case "void", "null" -> "void";
         default -> {
            String cleaned = t.replaceAll("[^a-z0-9_-]", "");
            yield cleaned.isEmpty() ? "invis" : cleaned;
         }
      };
   }



   boolean deleteRank(String id) {
        String key = findKey(ranks, "ranks", id);
        if (key == null) return false;
        ranks.set("ranks." + key, null);
        return saveRanks();
    }

    boolean createSpawnArea(String id, Map<String, Object> values) {
        String key = cleanId(id);
        if (key == null || spawnArea(key) != null || values == null) return false;
        String path = "areas." + key;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            String child = entry.getKey();
            if (child == null || !child.matches("[a-z0-9-]{1,48}")) return false;
            spawnAreas.set(path + "." + child, entry.getValue());
        }
        return saveSpawnAreas();
    }

    boolean deleteSpawnArea(String id) {
        String key = findKey(spawnAreas, "areas", id);
        if (key == null) return false;
        spawnAreas.set("areas." + key, null);
        return saveSpawnAreas();
    }

    boolean setSpawnAreaEnabled(String id, boolean enabled) {
        String key = findKey(spawnAreas, "areas", id);
        if (key == null) return false;
        spawnAreas.set("areas." + key + ".enabled", enabled);
        return saveSpawnAreas();
    }

    boolean createSpawnType(String id, String requested, double rarity) {
        String key = cleanId(id);
        if (key == null || Set.of("normal", "random", "void", "neutral", "frozen", "invisible", "soul",
                "null-general", "null-generals", "null-commander", "null-commanders").contains(key)
                || spawnType(key) != null || !Double.isFinite(rarity) || rarity < 0.0 || rarity > 1.0) return false;
        String path = "types." + key;
        String type = requested == null ? "normal" : requested.trim();
        String lower = type.toLowerCase(Locale.ROOT);
        String rank = "";
        String pvpType = lower;
        String mode = "none";
        if (lower.startsWith("rank:")) {
            String rankId = lower.substring("rank:".length());
            rank = normalizeRankRef(rankId);
            if (rank == null || !validRankRef(rank)) return false;
            pvpType = "void";
        } else if (lower.equals("null-generals") || lower.equals("null-general") || lower.equals("nullgenerals") || lower.equals("nullgeneral")) {
            rank = "general";
            pvpType = "void";
        } else if (lower.equals("null-commanders") || lower.equals("null-commander") || lower.equals("nullcommanders") || lower.equals("nullcommander")) {
            rank = "commander";
            pvpType = "void";
        } else if (lower.equals("invisible") || lower.equals("soul")) {
            mode = lower;
            pvpType = "normal";
        } else if (!validPvpType(lower)) {
            return false;
        }
        spawnTypes.set(path + ".enabled", true);
        spawnTypes.set(path + ".pvpbot-type", pvpType);
        spawnTypes.set(path + ".rank", rank);
        spawnTypes.set(path + ".botnick-mode", mode);
        spawnTypes.set(path + ".faction", "");
        spawnTypes.set(path + ".kit", "");
        spawnTypes.set(path + ".rarity", rarity);
        return saveSpawnTypes();
    }

    boolean deleteSpawnType(String id) {
        String key = findKey(spawnTypes, "types", id);
        if (key == null) return false;
        spawnTypes.set("types." + key, null);
        return saveSpawnTypes();
    }

    boolean setRankField(String id, String field, String value) {
        String key = findKey(ranks, "ranks", id);
        if (key == null || value == null) return false;
        String f = field.toLowerCase(Locale.ROOT);
        String path = "ranks." + key + ".";
        switch (f) {
            case "faction" -> {
                if (!validText(value, 48)) return false;
                ranks.set(path + "faction", value.trim().equalsIgnoreCase("none") ? "" : value.trim());
            }
            case "kit" -> {
                if (!validText(value, 80)) return false;
                ranks.set(path + "kit", value.trim().equalsIgnoreCase("none") ? "" : value.trim());
            }
            case "weight", "spawn-weight" -> {
                Double number = parseFinite(value);
                if (number == null || number < 0 || number > 1_000_000) return false;
                ranks.set(path + "spawn-weight", number);
            }
            case "enabled", "unarmed" -> {
                Boolean bool = parseBoolean(value);
                if (bool == null) return false;
                ranks.set(path + f, bool);
            }
            case "skin-value", "skin-signature" -> {
                if (value.length() > 8192) return false;
                ranks.set(path + f, value.trim().equalsIgnoreCase("none") ? "" : value.trim());
            }
            default -> { return false; }
        }
        return saveRanks();
    }

    boolean addNick(String id, String nick) {
        ConfigurationSection section = rank(id);
        if (section == null || nick == null || !nick.matches("[A-Za-z0-9_]{3,16}")) return false;
        List<String> names = new ArrayList<>(section.getStringList("nicks"));
        for (String existing : names) if (existing.equalsIgnoreCase(nick)) return false;
        names.add(nick);
        ranks.set("ranks." + findKey(ranks, "ranks", id) + ".nicks", names);
        return saveRanks();
    }

    boolean removeNick(String id, String nick) {
        ConfigurationSection section = rank(id);
        if (section == null || nick == null) return false;
        List<String> names = new ArrayList<>(section.getStringList("nicks"));
        boolean removed = names.removeIf(n -> n.equalsIgnoreCase(nick));
        if (!removed) return false;
        ranks.set("ranks." + findKey(ranks, "ranks", id) + ".nicks", names);
        return saveRanks();
    }

    boolean addItem(String id, String itemSpec) {
        ConfigurationSection section = rank(id);
        if (section == null || itemSpec == null) return false;
        String[] parts = itemSpec.split(":", 2);
        Material material = Material.matchMaterial(parts[0].trim().toUpperCase(Locale.ROOT));
        if (material == null || !material.isItem()) return false;
        int amount = 1;
        if (parts.length == 2) {
            try { amount = Integer.parseInt(parts[1]); }
            catch (NumberFormatException ex) { return false; }
            if (amount < 1 || amount > 64) return false;
        }
        List<String> items = new ArrayList<>(section.getStringList("items"));
        items.add(material.name() + ":" + amount);
        ranks.set("ranks." + findKey(ranks, "ranks", id) + ".items", items);
        return saveRanks();
    }

    boolean clearItems(String id) {
        if (rank(id) == null) return false;
        ranks.set("ranks." + findKey(ranks, "ranks", id) + ".items", new ArrayList<String>());
        return saveRanks();
    }

    boolean setSpawnTypeField(String id, String field, String value) {
        ConfigurationSection section = spawnType(id);
        if (section == null || value == null) return false;
        String key = findKey(spawnTypes, "types", id);
        String path = "types." + key + ".";
        String f = field.toLowerCase(Locale.ROOT);
        switch (f) {
            case "enabled" -> {
                Boolean bool = parseBoolean(value);
                if (bool == null) return false;
                spawnTypes.set(path + "enabled", bool);
            }
            case "rarity" -> {
                Double number = parseFinite(value);
                if (number == null || number < 0 || number > 1) return false;
                spawnTypes.set(path + "rarity", number);
            }
            case "faction" -> {
                if (!validText(value, 48)) return false;
                spawnTypes.set(path + "faction", value.trim().equalsIgnoreCase("none") ? "" : value.trim());
            }
            case "kit" -> {
                if (!validText(value, 80)) return false;
                spawnTypes.set(path + "kit", value.trim().equalsIgnoreCase("none") ? "" : value.trim());
            }
            case "rank" -> {
                String rank = value.equalsIgnoreCase("none") ? "" : normalizeRankRef(value);
                if (rank == null || (!rank.isEmpty() && !validRankRef(rank))) return false;
                spawnTypes.set(path + "rank", rank);
                if (!rank.isEmpty()) spawnTypes.set(path + "pvpbot-type", "void");
            }
            case "type", "pvpbot-type" -> {
                String type = value.trim().toLowerCase(Locale.ROOT);
                if (type.equals("invisible") || type.equals("soul")) {
                    spawnTypes.set(path + "pvpbot-type", "normal");
                    spawnTypes.set(path + "botnick-mode", type);
                    spawnTypes.set(path + "rank", "");
                } else if (validPvpType(type)) {
                    spawnTypes.set(path + "pvpbot-type", type);
                    spawnTypes.set(path + "botnick-mode", "none");
                    if (!type.equals("void")) spawnTypes.set(path + "rank", "");
                } else return false;
            }
            case "mode", "botnick-mode" -> {
                String mode = value.trim().toLowerCase(Locale.ROOT);
                if (!Set.of("none", "invisible", "soul").contains(mode)) return false;
                spawnTypes.set(path + "botnick-mode", mode);
                if (!mode.equals("none")) {
                    spawnTypes.set(path + "pvpbot-type", "normal");
                    spawnTypes.set(path + "rank", "");
                }
            }
            default -> { return false; }
        }
        return saveSpawnTypes();
    }

    boolean commandRank(CommandSender sender, String[] args, InvisBots invis) {
        if (args.length == 0) {
            message(sender, "&eUsage: /botrank <create|settype|delete|list|info|set|addnick|removenick|additem|clearitems|spawn> ...");
            return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (args.length < 2 || args.length > 4) return usage(sender, "/botrank create <id> [faction] [invis|soul|void|<customType>]");
                String factionArg = args.length >= 3 ? args[2] : args[1];
                String typeArg = args.length == 4 ? args[3] : "invis";
                if (!createRank(args[1], factionArg, typeArg)) message(sender, "&cCould not create rank. Check ID or existing rank.");
                else message(sender, "&aCreated rank &f" + cleanId(args[1]) + "&a (type=&f" + rankType(args[1]) + "&a) in custom-ranks.yml. Add nicks with /botrank addnick.");
            }
            case "settype" -> {
                if (args.length != 3) return usage(sender, "/botrank settype <id> <invis|soul|void|<customType>>");
                if (!setRankType(args[1], args[2])) message(sender, "&cRank not found.");
                else message(sender, "&aSet spawn type for rank &f" + args[1].toLowerCase(Locale.ROOT) + " &ato &f" + rankType(args[1]) + "&a.");
            }
            case "delete", "remove" -> {
                if (args.length != 2) return usage(sender, "/botrank delete <id>");
                message(sender, deleteRank(args[1]) ? "&aDeleted custom rank &f" + args[1] + "&a." : "&cCustom rank not found.");
            }
            case "list" -> {
                List<String> ids = rankIds();
                message(sender, "&eFile ranks (&f" + ids.size() + "&e): " + (ids.isEmpty() ? "&7none" : "&f" + String.join(", ", ids)));
                message(sender, "&7Saved in plugins/BotNick/custom-ranks.yml; config.yml untouched.");
            }
            case "info" -> {
                if (args.length != 2) return usage(sender, "/botrank info <id>");
                ConfigurationSection r = rank(args[1]);
                if (r == null) { message(sender, "&cCustom rank not found."); break; }
                message(sender, "&eRank &f" + args[1] + " &7| type=&f" + rankType(args[1]) + " &7| enabled=&f" + r.getBoolean("enabled", true)
                        + " &7| faction=&f" + r.getString("faction", "") + " &7| kit=&f" + r.getString("kit", "")
                        + " &7| weight=&f" + r.getDouble("spawn-weight", 1.0) + " &7| unarmed=&f" + r.getBoolean("unarmed", true));
                message(sender, "&eNicks (&f" + r.getStringList("nicks").size() + "&e): &f" + String.join(", ", r.getStringList("nicks")));
                message(sender, "&eItems: &f" + String.join(", ", r.getStringList("items")));
            }
            case "set" -> {
                if (args.length < 4) return usage(sender, "/botrank set <id> <faction|kit|weight|enabled|unarmed|skin-value|skin-signature> <value>");
                String value = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                message(sender, setRankField(args[1], args[2], value) ? "&aUpdated rank &f" + args[1] + "&a." : "&cInvalid rank, field, or value.");
            }
            case "addnick" -> {
                if (args.length != 3) return usage(sender, "/botrank addnick <id> <nick>");
                message(sender, addNick(args[1], args[2]) ? "&aAdded nick to &f" + args[1] + "&a." : "&cInvalid, duplicate, or unknown nick/rank.");
            }
            case "removenick" -> {
                if (args.length != 3) return usage(sender, "/botrank removenick <id> <nick>");
                message(sender, removeNick(args[1], args[2]) ? "&aRemoved nick from &f" + args[1] + "&a." : "&cNick or rank not found.");
            }
            case "additem" -> {
                if (args.length != 3) return usage(sender, "/botrank additem <id> <MATERIAL[:amount]>");
                message(sender, addItem(args[1], args[2]) ? "&aAdded item to &f" + args[1] + "&a." : "&cInvalid item or rank. Amount must be 1-64.");
            }
            case "clearitems" -> {
                if (args.length != 2) return usage(sender, "/botrank clearitems <id>");
                message(sender, clearItems(args[1]) ? "&aCleared items for &f" + args[1] + "&a." : "&cRank not found.");
            }
            case "spawn" -> {
                if (args.length < 2 || args.length > 3) return usage(sender, "/botrank spawn <id> [faction]");
                if (invis == null) message(sender, "&cInvisible/Void rank system unavailable.");
                else invis.spawnRankFromCommand(sender, "custom:" + args[1], args.length == 3 ? args[2] : "");
            }
            default -> message(sender, "&eUsage: /botrank <create|settype|delete|list|info|set|addnick|removenick|additem|clearitems|spawn> ...");
        }
        return true;
    }

    boolean commandSpawnType(CommandSender sender, String[] args) {
        if (args.length == 0) {
            message(sender, "&eUsage: /botspawntype <create|delete|list|info|set> ...");
            return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (args.length < 3 || args.length > 4) return usage(sender, "/botspawntype create <id> <normal|random|void|neutral|frozen|invisible|soul|rank:<id>|null-generals|null-commanders> [rarity]");
                double rarity = 1.0;
                if (args.length == 4) {
                    Double parsed = parseFinite(args[3]);
                    if (parsed == null) return usage(sender, "Rarity must be 0.0-1.0.");
                    rarity = parsed;
                }
                boolean ok = createSpawnType(args[1], args[2], rarity);
                message(sender, ok ? "&aCreated spawn type &f" + cleanId(args[1]) + "&a in custom-spawn-types.yml."
                        : "&cCould not create type. Check ID, base type/rank, and rarity 0.0-1.0.");
            }
            case "delete", "remove" -> {
                if (args.length != 2) return usage(sender, "/botspawntype delete <id>");
                message(sender, deleteSpawnType(args[1]) ? "&aDeleted spawn type &f" + args[1] + "&a." : "&cSpawn type not found.");
            }
            case "list" -> {
                List<String> ids = spawnTypeIds();
                message(sender, "&eFile spawn types (&f" + ids.size() + "&e): " + (ids.isEmpty() ? "&7none" : "&f" + String.join(", ", ids)));
                message(sender, "&7Saved in plugins/BotNick/custom-spawn-types.yml; config.yml untouched.");
            }
            case "info" -> {
                if (args.length != 2) return usage(sender, "/botspawntype info <id>");
                ConfigurationSection t = spawnType(args[1]);
                if (t == null) { message(sender, "&cSpawn type not found."); break; }
                message(sender, "&eType &f" + args[1] + " &7| enabled=&f" + t.getBoolean("enabled", true)
                        + " &7| PvPBot=&f" + t.getString("pvpbot-type", "normal")
                        + " &7| rank=&f" + t.getString("rank", "") + " &7| rarity=&f" + t.getDouble("rarity", 1.0));
                message(sender, "&eFaction=&f" + t.getString("faction", "") + " &7| kit=&f" + t.getString("kit", "")
                        + " &7| BotNick mode=&f" + t.getString("botnick-mode", "none"));
            }
            case "set" -> {
                if (args.length < 4) return usage(sender, "/botspawntype set <id> <type|rank|mode|faction|kit|rarity|enabled> <value>");
                String value = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                message(sender, setSpawnTypeField(args[1], args[2], value) ? "&aUpdated spawn type &f" + args[1] + "&a." : "&cInvalid type, field, or value.");
            }
            default -> message(sender, "&eUsage: /botspawntype <create|delete|list|info|set> ...");
        }
        return true;
    }

    List<String> completeRank(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(matches(List.of("create", "delete", "remove", "list", "info", "set", "addnick", "removenick", "additem", "clearitems", "spawn"), args[0]));
        else if (args.length == 2 && !Set.of("create", "list").contains(args[0].toLowerCase(Locale.ROOT))) out.addAll(matches(rankIds(), args[1]));
        else if (args.length == 3 && args[0].equalsIgnoreCase("set")) out.addAll(matches(List.of("faction", "kit", "weight", "enabled", "unarmed", "skin-value", "skin-signature"), args[2]));
        else if (args.length == 3 && args[0].equalsIgnoreCase("additem")) out.addAll(matches(Arrays.asList("NETHERITE_SWORD", "NETHERITE_CHESTPLATE", "SHIELD", "GOLDEN_APPLE", "ENDER_PEARL", "TOTEM_OF_UNDYING"), args[2]));
        return out;
    }

    List<String> completeSpawnType(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(matches(List.of("create", "delete", "remove", "list", "info", "set"), args[0]));
        else if (args.length == 2 && !args[0].equalsIgnoreCase("create")) out.addAll(matches(spawnTypeIds(), args[1]));
        else if (args.length == 3 && args[0].equalsIgnoreCase("create")) out.addAll(matches(List.of("normal", "random", "void", "neutral", "frozen", "invisible", "soul", "null-generals", "null-commanders", "rank:"), args[2]));
        else if (args.length == 3 && args[0].equalsIgnoreCase("set")) out.addAll(matches(List.of("type", "rank", "mode", "faction", "kit", "rarity", "enabled"), args[2]));
        return out;
    }

    private static List<String> matches(List<String> values, String prefix) {
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String value : values) if (value.toLowerCase(Locale.ROOT).startsWith(p)) out.add(value);
        return out;
    }

    private boolean validRankRef(String rank) {
        if (rank.equals("general") || rank.equals("commander")) return true;
        return rank.startsWith("custom:") && hasRank(rank.substring(7));
    }

    private static String normalizeRankRef(String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (v.equals("general") || v.equals("null-generals") || v.equals("null-general")) return "general";
        if (v.equals("commander") || v.equals("null-commanders") || v.equals("null-commander")) return "commander";
        if (v.startsWith("custom:")) v = v.substring(7);
        return cleanId(v) == null ? null : "custom:" + cleanId(v);
    }

    private static boolean validPvpType(String type) {
        return Set.of("normal", "random", "void", "neutral", "frozen").contains(type);
    }

    private static String cleanId(String id) {
        if (id == null) return null;
        String value = id.trim().toLowerCase(Locale.ROOT);
        return value.matches("[a-z0-9_-]{1,32}") ? value : null;
    }

    private static boolean validText(String value, int max) {
        return value != null && value.trim().length() <= max && !value.contains("\n") && !value.contains("\r");
    }

    private static Double parseFinite(String value) {
        try {
            double d = Double.parseDouble(value);
            return Double.isFinite(d) ? d : null;
        } catch (RuntimeException ex) { return null; }
    }

    private static Boolean parseBoolean(String value) {
        if (value == null) return null;
        if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on") || value.equalsIgnoreCase("yes")) return true;
        if (value.equalsIgnoreCase("false") || value.equalsIgnoreCase("off") || value.equalsIgnoreCase("no")) return false;
        return null;
    }

    private static String findKey(YamlConfiguration config, String root, String id) {
        if (id == null) return null;
        ConfigurationSection section = config.getConfigurationSection(root);
        if (section == null) return null;
        for (String key : section.getKeys(false)) if (key.equalsIgnoreCase(id)) return key;
        return null;
    }

    private static List<String> keys(YamlConfiguration config, String root) {
        ConfigurationSection section = config.getConfigurationSection(root);
        return section == null ? new ArrayList<>() : new ArrayList<>(section.getKeys(false));
    }

    private boolean saveRanks() {
        try { ranks.save(ranksFile); return true; }
        catch (IOException ex) { plugin.getLogger().severe("Could not save custom-ranks.yml: " + ex.getMessage()); return false; }
    }

    private boolean saveSpawnTypes() {
        try { spawnTypes.save(spawnTypesFile); return true; }
        catch (IOException ex) { plugin.getLogger().severe("Could not save custom-spawn-types.yml: " + ex.getMessage()); return false; }
    }

    private boolean saveSpawnAreas() {
        try { spawnAreas.save(spawnAreasFile); return true; }
        catch (IOException ex) { plugin.getLogger().severe("Could not save custom-spawn-areas.yml: " + ex.getMessage()); return false; }
    }

    private boolean usage(CommandSender sender, String text) { message(sender, "&eUsage: " + text); return true; }
    private static void message(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
    }
}
