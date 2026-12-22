package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

final class ElytraFlight implements Listener {
    private static final double MAX_DESCENT_PER_TICK = 1.2;
    private static final double MAX_CLIMB_PER_TICK = 3.0;

    private static final class Flight {
        ItemStack originalChest;
        boolean swapped;
        double height;
        boolean landing;
        boolean restoreQueued;
        double takeoffY;
        double smoothedLeaderY;
        final Mover.State move = new Mover.State();
    }

    private final BotNick plugin;
    private final PvPBotApi api;
    private final Function<String, List<Player>> resolver;
    private final Mover mover;
    private final Map<UUID, Flight> flights = new HashMap<>();

    ElytraFlight(BotNick plugin, PvPBotApi api, Function<String, List<Player>> resolver) {
        this.plugin = plugin;
        this.api = api;
        this.resolver = resolver;
        this.mover = new Mover(plugin);
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player bot = event.getPlayer();
        Flight f = flights.get(bot.getUniqueId());
        if (f != null) land(bot, f, true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player bot = event.getEntity();
        Flight f = flights.remove(bot.getUniqueId());
        if (f == null || !f.swapped || f.originalChest == null || f.originalChest.getType().isAir()) return;
        if (event.getKeepInventory()) {
            for (ItemStack leftover : bot.getInventory().addItem(f.originalChest).values()) {
                bot.getWorld().dropItemNaturally(bot.getLocation(), leftover);
            }
        } else {
            event.getDrops().add(f.originalChest);
        }
    }

    boolean isFlying(UUID id) {
        return flights.containsKey(id);
    }

    void shutdown() {
        for (UUID id : new ArrayList<>(flights.keySet())) {
            Player bot = Bukkit.getPlayer(id);
            Flight f = flights.get(id);
            if (bot != null && f != null) {
                try {
                    land(bot, f, true);
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Could not restore flight equipment for " + id + ": " + e.getMessage());
                }
            }
        }
    }

    boolean command(CommandSender sender, String[] args) {
        if (args.length == 0 || !(args[0].equalsIgnoreCase("up") || args[0].equalsIgnoreCase("down"))) {
            msg(sender, "&eUsage: /botfly <up|down> [all|faction|bot] [height]");
            return true;
        }
        boolean up = args[0].equalsIgnoreCase("up");
        String target = "all";
        double height = plugin.getConfig().getDouble("elytra-formation.default-height", 25.0);
        for (int i = 1; i < args.length; i++) {
            try {
                height = Math.max(3.0, Math.min(250.0, Double.parseDouble(args[i])));
            } catch (NumberFormatException e) {
                target = args[i];
            }
        }
        final double flightHeight = height;
        List<Player> bots = resolver.apply(target);
        if (bots.isEmpty()) {
            msg(sender, "&cNo bots matched that.");
            return true;
        }
        int moved = 0;
        int noElytra = 0;
        for (Player bot : bots) {
            if (up) {
                if (flights.containsKey(bot.getUniqueId())) {
                    Flight f = flights.get(bot.getUniqueId());
                    f.landing = false;
                    f.height = height;
                    moved++;
                } else if (plugin.isInventoryActionLocked(bot)) {
                    plugin.runWhenInventoryUnlocked(bot, () -> {
                        if (bot.isOnline() && !flights.containsKey(bot.getUniqueId())) takeOff(bot, flightHeight);
                    });
                    moved++;
                } else if (takeOff(bot, height)) {
                    moved++;
                } else {
                    noElytra++;
                }
            } else {
                Flight f = flights.get(bot.getUniqueId());
                if (f != null) {
                    f.landing = true;
                    moved++;
                }
            }
        }
        if (up) {
            msg(sender, "&a" + moved + " bot(s) are flying up"
                    + (noElytra > 0 ? "&e, " + noElytra + " had no elytra." : "."));
        } else {
            msg(sender, "&a" + moved + " bot(s) are landing.");
        }
        return true;
    }

    private boolean takeOff(Player bot, double height) {
        if (bot == null || !bot.isOnline() || bot.getWorld() == null) return false;
        if (plugin.isInventoryActionLocked(bot)) return false;

        PlayerInventory inv = bot.getInventory();
        Flight f = new Flight();
        f.height = height;
        f.takeoffY = bot.getLocation().getY();
        f.smoothedLeaderY = f.takeoffY;
        if (isUsableElytra(inv.getChestplate())) {
            f.originalChest = null;
        } else {
            ItemStack[] contents = inv.getStorageContents();
            int slot = -1;
            for (int i = 0; i < contents.length; i++) {
                if (isUsableElytra(contents[i])) { slot = i; break; }
            }
            if (slot < 0) return false;
            f.originalChest = inv.getChestplate();
            f.swapped = true;
            ItemStack elytra = contents[slot];
            inv.setItem(slot, null);
            inv.setChestplate(elytra);
        }
        flights.put(bot.getUniqueId(), f);
        bot.getWorld().playSound(bot.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 1.0f);
        return true;
    }

    private void land(Player bot, Flight f) {
        land(bot, f, false);
    }

    private void land(Player bot, Flight f, boolean force) {
        if (bot == null) return;
        if (!force && plugin.isInventoryActionLocked(bot)) {
            if (!f.restoreQueued) {
                f.restoreQueued = true;
                plugin.runWhenInventoryUnlocked(bot, () -> {
                    f.restoreQueued = false;
                    if (bot.isOnline() && flights.get(bot.getUniqueId()) == f) land(bot, f, false);
                });
            }
            return;
        }
        try {
            if (bot.isOnline()) {
                bot.setGliding(false);
                bot.setFallDistance(0.0f);
            }
            if (f.swapped && bot.isOnline()) {
                PlayerInventory inv = bot.getInventory();
                ItemStack elytra = inv.getChestplate();
                inv.setChestplate(f.originalChest == null || f.originalChest.getType().isAir()
                        ? null : f.originalChest);
                if (elytra != null && !elytra.getType().isAir()) {
                    for (ItemStack leftover : inv.addItem(elytra).values()) {
                        if (bot.getWorld() != null) {
                            bot.getWorld().dropItemNaturally(bot.getLocation(), leftover);
                        }
                    }
                }
            }
        } finally {
            flights.remove(bot.getUniqueId());
        }
    }

    private static boolean isUsableElytra(ItemStack item) {
        if (item == null || item.getType() != Material.ELYTRA) return false;
        if (item.getItemMeta() instanceof Damageable d) {
            return d.getDamage() < item.getType().getMaxDurability() - 1;
        }
        return true;
    }

    private void tick() {
        if (flights.isEmpty()) return;
        Map<UUID, Object[]> botInfo = botInfo();
        for (UUID id : new ArrayList<>(flights.keySet())) {
            Player bot = Bukkit.getPlayer(id);
            Flight f = flights.get(id);
            if (bot == null || !bot.isOnline()) {
                flights.remove(id);
                continue;
            }
            if (bot.isDead()) {
                try { land(bot, f); } catch (RuntimeException ignored) { flights.remove(id); }
                continue;
            }
            try {
                fly(bot, f, botInfo.get(id));
            } catch (Exception e) {
                plugin.getLogger().warning("Elytra flight failed for " + bot.getName() + ": " + e);
                try { land(bot, f); } catch (RuntimeException ignored) { flights.remove(id); }
            }
        }
    }

    private void fly(Player bot, Flight f, Object[] info) throws Exception {
        World world = bot.getWorld();
        if (world == null) return;
        Location now = bot.getLocation();
        double baseX = now.getX();
        double baseZ = now.getZ();
        double baseY = f.takeoffY;
        float yaw = now.getYaw();

        if (info != null && api != null) {
            String faction = (String) info[1];
            Object order = api.formation(faction);
            UUID leaderId = api.leader(faction);
            Player leader = leaderId == null ? null : Bukkit.getPlayer(leaderId);
            if (order != null && leader != null && leader.isOnline() && leader.getWorld() == world) {
                Object slot = api.slot(faction, leader, bot.getUniqueId());
                Location s = slot == null ? null : api.slotLocation(slot);
                if (s != null) {
                    double gap = Math.max(1.0, plugin.getConfig().getDouble("elytra-formation.gap-multiplier", 2.0));
                    Location lp = leader.getLocation();
                    baseX = lp.getX() + (s.getX() - lp.getX()) * gap;
                    baseZ = lp.getZ() + (s.getZ() - lp.getZ()) * gap;
                    yaw = s.getYaw();
                }

                // === DESCENT FIX ===
                // Previously baseY = leader.getY(), which caused every bot to dive with
                // a leader gliding downward from the sky. Now we smooth the leader altitude.
                double rawLeaderY = leader.getLocation().getY();
                double prev = f.smoothedLeaderY;
                // Allow small climbs freely; clamp descents per tick so bots glide down gradually.
                double delta = rawLeaderY - prev;
                double cappedDelta = Math.max(-MAX_DESCENT_PER_TICK, Math.min(delta, MAX_CLIMB_PER_TICK));
                f.smoothedLeaderY = prev + cappedDelta;

                if (leader.isGliding()) {
                    // Bots hold a stable offset BELOW the smoothed leader altitude.
                    baseY = f.smoothedLeaderY - f.height;
                } else {
                    // Leader is flying (creative) or on ground — bots stay at their own takeoff height.
                    baseY = Math.max(f.takeoffY, f.smoothedLeaderY) - f.height;
                }
            }
        }

        double minGap = plugin.getConfig().getDouble("elytra-formation.min-gap", 3.0);
        if (minGap > 0.0) {
            double pushX = 0.0;
            double pushZ = 0.0;
            for (UUID otherId : flights.keySet()) {
                if (otherId.equals(bot.getUniqueId())) continue;
                Player other = Bukkit.getPlayer(otherId);
                if (other == null || other.getWorld() != world) continue;
                double ox = baseX - other.getLocation().getX();
                double oz = baseZ - other.getLocation().getZ();
                double d = Math.sqrt(ox * ox + oz * oz);
                if (d >= minGap) continue;
                if (d < 0.01) {
                    double a = (bot.getUniqueId().hashCode() & 0xFF) / 255.0 * Math.PI * 2.0;
                    ox = Math.cos(a);
                    oz = Math.sin(a);
                    d = 1.0;
                }
                pushX += ox / d * (minGap - d);
                pushZ += oz / d * (minGap - d);
            }
            baseX += Math.max(-minGap, Math.min(minGap, pushX));
            baseZ += Math.max(-minGap, Math.min(minGap, pushZ));
        }

        if (!Collide.chunkLoaded(new Location(world, baseX, now.getY(), baseZ))) return;

        double groundY = Collide.standingY(world, baseX, baseZ, now.getY() + 3.0);
        if (Double.isNaN(groundY)) {
            groundY = world.getHighestBlockYAt((int) Math.floor(baseX), (int) Math.floor(baseZ)) + 1.0;
            if (groundY > now.getY() + 3.0) groundY = world.getMinHeight() + 1.0;
        }
        double desiredY;
        if (f.landing) {
            desiredY = groundY;
        } else {
            desiredY = Math.max(groundY, Math.min(world.getMaxHeight() - 3, baseY + f.height));
        }

        // Second safety net: clamp the final goal Y so bots never cascade down.
        double currentY = now.getY();
        double goalY;
        if (desiredY < currentY - MAX_DESCENT_PER_TICK) {
            goalY = currentY - MAX_DESCENT_PER_TICK;
        } else if (desiredY > currentY + MAX_CLIMB_PER_TICK) {
            goalY = currentY + MAX_CLIMB_PER_TICK;
        } else {
            goalY = desiredY;
        }

        Location goal = new Location(world, baseX, goalY, baseZ, yaw, 0.0f);
        double speed = plugin.getConfig().getDouble("elytra-formation.speed", 0.9);
        double climb = plugin.getConfig().getDouble("elytra-formation.climb-speed", 0.9);
        Location next = mover.step(bot, now, goal, speed, climb, true, f.move);
        if (next == null) next = goal;
        if (next.getY() < groundY) next.setY(groundY);
        double dy = goalY - now.getY();
        next.setPitch(dy > 0.5 ? -40.0f : dy < -0.5 ? 40.0f : 8.0f);
        if (!Collide.chunkLoaded(next)) return;
        Object botObject = info == null ? null : info[0];
        if (botObject != null && api != null) api.teleport(botObject, next);
        else bot.teleport(next);
        bot.setFallDistance(0.0f);
        if (f.landing) {
            if (Math.abs(next.getY() - groundY) < 1.0) land(bot, f);
        } else {
            bot.setGliding(next.getY() > groundY + 0.5);
        }
    }

    private Map<UUID, Object[]> botInfo() {
        Map<UUID, Object[]> out = new HashMap<>();
        if (api == null) return out;
        try {
            for (String faction : api.factionNames()) {
                for (Object bot : api.bots(faction)) out.put(api.uuid(bot), new Object[]{bot, faction});
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void msg(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
    }
}