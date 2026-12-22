package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class PvPBotApi {
    private static volatile PvPBotApi shared;
    private static final Set<String> LOGGED_MISSING = ConcurrentHashMap.newKeySet();
    private static final Set<String> LOGGED_UNSUPPORTED = ConcurrentHashMap.newKeySet();

    private final Object manager;
    private final Class<?> botType;
    private final Class<?> settingsType;
    private final Method factionNames;
    private final Method factionFormation;
    private final Method factionLeader;
    private final Method factionBots;
    private final Method stopAttack;
    private Method setStopAttack;
    private final Method friendly;
    private final Method slotFor;
    private final Method orderShape;
    private final Method orderSpacing;
    private final Method slotLoc;
    private final Method slotThreat;
    private final Method botUuid;
    private final Method botPlayer;
    private final Method botAlive;
    private final Method botTeleport;
    private final Method botSetForced;
    private final Method botGetForced;
    private final Method globalSettings;
    private final Method settingsSave;
    private final Method settingsLoad;
    private final Plugin pvpbotPlugin;
    private Method getKitManager;
    private Method kitsConfig;
    private Method kitExists;
    private Method botEquipKit;
    private Method getBots;

    private PvPBotApi(Plugin pvpbot) throws Exception {
        ClassLoader cl = pvpbot.getClass().getClassLoader();
        pvpbotPlugin = pvpbot;
        manager = pvpbot.getClass().getMethod("getBotManager").invoke(pvpbot);
        Class<?> managerType = Class.forName("com.pvpbot.BotManager", true, cl);
        botType = firstClass(cl, "com.pvpbot.PvPBot", "com.pvpbot.q");
        settingsType = firstClass(cl, "com.pvpbot.BotSettings", "com.pvpbot.f");
        Class<?> orderType = Class.forName("com.pvpbot.BotManager$FormationOrder", true, cl);
        Class<?> framesType = Class.forName("com.pvpbot.ai.FormationFrames", true, cl);
        Class<?> slotType = Class.forName("com.pvpbot.ai.FormationFrames$Slot", true, cl);

        factionNames     = find(managerType, new String[]{"getFactionNames", "b"}, Set.class);
        factionFormation = find(managerType, new String[]{"getFactionFormation", "a"}, orderType, String.class);
        factionLeader    = find(managerType, new String[]{"getFactionLeader", "a"}, UUID.class, String.class);
        factionBots      = find(managerType, new String[]{"getFactionBots", "d"}, List.class, String.class);
        stopAttack       = find(managerType, new String[]{"isFactionStopAttack", "g"}, boolean.class, String.class);
        try {
            setStopAttack = find(managerType, new String[]{"setFactionStopAttack", "setStopAttack", "h", "e"},
                    void.class, String.class, boolean.class);
        } catch (NoSuchMethodException ignored) {
            setStopAttack = null;
        }
        friendly = find(managerType, new String[]{"isFriendly", "a"}, boolean.class, UUID.class, UUID.class);
        slotFor  = find(framesType, new String[]{"slotFor", "a"}, slotType, managerType, String.class, Player.class, UUID.class);
        orderShape   = find(orderType, new String[]{"shape"}, null);
        orderSpacing = find(orderType, new String[]{"spacing"}, double.class);
        slotLoc    = find(slotType, new String[]{"loc"}, Location.class);
        slotThreat = find(slotType, new String[]{"threat"}, boolean.class);

        botUuid        = find(botType, new String[]{"getUUID", "a"}, UUID.class);
        botPlayer      = find(botType, new String[]{"getBukkitPlayer", "b"}, Player.class);
        botAlive       = find(botType, new String[]{"isAlive", "g"}, boolean.class);
        botTeleport    = find(botType, new String[]{"teleportTo", "b"}, void.class, Location.class);
        botSetForced   = find(botType, new String[]{"setForcedTarget", "b"}, void.class, Player.class);
        botGetForced   = find(botType, new String[]{"getForcedTarget", "a"}, Player.class);

        globalSettings = find(managerType, new String[]{"getGlobalSettings", "a"}, settingsType);
        settingsSave   = find(settingsType, new String[]{"saveTo", "a"}, void.class, ConfigurationSection.class);
        settingsLoad   = find(settingsType, new String[]{"loadFrom", "b"}, void.class, ConfigurationSection.class);

        try {
            getKitManager = pvpbot.getClass().getMethod("getKitManager");
            Class<?> kitType = getKitManager.getReturnType();
            kitsConfig = find(kitType, new String[]{"getKitsConfig", "a"}, FileConfiguration.class);
            kitExists  = find(kitType, new String[]{"kitExists", "b"}, boolean.class, String.class);
            botEquipKit = find(botType, new String[]{"equipKit", "a"}, void.class, String.class);
        } catch (Exception e) {
            getKitManager = null;
        }
        try {
            getBots = find(managerType, new String[]{"getBots", "b"}, Map.class);
        } catch (Exception e) {
            getBots = null; // detecting bots through the manager is optional
        }
    }

    /** True if PvPBot's manager has a bot with this UUID. Picks the method by return type, so it works on the protected build too. */
    boolean knowsBot(UUID id) {
        if (getBots == null) return false;
        try {
            return ((Map<?, ?>) getBots.invoke(manager)).containsKey(id);
        } catch (Exception e) {
            return false;
        }
    }

    static PvPBotApi connect(BotNick plugin, String feature) {
        Plugin pvpbot = Bukkit.getPluginManager().getPlugin("PvPBot");
        if (pvpbot == null || !pvpbot.isEnabled()) {
            if (LOGGED_MISSING.add(feature)) {
                plugin.getLogger().info("PvPBot not found; " + feature + " is off.");
            }
            return null;
        }
        PvPBotApi s = shared;
        if (s != null && s.pvpbotPlugin == pvpbot) return s;
        synchronized (PvPBotApi.class) {
            s = shared;
            if (s != null && s.pvpbotPlugin == pvpbot) return s;
            try {
                shared = new PvPBotApi(pvpbot);
                return shared;
            } catch (Throwable t) {
                if (LOGGED_UNSUPPORTED.add(feature)) {
                    plugin.getLogger().warning(feature + " is off: this PvPBot build is not supported ("
                            + t.getMessage() + ")");
                }
                return null;
            }
        }
    }

    static void invalidate() {
        shared = null;
        LOGGED_MISSING.clear();
        LOGGED_UNSUPPORTED.clear();
    }

    private static Class<?> firstClass(ClassLoader cl, String... names) throws ClassNotFoundException {
        for (String name : names) {
            try {
                return Class.forName(name, true, cl);
            } catch (ClassNotFoundException ignored) {
            }
        }
        throw new ClassNotFoundException(String.join(" / ", names));
    }

    private static Method find(Class<?> owner, String[] names, Class<?> returns, Class<?>... params) throws NoSuchMethodException {
        for (String name : names) {
            for (Method m : owner.getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != params.length) continue;
                if (returns != null && m.getReturnType() != returns) continue;
                if (!Arrays.equals(m.getParameterTypes(), params)) continue;
                m.setAccessible(true);
                return m;
            }
        }
        for (String name : names) {
            for (Method m : owner.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != params.length) continue;
                if (returns != null && m.getReturnType() != returns) continue;
                if (!Arrays.equals(m.getParameterTypes(), params)) continue;
                m.setAccessible(true);
                return m;
            }
        }
        throw new NoSuchMethodException(owner.getSimpleName() + "." + names[0]);
    }

    @SuppressWarnings("unchecked")
    Collection<String> factionNames() throws Exception {
        return new ArrayList<>((Collection<String>) factionNames.invoke(manager));
    }

    Object formation(String faction) throws Exception {
        return factionFormation.invoke(manager, faction);
    }

    UUID leader(String faction) throws Exception {
        return (UUID) factionLeader.invoke(manager, faction);
    }

    @SuppressWarnings("unchecked")
    List<Object> bots(String faction) throws Exception {
        return new ArrayList<>((Collection<Object>) factionBots.invoke(manager, faction));
    }

    List<Object> bots() throws Exception {
        List<Object> out = new ArrayList<>();
        for (String faction : factionNames()) out.addAll(bots(faction));
        return out;
    }

    boolean stopAttack(String faction) throws Exception {
        return (boolean) stopAttack.invoke(manager, faction);
    }

    void setStopAttack(String faction, boolean stop) {
        if (setStopAttack == null) return;
        try {
            setStopAttack.invoke(manager, faction, stop);
        } catch (Throwable ignored) {
        }
    }

    boolean friendly(UUID a, UUID b) throws Exception {
        return (boolean) friendly.invoke(manager, a, b);
    }

    boolean kitsSupported() {
        return getKitManager != null;
    }

    boolean kitExists(String kit) throws Exception {
        return kitsSupported() && (boolean) kitExists.invoke(getKitManager.invoke(pvpbotPlugin), kit);
    }

    List<String> kitNames() throws Exception {
        List<String> out = new ArrayList<>();
        if (!kitsSupported()) return out;
        ConfigurationSection section = ((FileConfiguration) kitsConfig.invoke(
                getKitManager.invoke(pvpbotPlugin))).getConfigurationSection("kits");
        if (section != null) out.addAll(section.getKeys(false));
        return out;
    }

    boolean equipKit(Player player, String kit) throws Exception {
        if (!kitsSupported()) return false;
        Object bot = ((Map<?, ?>) getBots.invoke(manager)).get(player.getUniqueId());
        if (bot == null) return false;
        botEquipKit.invoke(bot, kit);
        return true;
    }

    Object globalSettings() throws Exception {
        return globalSettings.invoke(manager);
    }

    void saveSettings(Object settings, ConfigurationSection into) throws Exception {
        settingsSave.invoke(settings, into);
    }

    void loadSettings(Object settings, ConfigurationSection from) throws Exception {
        settingsLoad.invoke(settings, from);
    }

    Object slot(String faction, Player leader, UUID bot) throws Exception {
        return slotFor.invoke(null, manager, faction, leader, bot);
    }

    Location slotLocation(Object slot) throws Exception {
        return (Location) slotLoc.invoke(slot);
    }

    boolean slotThreat(Object slot) throws Exception {
        return (boolean) slotThreat.invoke(slot);
    }

    String orderKey(Object order) throws Exception {
        return orderShape.invoke(order) + "|" + orderSpacing.invoke(order);
    }

    double orderSpacing(Object order) throws Exception {
        return ((Number) orderSpacing.invoke(order)).doubleValue();
    }

    UUID uuid(Object bot) throws Exception {
        return (UUID) botUuid.invoke(bot);
    }

    Player player(Object bot) throws Exception {
        return (Player) botPlayer.invoke(bot);
    }

    boolean alive(Object bot) throws Exception {
        return (boolean) botAlive.invoke(bot);
    }

    void teleport(Object bot, Location to) throws Exception {
        botTeleport.invoke(bot, to);
    }

    void setForcedTarget(Object bot, Player target) throws Exception {
        botSetForced.invoke(bot, target);
    }

    Player forcedTarget(Object bot) throws Exception {
        return (Player) botGetForced.invoke(bot);
    }
}