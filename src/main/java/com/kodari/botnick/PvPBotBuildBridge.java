package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.block.data.BlockData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Optional runtime bridge to PvPBot's own BuildJob/BuildController engine.
 * Reflection is intentional: BotNick remains independently compilable and
 * does not bundle or link against PvPBot implementation classes.
 */
final class PvPBotBuildBridge {
    private static final AtomicLong IDS = new AtomicLong();

    record Placement(int x, int y, int z, BlockData data) {}

    static final class Builder {
        final UUID id;
        final Player player;
        final Object bot;
        final Object controller;

        Builder(UUID id, Player player, Object bot, Object controller) {
            this.id = id;
            this.player = player;
            this.bot = bot;
            this.controller = controller;
        }
    }

    static final class Session {
        final Object job;
        final Map<Object, Object> jobMap;
        final String mapKey;
        final List<Builder> builders;
        final World world;
        final Method isFinished;
        final Method isCancelled;
        final Method hasScaffold;
        final Method completed;
        final Method total;
        boolean detached;

        Session(Object job, Map<Object, Object> jobMap, String mapKey, List<Builder> builders, World world,
                Method isFinished, Method isCancelled, Method hasScaffold, Method completed, Method total) {
            this.job = job;
            this.jobMap = jobMap;
            this.mapKey = mapKey;
            this.builders = builders;
            this.world = world;
            this.isFinished = isFinished;
            this.isCancelled = isCancelled;
            this.hasScaffold = hasScaffold;
            this.completed = completed;
            this.total = total;
        }
    }

    private final BotNick plugin;

    PvPBotBuildBridge(BotNick plugin) {
        this.plugin = plugin;
    }

    Session start(String schematicName, World world, int originX, int originY, int originZ,
                  Collection<Placement> placements, List<LivingEntity> nearbyBots,
                  boolean instaSupply, Material scaffoldMaterial) throws Exception {
        Plugin pvpbot = Bukkit.getPluginManager().getPlugin("PvPBot");
        if (pvpbot == null || !pvpbot.isEnabled()) {
            throw new IllegalStateException("PvPBot plugin is not enabled; use construction.paste-mode: direct instead.");
        }
        if (placements == null || placements.isEmpty()) {
            throw new IllegalArgumentException("Schematic has no placeable block states for PvPBot builders.");
        }

        ClassLoader loader = pvpbot.getClass().getClassLoader();
        Class<?> pluginClass = Class.forName("com.pvpbot.PvPBotPlugin", true, loader);
        Object pvpbotInstance = pluginClass.getMethod("getInstance").invoke(null);
        if (pvpbotInstance == null) throw new IllegalStateException("PvPBot plugin instance is unavailable.");

        Object manager = call(pvpbotInstance, "getBotManager");
        Object rawBots = null;
        try {
            rawBots = call(manager, "getBots");
        } catch (NoSuchMethodException ignored) {
            try {
                rawBots = call(manager, "b");
            } catch (NoSuchMethodException ignored2) {
                for (Method m : manager.getClass().getMethods()) {
                    if (m.getParameterCount() == 0 && Map.class.isAssignableFrom(m.getReturnType())) {
                        rawBots = m.invoke(manager);
                        break;
                    }
                }
            }
        }
        if (!(rawBots instanceof Map<?, ?> botMap)) {
            throw new IllegalStateException("PvPBot bot registry is unavailable.");
        }

        Map<UUID, Player> candidates = new HashMap<>();
        for (LivingEntity entity : nearbyBots) {
            if (entity instanceof Player player && player.isOnline() && !player.isDead()
                    && player.getWorld() == world) {
                candidates.put(player.getUniqueId(), player);
            }
        }

        List<Builder> builders = new ArrayList<>();
        for (Map.Entry<?, ?> entry : botMap.entrySet()) {
            if (!(entry.getKey() instanceof UUID id)) continue;
            Player player = candidates.get(id);
            if (player == null) continue;
            Object bot = entry.getValue();
            if (bot == null || !Boolean.TRUE.equals(call(bot, "isAlive"))) continue;

            Object ai = call(bot, "getAI");
            if (ai == null) continue;
            Object context = call(ai, "getContext");
            if (context == null) continue;

            Object currentTarget = readPublicField(context, "target");
            Object fleeing = readPublicField(context, "fleeing");
            Object eating = readPublicField(context, "eating");
            if (currentTarget != null || Boolean.TRUE.equals(fleeing) || Boolean.TRUE.equals(eating)
                    || isHandRaised(player)) {
                continue;
            }

            Object controller = readPublicField(context, "buildController");
            if (controller == null || call(controller, "currentJob") != null) continue;
            builders.add(new Builder(id, player, bot, controller));
        }

        if (builders.isEmpty()) {
            throw new IllegalStateException("No idle PvPBot builders nearby. Bots must be alive, in range, not fighting, and not already building.");
        }

        Class<?> jobClass = Class.forName("com.pvpbot.build.BuildJob", true, loader);
        Class<?> placementClass = Class.forName("com.pvpbot.build.BuildJob$Placement", true, loader);
        Constructor<?> placementConstructor = placementClass.getConstructor(int.class, int.class, int.class, BlockData.class);
        List<Object> nativePlacements = new ArrayList<>(placements.size());
        int ignored = 0;
        for (Placement placement : placements) {
            if (placement == null || placement.data() == null) {
                ignored++;
                continue;
            }
            Material material = placement.data().getMaterial();
            // PvPBot BuildJob deliberately handles item-placeable blocks only.
            if (material == null || !material.isBlock() || !material.isItem() || material.isAir()) {
                ignored++;
                continue;
            }
            nativePlacements.add(placementConstructor.newInstance(
                    placement.x(), placement.y(), placement.z(), placement.data().clone()));
        }
        if (nativePlacements.isEmpty()) {
            throw new IllegalArgumentException("No schematic blocks are placeable by PvPBot's building AI.");
        }

        Method factory = jobClass.getMethod("fromPlacements", String.class, World.class, List.class,
                int.class, int.class, int.class, String.class);
        Object job = factory.invoke(null, "BotNick: " + schematicName, world, nativePlacements,
                originX, originY, originZ, "botnick");

        int total = ((Number) call(job, "total")).intValue();
        if (total <= 0) throw new IllegalArgumentException("PvPBot rejected all schematic block placements.");

        if (scaffoldMaterial != null && scaffoldMaterial.isBlock() && scaffoldMaterial.isItem()) {
            call(job, "setScaffoldMaterial", new Class<?>[]{Material.class}, scaffoldMaterial);
        }
        if (instaSupply) {
            Object reserve = call(job, "reserve");
            Object rawBill = call(job, "bill");
            if (reserve instanceof Map<?, ?> rawReserve && rawBill instanceof Map<?, ?> bill) {
                @SuppressWarnings("unchecked")
                Map<Object, Object> writableReserve = (Map<Object, Object>) rawReserve;
                for (Map.Entry<?, ?> entry : bill.entrySet()) {
                    if (entry.getKey() instanceof Material material && entry.getValue() instanceof Number amount) {
                        writableReserve.put(material, amount.intValue());
                    }
                }
            } else {
                throw new IllegalStateException("PvPBot BuildJob material reserve/bill is unavailable.");
            }
        }

        Object rawJobs = call(pvpbotInstance, "getBuildJobs");
        if (!(rawJobs instanceof Map<?, ?> rawJobMap)) {
            throw new IllegalStateException("PvPBot build-job registry is unavailable.");
        }
        @SuppressWarnings("unchecked")
        Map<Object, Object> jobMap = (Map<Object, Object>) rawJobMap;
        String mapKey = "botnick-schematic-" + IDS.incrementAndGet() + "-" + UUID.randomUUID();
        jobMap.put(mapKey, job);

        List<Builder> assigned = new ArrayList<>();
        try {
            for (Builder builder : builders) {
                call(builder.controller, "assign", new Class<?>[]{jobClass}, job);
                assigned.add(builder);
            }
        } catch (Exception assignmentError) {
            try { call(job, "cancel"); } catch (Exception ignoredError) {}
            for (Builder builder : builders) {
                try {
                    if (call(builder.controller, "currentJob") == job) call(builder.controller, "abort");
                } catch (Exception ignoredError) {}
            }
            jobMap.remove(mapKey, job);
            throw assignmentError;
        }

        Session session = new Session(job, jobMap, mapKey, assigned, world,
                jobClass.getMethod("isFinished"), jobClass.getMethod("isCancelled"), jobClass.getMethod("hasScaffold"),
                jobClass.getMethod("completed"), jobClass.getMethod("total"));
        if (ignored > 0) {
            plugin.getLogger().warning("PvPBot builder skipped " + ignored + " non-item/non-placeable schematic cells for " + schematicName + ".");
        }
        return session;
    }

    boolean isFinished(Session session) throws Exception {
        return Boolean.TRUE.equals(session.isFinished.invoke(session.job))
                && !Boolean.TRUE.equals(session.hasScaffold.invoke(session.job));
    }

    boolean isCancelled(Session session) throws Exception {
        return Boolean.TRUE.equals(session.isCancelled.invoke(session.job));
    }

    int completed(Session session) throws Exception {
        return ((Number) session.completed.invoke(session.job)).intValue();
    }

    int total(Session session) throws Exception {
        return ((Number) session.total.invoke(session.job)).intValue();
    }

    int liveBuilders(Session session) {
        int count = 0;
        for (Builder builder : session.builders) {
            if (!builder.player.isOnline() || !builder.player.isValid() || builder.player.isDead()
                    || builder.player.getWorld() != session.world) continue;
            try {
                if (Boolean.TRUE.equals(call(builder.bot, "isAlive"))
                        && call(builder.controller, "currentJob") == session.job) count++;
            } catch (Exception ignored) {}
        }
        return count;
    }

    void cancel(Session session) {
        if (session == null || session.detached) return;
        try { call(session.job, "cancel"); } catch (Exception ex) {
            plugin.getLogger().warning("Could not cancel PvPBot build job: " + rootMessage(ex));
        }
        for (Builder builder : session.builders) {
            try {
                // Never abort an unrelated job if another system reassigned this bot.
                if (call(builder.controller, "currentJob") == session.job) call(builder.controller, "abort");
            } catch (Exception ex) {
                plugin.getLogger().warning("Could not stop PvPBot builder " + builder.id + ": " + rootMessage(ex));
            }
        }
        detach(session);
    }

    void finish(Session session) {
        if (session == null || session.detached) return;
        // Finished BuildController instances normally clear themselves on their next AI tick.
        for (Builder builder : session.builders) {
            try {
                Object current = call(builder.controller, "currentJob");
                if (current == session.job) call(builder.controller, "abort");
            } catch (Exception ex) {
                plugin.getLogger().warning("Could not release completed PvPBot builder " + builder.id + ": " + rootMessage(ex));
            }
        }
        detach(session);
    }

    private void detach(Session session) {
        session.jobMap.remove(session.mapKey, session.job);
        session.detached = true;
    }

    private static boolean isHandRaised(Player player) {
        try {
            Method method = player.getClass().getMethod("isHandRaised");
            return Boolean.TRUE.equals(method.invoke(player));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private static Object readPublicField(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getField(name);
        return field.get(target);
    }

    private static Object call(Object target, String name) throws Exception {
        if (target == null) throw new IllegalStateException("PvPBot reflection target is null for " + name + ".");
        return target.getClass().getMethod(name).invoke(target);
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        if (target == null) throw new IllegalStateException("PvPBot reflection target is null for " + name + ".");
        return target.getClass().getMethod(name, types).invoke(target, args);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current instanceof InvocationTargetException invocation && invocation.getCause() != null) {
            current = invocation.getCause();
        }
        return current.getClass().getSimpleName() + ": " + current.getMessage();
    }
}
