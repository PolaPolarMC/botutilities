package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Soft-dependency LuckPerms integration. Assigns a parent group to every bot on spawn
 * so scoreboard/chat prefixes, permissions, and /lp commands show bots as "ranked".
 * Reflection-only: BotNick remains compilable without LuckPerms installed.
 *
 * Config consumed (all under `luckperms:`):
 *   enabled             — master toggle
 *   group-by-faction    — look up faction-groups.<faction> first
 *   bot-fallback-group  — default for bots when no faction override matches
 *   default-group       — fallback if bot-fallback-group is blank
 *   faction-groups.<faction>  — per-faction override
 *
 * Because BotNick never registers this as a Listener, the constructor self-registers.
 * The handler waits a few ticks for BotNick's own bot detection to settle, then assigns.
 */
final class LuckPermsHook implements Listener {

    private static volatile LuckPermsHook INSTANCE;

    private final BotNick plugin;
    private final Map<UUID, String> assignedGroup = new ConcurrentHashMap<>();
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    private boolean available;
    private Object userManager;
    private Method loadUser;
    private Method saveUser;
    private Method userGetCachedData;
    private Method dataAdd;
    private Method dataRemove;
    private Method nodeBuilderGroup;
    private Method nodeBuilderBuild;

    LuckPermsHook(BotNick plugin) {
        this.plugin = plugin;
        resolve();
        // Self-register so /botnick doesn't need changes to wire this up.
        try {
            plugin.getServer().getPluginManager().registerEvents(this, plugin);
        } catch (Throwable t) {
            plugin.getLogger().warning("LuckPerms hook failed to register listener: " + t);
        }
        INSTANCE = this;
    }

    static LuckPermsHook get() {
        return INSTANCE;
    }

    private void resolve() {
        if (!plugin.getConfig().getBoolean("luckperms.enabled", false)) {
            plugin.getLogger().info("LuckPerms integration disabled in config — bots will not receive parent ranks.");
            return;
        }
        try {
            Class<?> lpClass = Class.forName("net.luckperms.api.LuckPerms");
            Object lp = Bukkit.getServicesManager().load(lpClass);
            if (lp == null) {
                plugin.getLogger().info("LuckPerms plugin not found — bot ranks will not be assigned.");
                return;
            }
            userManager = lpClass.getMethod("getUserManager").invoke(lp);
            Class<?> umClass = userManager.getClass();
            loadUser = findExact(umClass, "loadUser", UUID.class);
            saveUser = findExact(umClass, "saveUser");
            if (loadUser == null || saveUser == null) {
                plugin.getLogger().warning("LuckPerms UserManager is missing loadUser/saveUser — hook disabled.");
                return;
            }

            Class<?> userClass = Class.forName("net.luckperms.api.model.user.User");
            userGetCachedData = userClass.getMethod("getCachedData");

            Class<?> dataClass = Class.forName("net.luckperms.api.model.data.UserData");
            Class<?> nodeClass = Class.forName("net.luckperms.api.node.Node");
            dataAdd = findAny(dataClass, "add", nodeClass);
            dataRemove = findAny(dataClass, "remove", nodeClass);
            if (dataAdd == null) {
                plugin.getLogger().warning("LuckPerms UserData.add(Node) not found — hook disabled.");
                return;
            }

            nodeBuilderGroup = nodeClass.getMethod("builder", String.class);
            Class<?> builderClass = nodeBuilderGroup.getReturnType();
            nodeBuilderBuild = builderClass.getMethod("build");

            available = true;
            plugin.getLogger().info("LuckPerms hook active — bots will receive parent rank groups on spawn.");
        } catch (Throwable t) {
            available = false;
            plugin.getLogger().warning("LuckPerms hook failed to initialize: " + t);
        }
    }

    private static Method findExact(Class<?> owner, String name, Class<?>... params) {
        try { return owner.getMethod(name, params); }
        catch (NoSuchMethodException e) { return null; }
    }

    private static Method findAny(Class<?> owner, String name, Class<?>... params) {
        for (Method m : owner.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == params.length
                    && java.util.Arrays.equals(m.getParameterTypes(), params)) return m;
        }
        return null;
    }

    boolean isAvailable() { return available; }

    // ---- spawn-time assignment (the new bit) ----

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!available) return;
        Player player = event.getPlayer();
        // Delays mirror BotNick.onJoin — by 20 ticks the bot is definitely classified.
        for (long delay : new long[]{2L, 6L, 20L, 40L}) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!available || !player.isOnline()) return;
                if (plugin.isBotEntity(player)) {
                    assignForBot(player);
                }
            }, delay);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        assignedGroup.remove(event.getPlayer().getUniqueId());
        inFlight.remove(event.getPlayer().getUniqueId());
    }

    /** Resolve the group for a bot's current faction. */
    String groupForFaction(String faction) {
        if (!plugin.getConfig().getBoolean("luckperms.enabled", false)) return null;
        if (faction != null && !faction.isBlank()
                && plugin.getConfig().getBoolean("luckperms.group-by-faction", true)) {
            String lower = faction.toLowerCase(Locale.ROOT);
            String specific = plugin.getConfig().getString("luckperms.faction-groups." + lower);
            if (specific != null && !specific.isBlank()) return specific;
        }
        String fallback = plugin.getConfig().getString("luckperms.bot-fallback-group", "bot");
        if (fallback != null && !fallback.isBlank()) return fallback;
        return plugin.getConfig().getString("luckperms.default-group", "default");
    }

    void assignForBot(Player bot) {
        if (!available || bot == null || !bot.isOnline()) return;
        String faction = resolveBotFaction(bot);
        assignForFaction(bot, faction);
    }

    private String resolveBotFaction(Player bot) {
        try {
            PvPBotApi api = PvPBotApi.connect(plugin, "luckperms faction lookup");
            if (api == null) return null;
            UUID id = bot.getUniqueId();
            for (String faction : api.factionNames()) {
                for (Object candidate : api.bots(faction)) {
                    try {
                        if (id.equals(api.uuid(candidate))) return faction;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    void assignForFaction(Player bot, String faction) {
        if (!available || bot == null || !bot.isOnline()) return;
        String group = groupForFaction(faction);
        if (group == null || group.isBlank()) return;
        assign(bot, group);
    }

    void assign(Player bot, String group) {
        if (!available || bot == null || !bot.isOnline() || group == null || group.isBlank()) return;
        UUID id = bot.getUniqueId();
        // Re-assign only when the target group actually changed.
        String current = assignedGroup.get(id);
        if (group.equalsIgnoreCase(current)) return;
        if (!inFlight.add(id)) return;

        try {
            Object futureObj = loadUser.invoke(userManager, id);
            if (!(futureObj instanceof CompletableFuture<?> future)) {
                inFlight.remove(id);
                return;
            }
            future.whenComplete((user, error) -> {
                try {
                    if (error != null || user == null) {
                        plugin.getLogger().warning("LuckPerms loadUser failed for " + bot.getName() + ": " + error);
                        return;
                    }
                    Object data = userGetCachedData.invoke(user);
                    if (current != null && dataRemove != null) {
                        try {
                            Object prevNode = buildGroupNode(current);
                            dataRemove.invoke(data, prevNode);
                        } catch (Throwable ignored) {}
                    }
                    Object node = buildGroupNode(group);
                    dataAdd.invoke(data, node);
                    Object saveFuture = saveUser.invoke(userManager, user);
                    if (saveFuture instanceof CompletableFuture<?> sf) {
                        sf.orTimeout(5, TimeUnit.SECONDS).whenComplete((ignored, saveErr) -> {
                            if (saveErr != null) {
                                plugin.getLogger().warning("LuckPerms saveUser failed for " + bot.getName() + ": " + saveErr);
                            } else {
                                assignedGroup.put(id, group);
                            }
                        });
                    } else {
                        assignedGroup.put(id, group);
                    }
                } catch (Throwable t) {
                    plugin.getLogger().warning("LuckPerms assign group '" + group + "' failed for " + bot.getName() + ": " + t);
                } finally {
                    inFlight.remove(id);
                }
            });
        } catch (Throwable t) {
            inFlight.remove(id);
            plugin.getLogger().warning("LuckPerms loadUser invocation failed: " + t);
        }
    }

    private Object buildGroupNode(String group) throws Exception {
        Object builder = nodeBuilderGroup.invoke(null, "group." + group);
        return nodeBuilderBuild.invoke(builder);
    }

    void clear(Player bot) {
        if (!available || bot == null) return;
        UUID id = bot.getUniqueId();
        String group = assignedGroup.remove(id);
        if (group == null) return;
        try {
            Object futureObj = loadUser.invoke(userManager, id);
            if (!(futureObj instanceof CompletableFuture<?> future)) return;
            future.whenComplete((user, err) -> {
                if (err != null || user == null) return;
                try {
                    Object data = userGetCachedData.invoke(user);
                    Object node = buildGroupNode(group);
                    if (dataRemove != null) dataRemove.invoke(data, node);
                    Object sf = saveUser.invoke(userManager, user);
                    if (sf instanceof CompletableFuture<?> cf) cf.orTimeout(5, TimeUnit.SECONDS);
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }
}