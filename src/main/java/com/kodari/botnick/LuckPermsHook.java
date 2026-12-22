package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.Map;
import java.util.Set;

/**
 * Soft-dependency LuckPerms integration. Assigns a parent group to every bot so
 * scoreboard/chat prefixes, permissions, and /lp commands show bots as "ranked".
 * Reflection-only: BotNick remains compilable without LuckPerms.
 */
final class LuckPermsHook {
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
    private Method userGetParentGroups;

    LuckPermsHook(BotNick plugin) {
        this.plugin = plugin;
        resolve();
    }

    private void resolve() {
        if (!plugin.getConfig().getBoolean("luckperms.enabled", true)) return;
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
            userGetParentGroups = userClass.getMethod("getParentGroups");

            Class<?> dataClass = Class.forName("net.luckperms.api.model.data.UserData");
            dataAdd = findAny(dataClass, "add", Class.forName("net.luckperms.api.node.Node"));
            dataRemove = findAny(dataClass, "remove", Class.forName("net.luckperms.api.node.Node"));
            if (dataAdd == null) {
                plugin.getLogger().warning("LuckPerms UserData.add(Node) not found — hook disabled.");
                return;
            }

            Class<?> nodeClass = Class.forName("net.luckperms.api.node.Node");
            nodeBuilderGroup = nodeClass.getMethod("builder", String.class);
            Class<?> builderClass = nodeBuilderGroup.getReturnType();
            nodeBuilderBuild = builderClass.getMethod("build");

            available = true;
            plugin.getLogger().info("LuckPerms hook active — bots will receive parent rank groups.");
        } catch (Throwable t) {
            available = false;
            plugin.getLogger().warning("LuckPerms hook failed to initialize: " + t);
        }
    }

    private static Method findExact(Class<?> owner, String name, Class<?>... params) {
        try {
            return owner.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Method findAny(Class<?> owner, String name, Class<?>... params) {
        for (Method m : owner.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == params.length
                    && java.util.Arrays.equals(m.getParameterTypes(), params)) return m;
        }
        return null;
    }

    boolean isAvailable() {
        return available;
    }

    /** Return the group configured for a faction, honoring config overrides. */
    String groupForFaction(String faction) {
        if (!plugin.getConfig().getBoolean("luckperms.enabled", true)) return null;
        if (faction == null || faction.isBlank()) {
            return plugin.getConfig().getString("luckperms.default-group", "bot");
        }
        String lower = faction.toLowerCase(Locale.ROOT);
        if (plugin.getConfig().getBoolean("luckperms.group-by-faction", true)) {
            String specific = plugin.getConfig().getString("luckperms.faction-groups." + lower);
            if (specific != null && !specific.isBlank()) return specific;
            // Derive "bot_<faction>" if not configured
            return "bot_" + lower;
        }
        return plugin.getConfig().getString("luckperms.default-group", "bot");
    }

    /** Assign the configured group to a bot. Safe to call repeatedly. */
    void assignForFaction(Player bot, String faction) {
        if (!available || bot == null || !bot.isOnline()) return;
        String group = groupForFaction(faction);
        if (group == null || group.isBlank()) return;
        assign(bot, group);
    }

    /** Assign an explicit group. Deduped per UUID. */
    void assign(Player bot, String group) {
        if (!available || bot == null || !bot.isOnline() || group == null || group.isBlank()) return;
        UUID id = bot.getUniqueId();
        if (group.equalsIgnoreCase(assignedGroup.get(id))) return;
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
                    // Remove previous group if we assigned one before
                    String previous = assignedGroup.get(id);
                    if (previous != null && dataRemove != null) {
                        try {
                            Object prevNode = buildGroupNode(previous);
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