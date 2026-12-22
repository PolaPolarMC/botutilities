package com.kodari.botnick;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class GlowTeams implements Listener {

    private static final Map<String, NamedTextColor> COLOR_MAP = new HashMap<>();

    static {
        for (String name : NamedTextColor.NAMES.keys()) {
            NamedTextColor c = NamedTextColor.NAMES.value(name);
            if (c != null) {
                COLOR_MAP.put(name.toLowerCase(Locale.ROOT), c);
            }
        }
        for (NamedTextColor c : NamedTextColor.NAMES.values()) {
            COLOR_MAP.putIfAbsent(c.toString().toLowerCase(Locale.ROOT), c);
        }
        COLOR_MAP.put("purple", NamedTextColor.DARK_PURPLE);
        COLOR_MAP.put("pink", NamedTextColor.LIGHT_PURPLE);
        COLOR_MAP.put("cyan", NamedTextColor.DARK_AQUA);
        COLOR_MAP.put("magenta", NamedTextColor.LIGHT_PURPLE);
        COLOR_MAP.put("gray", NamedTextColor.GRAY);
        COLOR_MAP.put("grey", NamedTextColor.GRAY);
        COLOR_MAP.put("dark_grey", NamedTextColor.DARK_GRAY);
    }

    private final BotNick plugin;
    private final PvPBotApi api;
    private final Map<String, NamedTextColor> teamColors = new HashMap<>();
    private final Map<UUID, NamedTextColor> botColorOverride = new HashMap<>();
    private final Map<String, NamedTextColor> factionColorOverride = new HashMap<>();
    private final Set<UUID> managedGlowing = new HashSet<>();
    private final Set<Integer> glowIds = ConcurrentHashMap.newKeySet();
    private NamedTextColor defaultColor = NamedTextColor.WHITE;

    GlowTeams(BotNick plugin, PvPBotApi api) {
        this.plugin = plugin;
        this.api = api;
    }

    /** True if this entity id is a bot whose glow we manage (read from the network thread by GlowPackets). */
    boolean isGlowId(int entityId) {
        return glowIds.contains(entityId);
    }

    String debugTeamName(Player player) {
        if (player == null || Bukkit.getScoreboardManager() == null) return "<none>";
        Team team = player.getScoreboard().getEntryTeam(player.getName());
        if (team == null) team = Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(player.getName());
        return team == null ? "<none>" : team.getName();
    }

    void start() {
        reload();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        long interval = Math.max(5L, plugin.getConfig().getLong("glow-teams.refresh-ticks", 40L));
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, interval);
    }

    void reload() {
        teamColors.clear();
        defaultColor = parseColor(plugin.getConfig().getString("glow-teams.default-color", "WHITE"), NamedTextColor.WHITE);
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("glow-teams.team-colors");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                NamedTextColor parsed = parseColor(sec.getString(key), null);
                if (parsed != null) {
                    teamColors.put(key.trim().toLowerCase(Locale.ROOT), parsed);
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        managedGlowing.remove(id);
        glowIds.remove(player.getEntityId());
        botColorOverride.remove(id);
        removeFromGlowTeams(player.getName());
    }

    private void tick() {
        boolean enabled = plugin.getConfig().getBoolean("glow-teams.enabled", false);
        if (!enabled) {
            clearAll();
            return;
        }

        Map<UUID, String> factionByBot = new HashMap<>();
        if (api != null) {
            try {
                for (String faction : api.factionNames()) {
                    for (Object botObj : api.bots(faction)) {
                        UUID id = api.uuid(botObj);
                        if (id != null) {
                            factionByBot.put(id, faction.toLowerCase(Locale.ROOT));
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (Bukkit.getScoreboardManager() == null) return;

        boolean glowInvisible = plugin.getConfig().getBoolean("glow-teams.glow-invisible", false);
        Set<UUID> onlineIds = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isOnline()) continue;
            onlineIds.add(p.getUniqueId());
            if (!plugin.isBotEntity(p)) continue;

            UUID id = p.getUniqueId();
            boolean hideName = p.isInvisible()
                    && plugin.getConfig().getBoolean("invisible-spawns.hide-nametags", true);

            if (p.isInvisible() && !glowInvisible) {
                if (managedGlowing.remove(id)) p.setGlowing(false);
                glowIds.remove(p.getEntityId());
                if (hideName) applyInvisibleNameOnly(p);
                else removeFromGlowTeams(p.getName());
                continue;
            }

            NamedTextColor color = resolveColor(p, factionByBot.get(id));
            if (color == null) {
                if (managedGlowing.remove(id)) p.setGlowing(false);
                glowIds.remove(p.getEntityId());
                if (hideName) applyInvisibleNameOnly(p);
                else removeFromGlowTeams(p.getName());
                continue;
            }

            applyGlowToViewers(p, color);
            managedGlowing.add(id);
        }

        managedGlowing.removeIf(uuid -> !onlineIds.contains(uuid));
    }

    private NamedTextColor resolveColor(Player bot, String factionLower) {
        UUID id = bot.getUniqueId();
        if (plugin.isSwapped(id)) return null;
        if (botColorOverride.containsKey(id)) {
            return botColorOverride.get(id);
        }
        if (plugin.isSoulBot(id) && teamColors.containsKey("soulkeepers")) {
            return teamColors.get("soulkeepers");
        }
        if (plugin.voidBotIds().contains(id) && teamColors.containsKey("null")) {
            return teamColors.get("null");
        }
        if (factionLower != null) {
            if (factionColorOverride.containsKey(factionLower)) {
                return factionColorOverride.get(factionLower);
            }
            if (teamColors.containsKey(factionLower)) {
                return teamColors.get(factionLower);
            }
            for (Map.Entry<String, NamedTextColor> e : teamColors.entrySet()) {
                if (e.getKey().length() >= 3 && factionLower.contains(e.getKey())) {
                    return e.getValue();
                }
            }
        }
        String nickLower = plugin.currentNickOf(bot).toLowerCase(Locale.ROOT);
        String origLower = plugin.originalNameOf(bot).toLowerCase(Locale.ROOT);
        for (Map.Entry<String, NamedTextColor> e : teamColors.entrySet()) {
            String key = e.getKey();
            if (nickLower.contains(key) || origLower.contains(key)) {
                return e.getValue();
            }
        }
        return plugin.getConfig().getBoolean("glow-teams.glow-unmatched", false) ? defaultColor : null;
    }

    private static String colorName(NamedTextColor color) {
        String key = NamedTextColor.NAMES.key(color);
        return key != null ? key.toUpperCase(Locale.ROOT) : color.toString().toUpperCase(Locale.ROOT);
    }

    private static ChatColor toLegacyColor(NamedTextColor color) {
        String name = colorName(color);
        try {
            return ChatColor.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return ChatColor.WHITE;
        }
    }

    private Set<Scoreboard> collectScoreboards() {
        Set<Scoreboard> boards = Collections.newSetFromMap(new IdentityHashMap<>());
        if (Bukkit.getScoreboardManager() != null) {
            boards.add(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.isOnline() && viewer.getScoreboard() != null) {
                boards.add(viewer.getScoreboard());
            }
        }
        return boards;
    }

    private void applyInvisibleNameOnly(Player bot) {
        removeFromGlowTeams(bot.getName());
        Set<Scoreboard> boards = collectScoreboards();
        for (Scoreboard board : boards) {
            Team team = board.getTeam("bng_invis");
            if (team == null) {
                try {
                    team = board.registerNewTeam("bng_invis");
                } catch (IllegalArgumentException ignored) {
                    team = board.getTeam("bng_invis");
                }
            }
            if (team == null) continue;
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            Team current = board.getEntryTeam(bot.getName());
            if (current != null && current != team) {
                if (isManagedTeam(current)) current.removeEntry(bot.getName());
                else continue;
            }
            if (!team.hasEntry(bot.getName())) {
                try {
                    team.addEntry(bot.getName());
                } catch (IllegalStateException ignored) {
                }
            }
        }
    }

    /** Apply team membership on every scoreboard currently sent to a viewer. */
    private void applyGlowToViewers(Player bot, NamedTextColor color) {
        Set<Scoreboard> boards = collectScoreboards();
        boolean hideName = bot.isInvisible() && plugin.getConfig().getBoolean("invisible-spawns.hide-nametags", true);
        String colorKey = colorName(color).toLowerCase(Locale.ROOT);
        if (colorKey.length() > 9) colorKey = colorKey.substring(0, 9);
        String teamName = "bng_" + colorKey + (hideName ? "_i" : "");
        ChatColor legacy = toLegacyColor(color);

        for (Scoreboard board : boards) {
            Team team = board.getTeam(teamName);
            if (team == null) {
                try {
                    team = board.registerNewTeam(teamName);
                } catch (IllegalArgumentException alreadyExists) {
                    team = board.getTeam(teamName);
                }
            }
            if (team == null) continue;
            try {
                if (team.getColor() != legacy) team.setColor(legacy);
                team.setOption(Team.Option.NAME_TAG_VISIBILITY,
                        hideName ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS);
            } catch (Throwable ignored) {
            }

            String entry = bot.getName();
            Team current = board.getEntryTeam(entry);
            if (current != null && current != team) {
                if (isManagedTeam(current)) current.removeEntry(entry);
                else continue;
            }
            if (!team.hasEntry(entry)) {
                try {
                    team.addEntry(entry);
                } catch (IllegalStateException ignored) {
                }
            }
        }
        glowIds.add(bot.getEntityId());
        bot.setGlowing(true);
    }

    private static boolean isManagedTeam(Team team) {
        String name = team.getName();
        return name.startsWith("bng_") || name.startsWith("bn_glow_");
    }

    private void removeFromGlowTeams(String entry) {
        if (Bukkit.getScoreboardManager() == null) return;
        for (Scoreboard board : collectScoreboards()) {
            for (Team team : board.getTeams()) {
                if (isManagedTeam(team) && team.hasEntry(entry)) {
                    team.removeEntry(entry);
                }
            }
        }
    }

    void shutdown() {
        clearAll();
    }

    private void clearAll() {
        for (UUID id : new ArrayList<>(managedGlowing)) {
            if (managedGlowing.remove(id)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) p.setGlowing(false);
            }
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.isBotEntity(p)) removeFromGlowTeams(p.getName());
        }
        managedGlowing.clear();
        glowIds.clear();
    }

    boolean command(CommandSender sender, String[] args) {
        if (args.length == 0) {
            msg(sender, "&eUsage: &f/botglow <on|off|toggle|color <faction|bot> <color>|clear <faction|bot|all>|reload>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "on":
            case "enable": {
                plugin.getConfig().set("glow-teams.enabled", true);
                plugin.saveConfig();
                reload();
                tick();
                msg(sender, "&aGlow team colours enabled.");
                return true;
            }
            case "off":
            case "disable": {
                plugin.getConfig().set("glow-teams.enabled", false);
                plugin.saveConfig();
                clearAll();
                msg(sender, "&eGlow team colours disabled.");
                return true;
            }
            case "toggle": {
                boolean next = !plugin.getConfig().getBoolean("glow-teams.enabled", false);
                plugin.getConfig().set("glow-teams.enabled", next);
                plugin.saveConfig();
                if (next) {
                    reload();
                    tick();
                    msg(sender, "&aGlow team colours enabled.");
                } else {
                    clearAll();
                    msg(sender, "&eGlow team colours disabled.");
                }
                return true;
            }
            case "reload": {
                reload();
                tick();
                msg(sender, "&aReloaded glow team colours.");
                return true;
            }
            case "color":
            case "set": {
                if (args.length < 3) {
                    msg(sender, "&eUsage: &f/botglow color <faction|bot> <color>");
                    return true;
                }
                NamedTextColor color = parseColor(args[2], null);
                if (color == null) {
                    msg(sender, "&cUnknown color: &f" + args[2] + "&c. Examples: RED, BLUE, DARK_PURPLE, GOLD, GREEN, AQUA, WHITE");
                    return true;
                }
                String target = args[1];
                Player bot = findBot(target);
                if (bot != null) {
                    botColorOverride.put(bot.getUniqueId(), color);
                    tick();
                    msg(sender, "&aSet glow colour for bot &f" + plugin.currentNickOf(bot) + " &ato &f" + colorName(color) + "&a.");
                    return true;
                }
                String key = target.toLowerCase(Locale.ROOT);
                factionColorOverride.put(key, color);
                plugin.getConfig().set("glow-teams.team-colors." + key, colorName(color));
                plugin.saveConfig();
                reload();
                tick();
                msg(sender, "&aSet glow colour for team/faction &f" + target + " &ato &f" + colorName(color) + "&a.");
                return true;
            }
            case "clear": {
                if (args.length < 2) {
                    msg(sender, "&eUsage: &f/botglow clear <faction|bot|all>");
                    return true;
                }
                if (args[1].equalsIgnoreCase("all")) {
                    botColorOverride.clear();
                    factionColorOverride.clear();
                    ConfigurationSection sec = plugin.getConfig().getConfigurationSection("glow-teams.team-colors");
                    if (sec != null) {
                        for (String key : new ArrayList<>(sec.getKeys(false))) {
                            plugin.getConfig().set("glow-teams.team-colors." + key, null);
                        }
                    }
                    plugin.saveConfig();
                    reload();
                    clearAll();
                    msg(sender, "&aCleared all glow overrides.");
                    return true;
                }
                Player bot = findBot(args[1]);
                if (bot != null) {
                    botColorOverride.remove(bot.getUniqueId());
                    if (managedGlowing.remove(bot.getUniqueId())) bot.setGlowing(false);
                    glowIds.remove(bot.getEntityId());
                    removeFromGlowTeams(bot.getName());
                    msg(sender, "&aCleared glow override for &f" + plugin.currentNickOf(bot) + "&a.");
                    return true;
                }
                String factionKey = args[1].toLowerCase(Locale.ROOT);
                factionColorOverride.remove(factionKey);
                teamColors.remove(factionKey);
                plugin.getConfig().set("glow-teams.team-colors." + factionKey, null);
                plugin.saveConfig();
                reload();
                tick();
                msg(sender, "&aCleared glow colour for &f" + args[1] + "&a.");
                return true;
            }
            default:
                msg(sender, "&eUsage: &f/botglow <on|off|toggle|color <faction|bot> <color>|clear <faction|bot|all>|reload>");
                return true;
        }
    }

    List<String> complete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : new String[]{"on", "off", "toggle", "color", "clear", "reload"}) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("color") || sub.equals("set") || sub.equals("clear"))) {
            String p = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("clear") && "all".startsWith(p)) out.add("all");
            if (api != null) {
                try {
                    for (String f : api.factionNames()) {
                        if (f.toLowerCase(Locale.ROOT).startsWith(p)) out.add(f);
                    }
                } catch (Exception ignored) {
                }
            }
            for (String k : teamColors.keySet()) {
                if (k.startsWith(p) && !out.contains(k)) out.add(k);
            }
            for (Player b : Bukkit.getOnlinePlayers()) {
                if (plugin.isBotEntity(b)) {
                    String nick = plugin.currentNickOf(b);
                    if (nick.toLowerCase(Locale.ROOT).startsWith(p)) out.add(nick);
                }
            }
            return out;
        }
        if (args.length == 3 && (sub.equals("color") || sub.equals("set"))) {
            String p = args[2].toLowerCase(Locale.ROOT);
            for (NamedTextColor c : NamedTextColor.NAMES.values()) {
                String name = colorName(c);
                if (name.toLowerCase(Locale.ROOT).startsWith(p)) out.add(name);
            }
            return out;
        }
        return out;
    }

    private Player findBot(String query) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!plugin.isBotEntity(p)) continue;
            if (p.getName().equalsIgnoreCase(query)
                    || plugin.currentNickOf(p).equalsIgnoreCase(query)
                    || plugin.originalNameOf(p).equalsIgnoreCase(query)) {
                return p;
            }
        }
        return null;
    }

    private static NamedTextColor parseColor(String raw, NamedTextColor fallback) {
        if (raw == null || raw.trim().isEmpty()) return fallback;
        NamedTextColor c = COLOR_MAP.get(raw.trim().toLowerCase(Locale.ROOT));
        return c != null ? c : fallback;
    }

    private void msg(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
    }
}