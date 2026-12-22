package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class AirFollow implements Listener {
    enum Situation { NONE, BRIDGING, ELYTRA, FLYING, AIRBORNE }
    enum Mode { PATH, UNDERNEATH, BRIDGE, MIRROR }

    static final class Result {
        final Location target;
        final double maxSpeed;
        final double snapDistance;
        final boolean hover;
        final double verticalSpeed;

        Result(Location target, double maxSpeed, double snapDistance) {
            this(target, maxSpeed, snapDistance, false, 0.0);
        }

        Result(Location target, double maxSpeed, double snapDistance, boolean hover, double verticalSpeed) {
            this.target = target;
            this.maxSpeed = maxSpeed;
            this.snapDistance = snapDistance;
            this.hover = hover;
            this.verticalSpeed = verticalSpeed;
        }
    }

    private static final int TRAIL_MAX = 600;
    private static final double TELEPORT_JUMP_SQ = 25.0 * 25.0;

    private final BotNick plugin;
    private final Map<UUID, Integer> lastPlaceTick = new HashMap<>();
    private final Map<UUID, Deque<Location>> trails = new HashMap<>();
    private final Map<UUID, Double> lastLeaderY = new HashMap<>();
    /** Smoothed descent per leader — prevents bots falling when leader dives from the sky. */
    private final Map<UUID, Double> smoothedLeaderY = new HashMap<>();

    AirFollow(BotNick plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        lastPlaceTick.put(event.getPlayer().getUniqueId(), Bukkit.getCurrentTick());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastPlaceTick.remove(id);
        trails.remove(id);
        lastLeaderY.remove(id);
        smoothedLeaderY.remove(id);
    }

    void record(Player leader) {
        Deque<Location> trail = trails.computeIfAbsent(leader.getUniqueId(), k -> new ArrayDeque<>());
        Location now = leader.getLocation();
        lastLeaderY.put(leader.getUniqueId(), now.getY());
        Location last = trail.peekFirst();
        if (last == null || last.getWorld() != now.getWorld()) {
            trail.clear();
            trail.addFirst(now);
            return;
        }
        if (last.distanceSquared(now) > TELEPORT_JUMP_SQ) {
            trail.clear();
            trail.addFirst(now);
            return;
        }
        if (last.distanceSquared(now) >= 0.04) {
            trail.addFirst(now);
            while (trail.size() > TRAIL_MAX) trail.removeLast();
        }
    }

    Situation situationOf(Player leader) {
        if (leader.isGliding()) return Situation.ELYTRA;
        if (leader.isFlying() && !leader.isOnGround()) return Situation.FLYING;
        if (isAirborne(leader)) return Situation.AIRBORNE;
        int placed = lastPlaceTick.getOrDefault(leader.getUniqueId(), -1000);
        if (Bukkit.getCurrentTick() - placed <= plugin.getConfig()
                .getInt("leader-follow.bridging-window-ticks", 40)) {
            return Situation.BRIDGING;
        }
        return Situation.NONE;
    }

    private boolean isAirborne(Player leader) {
        if (leader.isOnGround() || leader.isSwimming() || leader.isInWater() || leader.isClimbing()
                || leader.isInsideVehicle() || leader.isGliding() || leader.isFlying()) {
            return false;
        }
        double minHeight = plugin.getConfig().getDouble("leader-follow.airborne-min-height", 2.5);
        Location loc = leader.getLocation();
        World w = loc.getWorld();
        if (w == null) return false;
        RayTraceResult below = w.rayTraceBlocks(loc, new Vector(0, -1, 0),
                minHeight + 0.5, FluidCollisionMode.NEVER, true);
        return below == null;
    }

    private Mode modeFor(Situation situation) {
        String key;
        String def;
        switch (situation) {
            case BRIDGING: key = "leader-follow.bridging-mode"; def = "path"; break;
            case ELYTRA:   key = "leader-follow.elytra-mode";   def = "underneath"; break;
            case AIRBORNE: key = "leader-follow.airborne-mode"; def = "underneath"; break;
            default:       key = "leader-follow.flying-mode";   def = "underneath"; break;
        }
        try {
            Mode mode = Mode.valueOf(plugin.getConfig().getString(key, def).toUpperCase(Locale.ROOT));
            if (mode == Mode.MIRROR) {
                plugin.getLogger().warning("leader-follow." + situation.name().toLowerCase(Locale.ROOT)
                        + "-mode = MIRROR is not implemented; falling back to UNDERNEATH.");
                return Mode.UNDERNEATH;
            }
            return mode == Mode.BRIDGE && situation != Situation.BRIDGING ? Mode.UNDERNEATH : mode;
        } catch (IllegalArgumentException e) {
            return Mode.UNDERNEATH;
        }
    }

    Result adjust(Player leader, Player bot, int index, Location slot, double spacing) {
        UUID lid = leader.getUniqueId();
        double prevY = lastLeaderY.getOrDefault(lid, leader.getLocation().getY());
        double curY = leader.getLocation().getY();
        boolean descending = (curY - prevY) < -0.05;

        Situation situation = situationOf(leader);
        double speed = plugin.getConfig().getDouble("leader-follow.air-max-speed", 0.9);
        double snap = plugin.getConfig().getDouble("leader-follow.air-snap-distance", 40.0);

        // ELYTRA/FLYING: NEVER fall back to ground when descending. The leader gliding
        // downward is a normal maneuver — bots must maintain formation altitude instead.
        // Only BRIDGING/AIRBORNE/NONE situations use the ground-fallback.
        boolean allowGroundFallback = descending
                && situation != Situation.ELYTRA
                && situation != Situation.FLYING;

        if (situation == Situation.NONE || allowGroundFallback) {
            Location grounded = groundBelow(slot, Math.max(curY, bot.getLocation().getY()));
            if (grounded != null && Math.abs(bot.getLocation().getY() - grounded.getY()) > 0.2) {
                return new Result(grounded, speed, snap, false, 0.0);
            }
            return null;
        }

        Mode mode = modeFor(situation);
        if (mode == Mode.BRIDGE) {
            Location bridged = bridgeTarget(leader, bot, slot);
            if (bridged != null) return new Result(bridged, speed, snap, false, 0.0);
            mode = Mode.PATH;
        }
        if (mode == Mode.UNDERNEATH) {
            // For gliding leaders, use the SMOOTHED leader Y so bots don't dive with them.
            double baseFromY = situation == Situation.ELYTRA
                    ? smoothedLeaderY.getOrDefault(lid, curY)
                    : Math.max(curY, bot.getLocation().getY());
            Location ground = groundBelow(slot, baseFromY);
            if (ground != null) return new Result(ground, speed, snap, false, 0.0);
            mode = Mode.PATH;
        }
        Location onPath = pathPoint(leader, Math.max(1.5, spacing) * (index + 1));
        if (onPath != null) {
            double baseFromY = situation == Situation.ELYTRA
                    ? smoothedLeaderY.getOrDefault(lid, curY)
                    : Math.max(curY, onPath.getY());
            Location onGround = groundBelow(onPath, baseFromY);
            return new Result(onGround != null ? onGround : onPath, speed, snap, false, 0.0);
        }
        return null;
    }

    /**
     * Called by ElytraFlight each tick to feed a smoothed altitude for gliding leaders.
     * Uses exponential smoothing so bots track small changes but ignore steep dives.
     */
    void smoothLeaderAltitude(Player leader) {
        UUID id = leader.getUniqueId();
        double current = leader.getLocation().getY();
        Double prev = smoothedLeaderY.get(id);
        if (prev == null) {
            smoothedLeaderY.put(id, current);
            return;
        }
        // If the leader drops more than 3 blocks in one tick (a dive), only allow a small
        // downward change so bots do not cascade.
        double delta = current - prev;
        double capped = Math.max(-1.2, Math.min(delta, 3.0));
        smoothedLeaderY.put(id, prev + capped);
    }

    private Location pathPoint(Player leader, double distance) {
        Deque<Location> trail = trails.get(leader.getUniqueId());
        if (trail == null || trail.size() < 2) return null;
        Location prev = null;
        double travelled = 0.0;
        for (Location point : trail) {
            if (prev != null) {
                double seg = prev.distance(point);
                if (travelled + seg >= distance) {
                    double f = seg <= 0.0 ? 0.0 : (distance - travelled) / seg;
                    return new Location(point.getWorld(),
                            prev.getX() + (point.getX() - prev.getX()) * f,
                            prev.getY() + (point.getY() - prev.getY()) * f,
                            prev.getZ() + (point.getZ() - prev.getZ()) * f,
                            point.getYaw(), 0.0f);
                }
                travelled += seg;
            }
            prev = point;
        }
        return null;
    }

    private Location groundBelow(Location slot, double fromY) {
        World world = slot.getWorld();
        if (world == null) return null;
        int x = slot.getBlockX();
        int z = slot.getBlockZ();
        int top = Math.min(world.getMaxHeight() - 2, (int) Math.floor(fromY));
        int bottom = Math.max(world.getMinHeight() + 1, top - 32);
        if (bottom > top) return null;
        for (int y = top; y >= bottom; y--) {
            Block feet = world.getBlockAt(x, y, z);
            Block below = world.getBlockAt(x, y - 1, z);
            if (below.getType().isSolid() && feet.isPassable()
                    && world.getBlockAt(x, y + 1, z).isPassable()) {
                return new Location(world, slot.getX(), y, slot.getZ(), slot.getYaw(), 0.0f);
            }
        }
        return null;
    }

    private Location bridgeTarget(Player leader, Player bot, Location slot) {
        World world = slot.getWorld();
        if (world == null) return null;
        int y = (int) Math.floor(leader.getLocation().getY() - 0.01);
        if (y - 1 <= world.getMinHeight()) return null;
        Block floor = world.getBlockAt(slot.getBlockX(), y - 1, slot.getBlockZ());
        if (!floor.getType().isSolid()) {
            if (!plugin.getConfig().getBoolean("leader-follow.place-blocks", true)
                    || !BlockPlacer.place(bot, floor)) return null;
        }
        return new Location(world, slot.getX(), y, slot.getZ(), slot.getYaw(), 0.0f);
    }
}