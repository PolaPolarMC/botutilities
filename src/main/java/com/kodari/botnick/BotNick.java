package com.kodari.botnick;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TextReplacementConfig;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class BotNick extends JavaPlugin implements Listener {
    private final Map<UUID, Boolean> excludedCache = new HashMap<>();
    private final Map<UUID, String> originalNames = new HashMap<>();
    private final Map<UUID, String> nicks = new HashMap<>();
    private final Map<UUID, Integer> reapplied = new HashMap<>();
    private final Map<UUID, Skins.Skin> skinOf = new HashMap<>();
    private final Set<String> takenLower = new HashSet<>();
    private final Set<UUID> ignored = new HashSet<>();
    private final Set<UUID> nullRankBots = new HashSet<>();   // NEW: dedicated void/null bot set
    private final Set<UUID> swappedPlayers = new HashSet<>();
    private final Set<UUID> inventoryLocked = new HashSet<>();
    private final Map<org.bukkit.Chunk, Integer> chunkTicketRefs = new HashMap<>();
    private final List<Pattern> excludePatterns = new ArrayList<>();
    private static final String VOID_SKIN_HASH = "eaccb07f0536dd817c1525a3a3f97e428095c9b298460bc7a3a3e1b8b9fc71fa";
    private final List<String> metadataKeys = new ArrayList<>();
    private final List<Pattern> namePatterns = new ArrayList<>();
    private final Skins skins = new Skins(this);
    private final Map<UUID, String[]> soulSkins = new HashMap<>();

    private SettingsSaver settingsSaver;
    private BotBuffs buffs;
    private ElytraFlight flight;
    private BotCombat combat;
    private InvisBots invis;
    private FormationLock formationLock;
    private NaturalSpawns naturalSpawns;
    private LegionController legions;
    private GlowTeams glowTeams;
    private GlowPackets glowPackets;
    private NativePvPBots nativeBots;
    private BodySwapManager bodySwap;
    private VexBotFeatures vexFeatures;
    private TeamHide teamHide;
    private PvPBotApi detectApi;
    // NEW:
    private CustomContentStore customContent;
    private VoiceLinkBridge voiceLink;
    private SurroundPortal surroundPortal;
    private CannonCommands cannonCommands;
    private BotNickApi api;
    private LuckPermsHook luckPerms;

    private static final String[] COMMAND_NAMES = new String[]{
        "botnick", "botbuff", "botshield", "botstrength", "botcome", "botheal", "botfly", "botform", "ghastform",
        "boatform", "botpoint", "botnatural", "agylkit", "botlegion", "botglow", "bodyswap", "nbot", "teamhide",
        "voicelink", "nullkit", "botrank", "botspawntype", "botspawnarea", "botsurround", "botportalrod",
        "botbuild", "arrowcannon", "pearlcannon"
    };

    private void guard(String name, Runnable start) {
        try {
            start.run();
        } catch (Throwable t) {
            getLogger().log(java.util.logging.Level.SEVERE, "Feature '" + name + "' failed to start and is off: " + t, t);
        }
    }

    public void onEnable() {
        saveDefaultConfig();
        guard("config reload", this::reload);
        detectApi = PvPBotApi.connect(this, "bot detection");

        // Commands first: they must exist even if a feature below fails.
        for (String cmdName : COMMAND_NAMES) {
            PluginCommand pc = getCommand(cmdName);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }

        getServer().getPluginManager().registerEvents(this, this);

        // Public API — must exist for other plugins even if all features are off
        guard("public api", () -> {
            api = new BotNickApi(this);
            getServer().getServicesManager().register(BotNickApi.class, api, this, ServicePriority.Normal);
        });

        // Custom content store (needed for /botrank, /botspawntype, /botspawnarea)
        guard("custom content", () -> customContent = new CustomContentStore(this));

        // LuckPerms integration
        guard("luckperms hook", () -> luckPerms = new LuckPermsHook(this));

        guard("settings saver", () -> {
            if (getConfig().getBoolean("settings-saver.enabled", true)) {
                settingsSaver = new SettingsSaver(this);
                settingsSaver.start();
            }
        });
        guard("bot silence", () -> getServer().getPluginManager().registerEvents(new BotSilence(this), this));
        guard("invisible and soul bots", () -> {
            if (getConfig().getBoolean("invisible-spawns.enabled", true)) {
                invis = new InvisBots(this);
                invis.start();
            }
        });
        guard("team fire", () -> {
            if (getConfig().getBoolean("team-fire.enabled", true)) {
                getServer().getPluginManager().registerEvents(
                        new TeamFire(this, PvPBotApi.connect(this, "teammate attacks")), this);
            }
        });
        guard("vexbot features", () -> {
            if (getConfig().getBoolean("vexbot.enabled", true)) {
                vexFeatures = new VexBotFeatures(this);
                vexFeatures.start();
            }
        });
        guard("bot combat", () -> {
            if (getConfig().getBoolean("bot-combat.enabled", true)) {
                combat = new BotCombat(this, PvPBotApi.connect(this, "bot faction kits"));
                combat.start();
            }
        });
        guard("hardcore", () -> {
            if (getConfig().getBoolean("hardcore.enabled", true)) {
                getServer().getPluginManager().registerEvents(new HardcoreBots(this), this);
            }
        });
        guard("bot chat", () -> {
            if (getConfig().getBoolean("bot-chat.enabled", true)) {
                getServer().getPluginManager().registerEvents(new BotChat(this), this);
            }
        });
        guard("bot buffs and elytra", () -> {
            if (getConfig().getBoolean("bot-buffs.enabled", true)) {
                buffs = new BotBuffs(this, PvPBotApi.connect(this, "faction targets for /botshield and /botstrength"));
                buffs.start();
                if (getConfig().getBoolean("elytra-formation.enabled", true)) {
                    flight = new ElytraFlight(this, PvPBotApi.connect(this, "elytra formations"), buffs::resolve);
                    flight.start();
                }
            }
        });
        guard("engage nearby", () -> {
            if (getConfig().getBoolean("engage-nearby.enabled", true)) {
                new EngageNearby(this).start();
            }
        });
        guard("formations", () -> {
            if (getConfig().getBoolean("formation-lock.enabled", true)) {
                formationLock = new FormationLock(this);
                formationLock.start();
            }
        });
        guard("dimension fix", () -> {
            if (getConfig().getBoolean("dimension-fix.enabled", true)) {
                DimensionFix fix = new DimensionFix(this);
                getServer().getPluginManager().registerEvents(fix, this);
                fix.start();
            }
        });
        guard("natural spawns", () -> {
            naturalSpawns = new NaturalSpawns(this, invis);
            naturalSpawns.start();
        });
        guard("legions", () -> {
            legions = new LegionController(this);
            legions.start();
        });
        guard("native bots", () -> {
            if (getConfig().getBoolean("native-bots.enabled", true)) {
                nativeBots = new NativePvPBots(this);
                nativeBots.start();
            }
        });
        guard("body swap", () -> {
            if (getConfig().getBoolean("body-swap.enabled", true)) {
                bodySwap = new BodySwapManager(this, nativeBots);
                bodySwap.start();
            }
        });
        guard("team glow", () -> {
            glowTeams = new GlowTeams(this, PvPBotApi.connect(this, "glow team colours"));
            glowTeams.start();
            if (getServer().getPluginManager().isPluginEnabled("ProtocolLib")
                    && getConfig().getBoolean("glow-teams.use-protocollib", true)) {
                try {
                    glowPackets = new GlowPackets(this, glowTeams);
                    glowPackets.register();
                    getLogger().info("Team glow: ProtocolLib hook active.");
                } catch (Throwable t) {
                    getLogger().warning("Team glow: ProtocolLib hook failed (" + t + "); using plain glow only.");
                }
            }
        });
        // TeamHide: FIX — .start() must be called to register event handlers
        guard("team hide", () -> {
            teamHide = new TeamHide(this, PvPBotApi.connect(this, "TeamHide hidden approach and coordinated attack"));
            teamHide.start();
        });
        // VoiceLink — NEW
        guard("voice link", () -> {
            voiceLink = new VoiceLinkBridge(this, PvPBotApi.connect(this, "voice link bridge"));
            voiceLink.start();
        });
        // Surround/Portal — NEW
        guard("surround portal", () ->
                surroundPortal = new SurroundPortal(this, PvPBotApi.connect(this, "surround portal")));
        // Cannon commands (/botbuild, /arrowcannon, /pearlcannon) — NEW
        guard("cannon commands", () -> {
            cannonCommands = new CannonCommands(this, nativeBots);
            cannonCommands.start();
        });

        getServer().getScheduler().runTaskTimer(this, this::sweep, 40L, 40L);
    }

    public void onDisable() {
        if (bodySwap != null) bodySwap.shutdown();
        if (flight != null) flight.shutdown();
        if (cannonCommands != null) cannonCommands.shutdown();
        if (surroundPortal != null) surroundPortal.shutdown();
        if (voiceLink != null) voiceLink.shutdown();
        if (nativeBots != null) nativeBots.clearAll();
        if (teamHide != null) teamHide.shutdown();
        if (glowPackets != null) glowPackets.unregister();
        if (glowTeams != null) glowTeams.shutdown();
        if (formationLock != null) formationLock.shutdown();
        if (settingsSaver != null) settingsSaver.saveIfChanged();
        skins.saveCache();
    }

    // ------------------------------------------------------------------ config

    private void reload() {
        reloadConfig();
        metadataKeys.clear();
        metadataKeys.addAll(getConfig().getStringList("detect.metadata-keys"));
        if (metadataKeys.isEmpty()) metadataKeys.add("NPC");
        excludedCache.clear();
        ignored.clear();
        excludePatterns.clear();
        for (String s : getConfig().getStringList("exclude.name-regexes")) {
            try { excludePatterns.add(Pattern.compile(s)); }
            catch (Exception e) { getLogger().warning("Invalid regex in exclude.name-regexes: " + s); }
        }
        namePatterns.clear();
        for (String s : getConfig().getStringList("detect.name-regexes")) {
            try { namePatterns.add(Pattern.compile(s)); }
            catch (Exception e) { getLogger().warning("Invalid regex in detect.name-regexes: " + s); }
        }
        skins.load(getConfig().getStringList("skin.sources"));
    }

    // ------------------------------------------------------------------ detection

    private boolean shouldSkip(Player player) {
        UUID id = player.getUniqueId();
        if (ignored.contains(id)) return true;
        if (nicks.containsKey(id)) return false;
        if (isExcluded(player)) { ignored.add(id); return true; }
        return false;
    }

    private boolean isExcluded(Player player) {
        UUID id = player.getUniqueId();
        Boolean cached = excludedCache.get(id);
        if (cached != null) return cached;
        boolean result = false;
        if (getConfig().getBoolean("exclude.void-bots", true) && hasVoidSkin(player)) {
            result = true;
        } else {
            for (String key : getConfig().getStringList("exclude.metadata-keys")) {
                if (player.hasMetadata(key)) { result = true; break; }
            }
            if (!result) {
                String original = originalNames.getOrDefault(id, player.getName());
                for (Pattern p : excludePatterns) {
                    if (p.matcher(original).matches()) { result = true; break; }
                }
            }
        }
        excludedCache.put(id, result);
        return result;
    }

    private boolean hasVoidSkin(Player player) {
        for (ProfileProperty prop : player.getPlayerProfile().getProperties()) {
            if (!"textures".equals(prop.getName())) continue;
            try {
                String json = new String(Base64.getDecoder().decode(prop.getValue()), StandardCharsets.UTF_8);
                if (json.contains(VOID_SKIN_HASH)) return true;
            } catch (IllegalArgumentException ignoredBad) {}
        }
        return false;
    }

    boolean matchesBot(Player bot, String name) {
        UUID id = bot.getUniqueId();
        return name.equalsIgnoreCase(bot.getName())
                || name.equalsIgnoreCase(originalNames.getOrDefault(id, bot.getName()))
                || name.equalsIgnoreCase(nicks.getOrDefault(id, bot.getName()));
    }

    boolean flightActive(UUID id) { return flight != null && flight.isFlying(id); }

    /** FIX: dedicated set of void/null-ranked bots, not the ignored-players set. */
    Set<UUID> voidBotIds() { return nullRankBots; }

    /** FIX: also consult InvisBots before applySoulBot has run. */
    boolean isSoulBot(UUID id) {
        if (id == null) return false;
        return soulSkins.containsKey(id) || (invis != null && invis.isSoul(id));
    }

    /** Called by InvisBots when a void/null rank is assigned. */
    void markNullRank(UUID id, boolean on) {
        if (id == null) return;
        if (on) nullRankBots.add(id); else nullRankBots.remove(id);
    }

    Skins skinPool() { return skins; }

    void skinPoolUpdated() {
        applyLoadedSkins();
        if (invis != null) invis.refreshAgylSkins();
    }

    private void applyLoadedSkins() {
        if (!getConfig().getBoolean("skin.enabled", true)) return;
        getServer().getScheduler().runTask(this, () -> {
            Set<String> blocked = new HashSet<>(takenLower);
            for (Player online : Bukkit.getOnlinePlayers()) {
                blocked.add(online.getName().toLowerCase(Locale.ROOT));
                String current = currentNickOf(online);
                if (current != null) blocked.add(current.toLowerCase(Locale.ROOT));
            }
            for (Player bot : Bukkit.getOnlinePlayers()) {
                if (!isBot(bot)) continue;
                UUID id = bot.getUniqueId();
                if (ignored.contains(id) || skinOf.containsKey(id)) continue;
                String oldNick = nicks.get(id);
                Set<String> available = new HashSet<>(blocked);
                if (oldNick != null) available.remove(oldNick.toLowerCase(Locale.ROOT));
                Skins.Skin skin = getConfig().getBoolean("nick.from-skin", false)
                        ? skins.randomUnused(available) : skins.random();
                if (skin == null) skin = skins.random();
                if (skin == null) continue;

                if (getConfig().getBoolean("nick.enabled", true)
                        && getConfig().getBoolean("nick.from-skin", false)) {
                    String skinNick = skin.displayName();
                    if (skinNick != null && skinNick.matches("[A-Za-z0-9_]{4,16}")
                            && !available.contains(skinNick.toLowerCase(Locale.ROOT))) {
                        if (oldNick != null) takenLower.remove(oldNick.toLowerCase(Locale.ROOT));
                        nicks.put(id, skinNick);
                        takenLower.add(skinNick.toLowerCase(Locale.ROOT));
                        Component c = Component.text(skinNick);
                        bot.displayName(c);
                        bot.playerListName(c);
                        reassertNames(bot, skinNick);
                        if (oldNick != null) blocked.remove(oldNick.toLowerCase(Locale.ROOT));
                        blocked.add(skinNick.toLowerCase(Locale.ROOT));
                    }
                }
                skinOf.put(id, skin);
                PlayerProfile profile = bot.getPlayerProfile();
                String finalNick = nicks.get(id);
                if (finalNick != null) profile.setName(finalNick);
                profile.removeProperty("textures");
                profile.setProperty(new ProfileProperty("textures", skin.value, skin.signature));
                bot.setPlayerProfile(profile);
                refreshForViewers(bot);
                if (skin.displayName() != null) blocked.add(skin.displayName().toLowerCase(Locale.ROOT));
            }
        });
    }

    Component renameBots(Component message) {
        if (message == null) return null;
        Map<String, String> renames = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isBot(p)) continue;
            String nick = nicks.get(p.getUniqueId());
            String orig = originalNames.get(p.getUniqueId());
            if (nick == null || orig == null || nick.equals(orig)) continue;
            renames.put(orig, nick);
        }
        if (renames.isEmpty()) return message;
        StringBuilder pattern = new StringBuilder("(?<![A-Za-z0-9_])(");
        boolean first = true;
        for (String orig : renames.keySet()) {
            if (!first) pattern.append('|');
            first = false;
            pattern.append(Pattern.quote(orig));
        }
        pattern.append(")(?![A-Za-z0-9_])");
        return message.replaceText(TextReplacementConfig.builder()
                .match(Pattern.compile(pattern.toString()))
                .replacement((match, builder) ->
                        Component.text(renames.getOrDefault(match.group(1), match.group(1))))
                .build());
    }

    static Component replaceName(Component message, String from, String to) {
        return message.replaceText(TextReplacementConfig.builder()
                .match(Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(from) + "(?![A-Za-z0-9_])"))
                .replacement(to).build());
    }

    void reassertNames(Player bot, String nick) {
        TextComponent name = Component.text(nick);
        for (long delay : new long[]{4L, 20L, 60L}) {
            getServer().getScheduler().runTaskLater(this, () -> {
                if (!bot.isOnline()) return;
                bot.displayName(name);
                bot.playerListName(name);
            }, delay);
        }
    }

    String originalNameOf(Player bot) { return originalNames.getOrDefault(bot.getUniqueId(), bot.getName()); }
    String currentNickOf(Player bot) { return nicks.getOrDefault(bot.getUniqueId(), bot.getName()); }

    void applySoulBot(Player bot, String nick, String skinValue, String skinSignature) {
        if (bot == null || !bot.isOnline()) return;
        UUID id = bot.getUniqueId();
        originalNames.putIfAbsent(id, bot.getName());
        ignored.add(id);
        nullRankBots.remove(id);
        skinOf.remove(id);
        String oldNick = nicks.get(id);
        if (oldNick != null) takenLower.remove(oldNick.toLowerCase(Locale.ROOT));
        String chosen = (nick != null && !nick.isEmpty()) ? nick : bot.getName();
        takenLower.add(chosen.toLowerCase(Locale.ROOT));
        nicks.put(id, chosen);
        PlayerProfile profile = bot.getPlayerProfile();
        profile.setName(chosen);
        profile.removeProperty("textures");
        profile.setProperty(new ProfileProperty("textures", skinValue, skinSignature));
        bot.setPlayerProfile(profile);
        Component c = Component.text(chosen);
        bot.displayName(c);
        bot.playerListName(c);
        refreshForViewers(bot);
        reassertNames(bot, chosen);
        soulSkins.put(id, new String[]{skinValue, skinSignature});
    }

    void setCustomNickAndSkin(Player target, String nick, ProfileProperty skin) {
        if (target == null || !target.isOnline()) return;
        UUID id = target.getUniqueId();
        originalNames.putIfAbsent(id, target.getName());
        String oldNick = nicks.get(id);
        if (oldNick != null) takenLower.remove(oldNick.toLowerCase(Locale.ROOT));
        if (nick != null && !nick.isEmpty()) {
            nicks.put(id, nick);
            takenLower.add(nick.toLowerCase(Locale.ROOT));
            Component c = Component.text(nick);
            target.displayName(c);
            target.playerListName(c);
        }
        PlayerProfile profile = target.getPlayerProfile();
        if (nick != null && !nick.isEmpty()) profile.setName(nick);
        if (skin != null) {
            profile.removeProperty("textures");
            profile.setProperty(new ProfileProperty("textures", skin.getValue(), skin.getSignature()));
        }
        target.setPlayerProfile(profile);
        refreshForViewers(target);
    }

    boolean isBotEntity(Entity e) { return e instanceof Player && isBot((Player) e); }

    private boolean isBot(Player player) {
        if (player == null) return false;
        UUID id = player.getUniqueId();
        if (isSwapped(id)) return false;
        if (nicks.containsKey(id) || originalNames.containsKey(id) || ignored.contains(id)) return true;

        for (String key : metadataKeys) {
            if (player.hasMetadata(key)) return true;
        }
        String original = originalNames.getOrDefault(id, player.getName());
        for (Pattern p : namePatterns) {
            if (p.matcher(original).matches()) return true;
        }
        if (detectApi != null && detectApi.knowsBot(id)) return true;
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        excludedCache.remove(player.getUniqueId());
        if (voiceLink != null) voiceLink.onPlayerJoin(player);

        for (long delay : new long[]{1L, 6L, 20L, 40L}) {
            getServer().getScheduler().runTaskLater(this, () -> {
                if (!player.isOnline()) return;
                if (isBot(player)) {
                    originalNames.putIfAbsent(player.getUniqueId(), player.getName());
                    if (!shouldSkip(player)) apply(player, false);
                } else if (delay == 6L && getConfig().getBoolean("skin.harvest-online-players", false)) {
                    harvest(player);
                }
            }, delay);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        excludedCache.remove(id);
        String nick = nicks.remove(id);
        if (nick != null) takenLower.remove(nick.toLowerCase(Locale.ROOT));
        originalNames.remove(id);
        ignored.remove(id);
        nullRankBots.remove(id);
        reapplied.remove(id);
        skinOf.remove(id);
        soulSkins.remove(id);
        inventoryLocked.remove(id);
    }

    private void sweep() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isBot(player)) continue;
            originalNames.putIfAbsent(player.getUniqueId(), player.getName());
            if (shouldSkip(player)) continue;
            UUID id = player.getUniqueId();
            String nick = nicks.get(id);
            boolean skinMissing = false;
            Skins.Skin expectedSkin = skinOf.get(id);
            if (getConfig().getBoolean("skin.enabled", true) && expectedSkin != null) {
                skinMissing = true;
                for (ProfileProperty prop : player.getPlayerProfile().getProperties()) {
                    if ("textures".equals(prop.getName()) && expectedSkin.value.equals(prop.getValue())) {
                        skinMissing = false;
                        break;
                    }
                }
            }
            if (nick == null || skinMissing) {
                apply(player, false);
            } else if (getConfig().getBoolean("nick.enabled", true)
                    && !nick.equals(player.getName())
                    && reapplied.merge(id, 1, Integer::sum) <= 3) {
                apply(player, false);
            }
            if (luckPerms != null && luckPerms.isAvailable()) {
                luckPerms.assignForBot(player);
            }
        }
    }

    private void harvest(Player player) {
        PlayerProfile profile = player.getPlayerProfile();
        for (ProfileProperty prop : profile.getProperties()) {
            if ("textures".equals(prop.getName()) && prop.isSigned()) {
                if (skins.add(player.getName().toLowerCase(Locale.ROOT), prop.getValue(), prop.getSignature())) {
                    skins.saveCache();
                }
                return;
            }
        }
    }

    private void apply(Player bot, boolean reroll) {
        UUID id = bot.getUniqueId();
        if (isSwapped(id) || ignored.contains(id) || isSoulBot(id)) return;
        if (invis != null && invis.isPendingWindowJoin(id)) return;

        String existingNick = nicks.get(id);
        Skins.Skin existingSkin = skinOf.get(id);
        if (!reroll && existingNick != null && existingSkin != null) {
            PlayerProfile p = bot.getPlayerProfile();
            boolean nickOk = existingNick.equals(p.getName());
            boolean skinOk = false;
            if (nickOk) {
                for (ProfileProperty prop : p.getProperties()) {
                    if ("textures".equals(prop.getName()) && existingSkin.value.equals(prop.getValue())) {
                        skinOk = true;
                        break;
                    }
                }
            }
            if (nickOk && skinOk) return;
        }

        originalNames.putIfAbsent(id, bot.getName());
        boolean nickOn = getConfig().getBoolean("nick.enabled", true);
        boolean skinOn = getConfig().getBoolean("skin.enabled", true);
        String oldNick = nicks.get(id);
        Skins.Skin skin = skinOf.get(id);
        String nick;

        if (reroll || oldNick == null) {
            if (oldNick != null) takenLower.remove(oldNick.toLowerCase(Locale.ROOT));
            Set<String> blocked = new HashSet<>(takenLower);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!online.getUniqueId().equals(id)) blocked.add(online.getName().toLowerCase(Locale.ROOT));
            }
            boolean fromSkin = nickOn && getConfig().getBoolean("nick.from-skin", false);
            skin = null;
            if (skinOn) {
                skin = fromSkin ? skins.randomUnused(blocked) : skins.random();
                if (skin == null) skin = skins.random();
            }
            if (nickOn) {
                String fromSkinName = fromSkin && skin != null ? skin.displayName() : null;
                nick = fromSkinName != null && !blocked.contains(fromSkinName.toLowerCase(Locale.ROOT))
                        && fromSkinName.matches("[A-Za-z0-9_]{4,16}")
                        ? fromSkinName
                        : NameGen.random(getConfig().getInt("nick.min-length", 5),
                                getConfig().getInt("nick.max-length", 16), blocked);
                takenLower.add(nick.toLowerCase(Locale.ROOT));
                nicks.put(id, nick);
            } else {
                nick = bot.getName();
                if (oldNick == null) nicks.put(id, nick);
            }
            if (skin != null) skinOf.put(id, skin);
        } else {
            nick = oldNick;
        }

        if (skinOn && skin == null) {
            skin = skins.random();
            if (skin != null) skinOf.put(id, skin);
        }

        PlayerProfile profile = bot.getPlayerProfile();
        if (nick != null) profile.setName(nick);
        if (skin != null) {
            profile.removeProperty("textures");
            profile.setProperty(new ProfileProperty("textures", skin.value, skin.signature));
        }
        bot.setPlayerProfile(profile);
        reapplied.put(id, 0);

        if (invis != null) invis.refresh(bot);
        if (nick != null) {
            Component c = Component.text(nick);
            bot.displayName(c);
            bot.playerListName(c);
            reassertNames(bot, nick);
        }
        refreshForViewers(bot);
    }

    private void refreshForViewers(Player bot) {
        if (bot == null || !bot.isOnline()) return;
        List<Player> viewers = new ArrayList<>();
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.getUniqueId().equals(bot.getUniqueId()) && !isBot(viewer)) {
                viewers.add(viewer);
            }
        }
        for (Player v : viewers) v.hidePlayer(this, bot);
        getServer().getScheduler().runTaskLater(this, () -> {
            if (!bot.isOnline()) return;
            for (Player v : viewers) if (v.isOnline()) v.showPlayer(this, bot);
            if (invis != null) invis.refreshVisibility(bot);
        }, 2L);
    }

    // =====================================================================
    // COMMAND DISPATCH
    // =====================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        // --- FIX: previously-unhandled commands ---
        if (cmd.equals("botbuild") || cmd.equals("arrowcannon") || cmd.equals("pearlcannon")) {
            if (cannonCommands == null) { msg(sender, "&cCannon commands failed to initialize."); return true; }
            return cannonCommands.onCommand(sender, command, label, args);
        }
        if (cmd.equals("botsurround")) {
            if (surroundPortal == null) { msg(sender, "&cSurround portal failed to initialize."); return true; }
            return surroundPortal.command(sender, args);
        }
        if (cmd.equals("botportalrod")) {
            if (args.length != 1) { msg(sender, "&eUsage: /botportalrod <target-player>"); return true; }
            if (surroundPortal == null) { msg(sender, "&cSurround portal failed to initialize."); return true; }
            return surroundPortal.giveRod(sender, args[0]);
        }
        if (cmd.equals("voicelink")) {
            if (voiceLink == null) { msg(sender, "&cVoiceLink failed to initialize."); return true; }
            return voiceLink.command(sender, args);
        }
        if (cmd.equals("nullkit")) {
            if (invis == null) { msg(sender, "&cInvisBots unavailable."); return true; }
            return invis.nullKitCommand(sender, args);
        }
        if (cmd.equals("botrank")) {
            if (customContent == null) { msg(sender, "&cCustom content unavailable."); return true; }
            return customContent.commandRank(sender, args, invis);
        }
        if (cmd.equals("botspawntype")) {
            if (customContent == null) { msg(sender, "&cCustom content unavailable."); return true; }
            return customContent.commandSpawnType(sender, args);
        }
        if (cmd.equals("botspawnarea")) {
            // NOTE: file-based spawn-area commands are managed by CustomContentStore.
            // If you don't have NaturalSpawns.fileAreaCommand(), this will report unavailable.
            if (naturalSpawns == null) { msg(sender, "&cNatural spawns failed to initialize."); return true; }
            return naturalSpawns.fileAreaCommand(sender, args);
        }

        // --- existing chain ---
        if (cmd.equals("teamhide")) {
            if (teamHide == null) { msg(sender, "&cTeamHide failed to initialize."); return true; }
            return teamHide.command(sender, args);
        }
        if (cmd.equals("ghastform") || cmd.equals("boatform")) {
            PluginCommand botform = getCommand("botform");
            if (botform == null) { msg(sender, "&c/botform is not registered."); return true; }
            String style = cmd.equals("ghastform") ? "ghast" : "boat";
            String[] rest = args;
            if (args.length > 0 && args[0].equalsIgnoreCase("off")) {
                style = "default";
                rest = Arrays.copyOfRange(args, 1, args.length);
            }
            String[] forward = new String[rest.length + 1];
            forward[0] = style;
            System.arraycopy(rest, 0, forward, 1, rest.length);
            return onCommand(sender, botform, "botform", forward);
        }
        if (cmd.equals("agylkit")) {
            if (invis == null) { msg(sender, "&cSoulkeepers / invisible spawns are turned off."); return true; }
            return invis.agylCommand(sender, args);
        }
        if (cmd.equals("bodyswap")) {
            if (bodySwap == null) { msg(sender, "&cBody swap is turned off."); return true; }
            return bodySwap.command(sender, args);
        }
        if (cmd.equals("nbot")) {
            if (nativeBots == null) { msg(sender, "&cNative bots are turned off."); return true; }
            return nativeBots.command(sender, args);
        }
        if (cmd.equals("botglow")) {
            if (glowTeams == null) { msg(sender, "&cGlow team colours failed to initialize."); return true; }
            return glowTeams.command(sender, args);
        }
        if (cmd.equals("botlegion")) {
            if (legions == null) { msg(sender, "&cLegions failed to initialize."); return true; }
            return legions.command(sender, args);
        }
        if (cmd.equals("botnatural") || cmd.equals("naturalspawns") || cmd.equals("natural-spawns")) {
            if (naturalSpawns == null) { msg(sender, "&cNatural spawns failed to initialize."); return true; }
            return naturalSpawns.command(sender, args);
        }
        if (cmd.equals("botpoint")) {
            if (formationLock == null) { msg(sender, "&cFormation lock is turned off."); return true; }
            if (args.length == 0) {
                msg(sender, "&eUsage: /botpoint <owner|leader|forward|north|south|east|west|<player>|<yaw>|reset> [all|faction]");
                return true;
            }
            String dir = args[0].toLowerCase(Locale.ROOT);
            boolean valid = dir.equals("owner") || dir.equals("leader") || dir.equals("forward")
                    || dir.equals("north") || dir.equals("south") || dir.equals("east")
                    || dir.equals("west") || dir.equals("reset") || dir.equals("default");
            if (!valid) {
                try { float v = Float.parseFloat(dir); if (Float.isFinite(v)) valid = true; }
                catch (NumberFormatException ignored) {}
            }
            if (!valid) {
                Player p = Bukkit.getPlayerExact(args[0]);
                if (p != null && p.isOnline()) { dir = p.getName(); valid = true; }
            }
            if (!valid) {
                msg(sender, "&eUsage: /botpoint <owner|leader|forward|north|south|east|west|<player>|<yaw>|reset> [all|faction]");
                return true;
            }
            String target = args.length > 1 ? args[1] : "all";
            String applied = formationLock.setPointDirection(dir, target);
            msg(sender, "&aFormation point direction for &f" + target + "&a set to &f" + applied + "&a.");
            return true;
        }
        if (cmd.equals("botform")) {
            if (formationLock == null) { msg(sender, "&cFormation lock is turned off."); return true; }
            if (args.length == 0 || !FormationLock.STYLES.contains(args[0].toLowerCase(Locale.ROOT))) {
                msg(sender, "&eUsage: /botform <default|column|line|wedge|box|flank|diamond|phalanx|arrow|circle|echelon|boat|ghast|reset> [all|faction]");
                return true;
            }
            String style = args[0].toLowerCase(Locale.ROOT);
            String target = args.length > 1 ? args[1] : "all";
            String applied = formationLock.setFormationStyle(style, target);
            msg(sender, "&aFormation style for &f" + target + "&a set to &f" + applied + "&a.");
            return true;
        }
        if (cmd.equals("botfly")) {
            if (flight == null) { msg(sender, "&cElytra formations are turned off."); return true; }
            return flight.command(sender, args);
        }
        if (cmd.equals("botbuff")) {
            if (buffs == null) { msg(sender, "&cBot buffs are turned off."); return true; }
            if (args.length == 0) {
                msg(sender, "&eUsage: /botbuff <heal|strength|shield|passive|come> [on|off|target]");
                return true;
            }
            String[] rest = Arrays.copyOfRange(args, 1, args.length);
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "heal": return buffs.heal(sender, rest);
                case "strength": return buffs.strength(sender, rest);
                case "shield": return buffs.shield(sender, rest);
                case "passive": {
                    String[] s = new String[rest.length + 1];
                    s[0] = "passive";
                    System.arraycopy(rest, 0, s, 1, rest.length);
                    return buffs.shield(sender, s);
                }
                case "come": return buffs.come(sender, rest);
                default:
                    msg(sender, "&eUsage: /botbuff <heal|strength|shield|passive|come> [on|off|target]");
                    return true;
            }
        }
        if (cmd.equals("botshield") || cmd.equals("botstrength") || cmd.equals("botcome") || cmd.equals("botheal")) {
            if (buffs == null) { msg(sender, "&cBot buffs are turned off."); return true; }
            switch (cmd) {
                case "botshield": return buffs.shield(sender, args);
                case "botstrength": return buffs.strength(sender, args);
                case "botcome": return buffs.come(sender, args);
                default: return buffs.heal(sender, args);
            }
        }
        // --- /botnick itself ---
        if (args.length == 0) {
            msg(sender, "&eUsage: /botnick <reroll [bot]|list|reload|debug>");
            msg(sender, "&7Other cmds: /botrank, /botspawntype, /pearlcannon, /botbuild, /botnatural, /agylkit, /teamhide");
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload": {
                reload();
                if (combat != null) combat.loadKits();
                if (naturalSpawns != null) naturalSpawns.reload();
                if (glowTeams != null) glowTeams.reload();
                msg(sender, "&aReloaded. Skin pool: &f" + skins.size() + "&a.");
                return true;
            }
            case "list": {
                int count = 0;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!isBot(p)) continue;
                    count++;
                    msg(sender, "&7" + originalNames.getOrDefault(p.getUniqueId(), p.getName())
                            + " &8-> &f" + (ignored.contains(p.getUniqueId())
                            ? "(void/null bot, left alone)"
                            : nicks.getOrDefault(p.getUniqueId(), p.getName())));
                }
                msg(sender, "&e" + count + " bots. Skin pool: &f" + skins.size());
                return true;
            }
            case "reroll": {
                int count = 0;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!isBot(p) || ignored.contains(p.getUniqueId())) continue;
                    if (args.length > 1) {
                        String orig = originalNames.getOrDefault(p.getUniqueId(), p.getName());
                        String nick = nicks.getOrDefault(p.getUniqueId(), p.getName());
                        if (!args[1].equalsIgnoreCase(orig) && !args[1].equalsIgnoreCase(nick)) continue;
                    }
                    apply(p, true);
                    count++;
                }
                msg(sender, "&aRerolled &f" + count + "&a bot(s).");
                return true;
            }
            case "debug": {
                msg(sender, "&aBotNick v" + getDescription().getVersion()
                        + " &7| skins=" + skins.size()
                        + " invis=" + (invis != null)
                        + " buffs=" + (buffs != null)
                        + " legions=" + (legions != null)
                        + " native=" + (nativeBots != null)
                        + " luckperms=" + (luckPerms != null && luckPerms.isAvailable())
                        + " api=" + (api != null));
                return true;
            }
            default:
                msg(sender, "&eUsage: /botnick <reroll [bot]|list|reload|debug>");
                return true;
        }
    }

    // =====================================================================
    // TAB COMPLETION
    // =====================================================================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        // NEW: delegate to the missing handlers
        if (cmd.equals("botrank")) return customContent == null ? List.of() : customContent.completeRank(args);
        if (cmd.equals("botspawntype")) return customContent == null ? List.of() : customContent.completeSpawnType(args);
        if (cmd.equals("voicelink")) return voiceLink == null ? List.of() : voiceLink.complete(args);
        if (cmd.equals("botbuild") || cmd.equals("arrowcannon") || cmd.equals("pearlcannon")) {
            if (cannonCommands == null) return List.of();
            return List.of(); // cannon commands provide their own hints via usage
        }
        if (cmd.equals("botportalrod") && args.length == 1) {
            List<String> out = new ArrayList<>();
            String p = args[0].toLowerCase(Locale.ROOT);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase(Locale.ROOT).startsWith(p)) out.add(online.getName());
            }
            return out;
        }
        if (cmd.equals("botsurround") && args.length == 1) {
            List<String> out = new ArrayList<>();
            String p = args[0].toLowerCase(Locale.ROOT);
            for (String s : new String[]{"status", "attack", "stop", "cancel"}) {
                if (s.startsWith(p)) out.add(s);
            }
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase(Locale.ROOT).startsWith(p)) out.add(online.getName());
            }
            return out;
        }

        // --- existing ---
        if (cmd.equals("teamhide")) {
            if (teamHide == null) return List.of();
            return teamHide.complete(args);
        }
        if (cmd.equals("agylkit")) return invis == null ? List.of() : invis.completeAgyl(args);
        if (cmd.equals("botbuff") && buffs != null) {
            if (args.length == 1) {
                List<String> out = new ArrayList<>();
                for (String o : new String[]{"heal", "strength", "shield", "passive", "come"}) {
                    if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
                }
                return out;
            }
            String sub = args[0].toLowerCase(Locale.ROOT);
            String targetCmd = switch (sub) {
                case "heal" -> "botheal";
                case "strength" -> "botstrength";
                case "shield", "passive" -> "botshield";
                case "come" -> "botcome";
                default -> "";
            };
            if (!targetCmd.isEmpty()) {
                String[] shifted = Arrays.copyOfRange(args, 1, args.length);
                if (sub.equals("passive")) {
                    String[] s = new String[shifted.length + 1];
                    s[0] = "passive";
                    System.arraycopy(shifted, 0, s, 1, shifted.length);
                    shifted = s;
                }
                return buffs.complete(targetCmd, shifted);
            }
            return List.of();
        }
        if (cmd.equals("botglow") && glowTeams != null) return glowTeams.complete(args);
        if (cmd.equals("botlegion") && legions != null) return legions.complete(args);
        if ((cmd.equals("botnatural") || cmd.equals("naturalspawns") || cmd.equals("natural-spawns"))
                && naturalSpawns != null) return naturalSpawns.complete(args);
        if (cmd.equals("botform")) {
            if (args.length == 1) {
                List<String> styles = new ArrayList<>();
                for (String s : FormationLock.STYLES) {
                    if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) styles.add(s);
                }
                return styles;
            }
            if (args.length == 2 && formationLock != null) return formationLock.completeTargets(args[1]);
            return List.of();
        }
        if (cmd.equals("botpoint")) {
            if (args.length == 1) {
                List<String> dirs = new ArrayList<>();
                for (String o : new String[]{"owner", "leader", "forward", "north", "south", "east", "west", "reset"}) {
                    if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) dirs.add(o);
                }
                return dirs;
            }
            if (args.length == 2 && formationLock != null) return formationLock.completeTargets(args[1]);
            return List.of();
        }
        if (cmd.equals("botfly") && buffs != null) return buffs.complete(cmd, args);
        if ((cmd.equals("botshield") || cmd.equals("botstrength") || cmd.equals("botcome") || cmd.equals("botheal"))
                && buffs != null) return buffs.complete(cmd, args);
        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            for (String s : new String[]{"reroll", "list", "reload", "debug"}) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reroll")) {
            List<String> out = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (isBot(p) && p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                    out.add(p.getName());
            }
            return out;
        }
        return List.of();
    }

    // =====================================================================
    // SHARED HELPERS
    // =====================================================================

    private void msg(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
    }

    InvisBots invisBots() { return invis; }

    boolean isInventoryActionLocked(Player player) {
        if (player == null) return false;
        if (vexFeatures != null && vexFeatures.isInventoryActionLocked(player)) return true;
        return inventoryLocked.contains(player.getUniqueId());
    }

    void markInventoryLocked(Player bot, boolean locked) {
        if (bot == null) return;
        if (locked) inventoryLocked.add(bot.getUniqueId());
        else inventoryLocked.remove(bot.getUniqueId());
    }

    void runWhenInventoryUnlocked(Player player, Runnable action) {
        if (action == null) return;
        if (player == null || !isInventoryActionLocked(player)) { action.run(); return; }
        getServer().getScheduler().runTaskLater(this, () -> runWhenInventoryUnlocked(player, action), 1L);
    }

    boolean isSwapped(UUID id) { return id != null && swappedPlayers.contains(id); }
    void markSwapped(UUID id, boolean swapped) {
        if (id == null) return;
        if (swapped) swappedPlayers.add(id); else swappedPlayers.remove(id);
    }
    void clearSwappedIdentity(UUID id) { if (id != null) swappedPlayers.remove(id); }

    boolean retainPluginChunkTicket(org.bukkit.Chunk chunk) {
        if (chunk == null) return false;
        int refs = chunkTicketRefs.getOrDefault(chunk, 0);
        if (refs == 0) chunk.addPluginChunkTicket(this);
        chunkTicketRefs.put(chunk, refs + 1);
        return true;
    }
    void releasePluginChunkTicket(org.bukkit.Chunk chunk) {
        if (chunk == null) return;
        int refs = chunkTicketRefs.getOrDefault(chunk, 0);
        if (refs <= 1) { chunkTicketRefs.remove(chunk); chunk.removePluginChunkTicket(this); }
        else chunkTicketRefs.put(chunk, refs - 1);
    }

    boolean isTeamHidden(UUID id) {
        return teamHide != null && id != null && teamHide.isHidden(id);
    }

    void applyNickAndSkinForInvis(Player bot) { if (bot != null) apply(bot, false); }

    void assignNullRankExternal(Player bot, String rank) {
        if (invis != null && bot != null) {
            invis.assignNullRank(bot, rank);
            nullRankBots.add(bot.getUniqueId());
        }
    }

    void markIgnored(UUID id) { if (id != null) ignored.add(id); }
}