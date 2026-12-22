package com.kodari.botnick;

import org.bukkit.*;
import org.bukkit.Axis;
import org.bukkit.block.data.Orientable;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class SurroundPortal implements Listener {
    private final BotNick plugin;
    private final PvPBotApi api;
    private Player target;
    private Location start;
    private boolean armed;
    private BukkitTask task;
    private final NamespacedKey portalKey;
    private final NamespacedKey targetKey;
    private final Set<PortalStructure> temporaryPortals = new HashSet<>();

    private static final class PortalStructure {
        final BotNick plugin;
        final List<org.bukkit.block.BlockState> originals;
        final List<Material> placedTypes;
        final List<org.bukkit.Chunk> retainedChunks;
        BukkitTask cleanup;

        PortalStructure(BotNick plugin, List<org.bukkit.block.BlockState> originals,
                        List<Material> placedTypes, List<org.bukkit.Chunk> retainedChunks) {
            this.plugin = plugin;
            this.originals = originals;
            this.placedTypes = placedTypes;
            this.retainedChunks = retainedChunks;
        }

        void restore() {
            try {
                for (int i = 0; i < originals.size(); i++) {
                    org.bukkit.block.BlockState original = originals.get(i);
                    try {
                        if (original.getBlock().getType() == placedTypes.get(i) && !original.update(true, false)) {
                            plugin.getLogger().warning("Temporary portal restore skipped at "
                                    + original.getX() + "," + original.getY() + "," + original.getZ());
                        }
                    } catch (RuntimeException restoreError) {
                        plugin.getLogger().log(java.util.logging.Level.WARNING,
                                "Temporary portal block restore failed at " + original.getX() + ","
                                        + original.getY() + "," + original.getZ(), restoreError);
                    }
                }
            } finally {
                releaseTickets();
            }
        }

        void releaseTickets() {
            for (org.bukkit.Chunk chunk : retainedChunks) plugin.releasePluginChunkTicket(chunk);
            retainedChunks.clear();
        }
    }

    SurroundPortal(BotNick plugin, PvPBotApi api) {
        this.plugin = plugin;
        this.api = api;
        portalKey = new NamespacedKey(plugin, "portal_rod");
        targetKey = new NamespacedKey(plugin, "portal_target");
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    boolean command(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(ChatColor.YELLOW + (target == null ? "No surround active." :
                    "Surrounding " + target.getName() + "; waiting for movement."));
            return true;
        }
        if (args[0].equalsIgnoreCase("stop") || args[0].equalsIgnoreCase("cancel")) {
            stop();
            sender.sendMessage(ChatColor.GREEN + "Surround stopped.");
            return true;
        }
        if (args[0].equalsIgnoreCase("attack")) {
            if (target == null || !target.isOnline()) {
                sender.sendMessage(ChatColor.RED + "No active surround target.");
                return true;
            }
            attackTarget();
            sender.sendMessage(ChatColor.GREEN + "Bots ordered to attack " + target.getName() + ".");
            return true;
        }
        Player found = Bukkit.getPlayerExact(args[0]);
        if (found == null || !found.isOnline()) {
            sender.sendMessage(ChatColor.RED + "Player not online.");
            return true;
        }
        target = found;
        start = found.getLocation().clone();
        armed = true;
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSurround, 2L, 5L);
        sender.sendMessage(ChatColor.GREEN + "Bots surround " + found.getName() + " and hold until movement.");
        return true;
    }

    private void tickSurround() {
        if (target == null || !target.isOnline()) { stop(); return; }
        Location currentTarget = target.getLocation();
        if (armed && (currentTarget.getWorld() != start.getWorld()
                || currentTarget.distanceSquared(start) > 0.20)) {
            armed = false;
            attackTarget();
            target.sendMessage(ChatColor.RED + "Surround triggered: bots attacking!");
            return;
        }
        if (!armed) return;
        List<Player> bots = botPlayers();
        int n = bots.size();
        for (int i = 0; i < n; i++) {
            double angle = Math.PI * 2.0 * i / Math.max(1, n);
            Location spot = currentTarget.clone().add(Math.cos(angle) * 3.5, 0, Math.sin(angle) * 3.5);
            spot.setDirection(currentTarget.toVector().subtract(spot.toVector()));
            int chunkX = Math.floorDiv(spot.getBlockX(), 16);
            int chunkZ = Math.floorDiv(spot.getBlockZ(), 16);
            if (spot.getY() <= spot.getWorld().getMinHeight() || spot.getY() + 1 >= spot.getWorld().getMaxHeight()
                    || !spot.getWorld().isChunkLoaded(chunkX, chunkZ)) continue;
            if (spot.getBlock().isPassable() && spot.clone().add(0, 1, 0).getBlock().isPassable()
                    && spot.clone().subtract(0, 1, 0).getBlock().getType().isSolid()) {
                bots.get(i).teleport(spot);
            }
        }
    }

    private void attackTarget() {
        armed = false;
        try {
            for (Object bot : api.bots()) {
                Player p = api.player(bot);
                if (p != null && p.isOnline()) api.setForcedTarget(bot, target);
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("Surround attack order failed: " + ex.getMessage());
        }
    }

    private List<Player> botPlayers() {
        List<Player> out = new ArrayList<>();
        if (api == null) return out;
        try {
            for (Object bot : api.bots()) {
                Player p = api.player(bot);
                if (p != null && p.isOnline() && p.getWorld().equals(target.getWorld())) out.add(p);
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("Surround bot lookup failed: " + ex.getMessage());
        }
        return out;
    }

    private void stop() {
        if (task != null) task.cancel();
        task = null;
        target = null;
        start = null;
        armed = false;
    }

    void shutdown() {
        stop();
        for (PortalStructure structure : new ArrayList<>(temporaryPortals)) {
            if (structure.cleanup != null) structure.cleanup.cancel();
            try {
                structure.restore();
            } catch (RuntimeException ex) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not fully restore temporary portal", ex);
            }
        }
        temporaryPortals.clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onRodUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getItem() == null
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        ItemMeta meta = event.getItem().getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(portalKey, PersistentDataType.BYTE)) return;
        event.setCancelled(true);

        String targetRaw = meta.getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
        Player dest = resolvePortalTarget(targetRaw);
        if (dest == null || !dest.isOnline()) {
            event.getPlayer().sendMessage(ChatColor.RED + "Portal target offline.");
            return;
        }

        Player user = event.getPlayer();
        Location targetLoc = dest.getLocation().clone();
        World portalWorld = targetLoc.getWorld();
        if (portalWorld == null) return;

        // Place the portal 3 blocks in front of the CHOSEN TARGET player, facing them.
        Vector facing = targetLoc.getDirection().clone();
        facing.setY(0);
        if (facing.lengthSquared() < 0.01) facing = new Vector(0, 0, 1);
        facing.normalize();
        // Nether portal plane must be axis-aligned; snap diagonal view to nearest cardinal.
        if (Math.abs(facing.getX()) >= Math.abs(facing.getZ())) {
            facing = new Vector(Math.signum(facing.getX()), 0, 0);
        } else {
            facing = new Vector(0, 0, Math.signum(facing.getZ()));
        }

        Location portalCenter = targetLoc.clone().add(facing.clone().multiply(3.0));
        Vector right = new Vector(-facing.getZ(), 0, facing.getX());
        // Four-block frame with two interior blocks: shift origin by half a block so
        // the center of the two-block opening lines up with the spot in front of the target.
        Location portal = portalCenter.clone().subtract(right.clone().multiply(0.5));
        int baseY = Math.max(portalWorld.getMinHeight() + 1,
                Math.min(portalWorld.getMaxHeight() - 5, targetLoc.getBlockY()));
        portal.setY(baseY);
        Axis portalAxis = Math.abs(right.getX()) >= Math.abs(right.getZ()) ? Axis.X : Axis.Z;

        List<Location> positions = new ArrayList<>(20);
        Set<Long> chunkKeys = new LinkedHashSet<>();
        for (int y = -1; y <= 3; y++) {
            for (int x = -1; x <= 2; x++) {
                Location at = portal.clone().add(right.clone().multiply(x)).add(0, y, 0);
                if (!portalWorld.getWorldBorder().isInside(at)) {
                    user.sendMessage(ChatColor.RED + "Portal location exceeds world border.");
                    return;
                }
                positions.add(at);
                int cx = Math.floorDiv(at.getBlockX(), 16);
                int cz = Math.floorDiv(at.getBlockZ(), 16);
                chunkKeys.add((((long) cx) << 32) ^ (cz & 0xffffffffL));
            }
        }

        List<CompletableFuture<org.bukkit.Chunk>> loads = new ArrayList<>();
        try {
            for (long key : chunkKeys) {
                int cx = (int) (key >> 32);
                int cz = (int) key;
                loads.add(portalWorld.getChunkAtAsync(cx, cz, true));
            }
        } catch (RuntimeException ex) {
            user.sendMessage(ChatColor.RED + "Could not queue portal chunk load: " + ex.getMessage());
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Portal chunk request failed", ex);
            return;
        }

        // Exact landing spot directly inside the portal opening, facing the target player.
        final Location portalLanding = new Location(
                portalWorld,
                portalCenter.getBlockX() + 0.5,
                baseY,
                portalCenter.getBlockZ() + 0.5
        );
        Vector toTarget = targetLoc.toVector().subtract(portalLanding.toVector());
        if (toTarget.lengthSquared() < 0.01) toTarget = facing.clone().multiply(-1);
        portalLanding.setDirection(toTarget);

        CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new)).whenComplete((ignored, loadError) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!user.isOnline() || !dest.isOnline()) return;
                if (loadError != null) {
                    Throwable cause = loadError instanceof CompletionException && loadError.getCause() != null
                            ? loadError.getCause() : loadError;
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Portal chunk load failed", cause);
                    user.sendMessage(ChatColor.RED + "Portal creation failed: " + cause.getClass().getSimpleName() + ".");
                    return;
                }
                for (Location at : positions) {
                    if (!portalWorld.isChunkLoaded(Math.floorDiv(at.getBlockX(), 16), Math.floorDiv(at.getBlockZ(), 16))) {
                        user.sendMessage(ChatColor.RED + "Portal chunk did not remain loaded; portal cancelled.");
                        return;
                    }
                }
                // Never overwrite solid terrain: permanent portals (timeout 0) must not destroy builds.
                for (Location at : positions) {
                    org.bukkit.block.Block candidate = portalWorld.getBlockAt(at);
                    Material existing = candidate.getType();
                    if (!existing.isAir() && (!candidate.isPassable() || candidate.isLiquid())) {
                        user.sendMessage(ChatColor.RED + "Portal area blocked by " + existing
                                + " at " + at.getBlockX() + "," + at.getBlockY() + "," + at.getBlockZ() + ".");
                        return;
                    }
                }
                List<org.bukkit.block.BlockState> originals = new ArrayList<>(20);
                List<Material> placedTypes = new ArrayList<>(20);
                try {
                    for (Location at : positions) {
                        int y = at.getBlockY() - portal.getBlockY();
                        double dx = at.getX() - portal.getX();
                        double dz = at.getZ() - portal.getZ();
                        int x = (int) Math.round(dx * right.getX() + dz * right.getZ());
                        boolean frame = y == -1 || y == 3 || x == -1 || x == 2;
                        Material type = frame ? Material.OBSIDIAN : Material.NETHER_PORTAL;
                        org.bukkit.block.Block block = portalWorld.getBlockAt(at);
                        originals.add(block.getState());
                        placedTypes.add(type);
                        block.setType(type, false);
                        if (!frame) {
                            Orientable portalData = (Orientable) Bukkit.createBlockData(Material.NETHER_PORTAL);
                            portalData.setAxis(portalAxis);
                            block.setBlockData(portalData, false);
                        }
                    }
                } catch (RuntimeException ex) {
                    PortalStructure partial = new PortalStructure(plugin, originals, placedTypes, new ArrayList<>());
                    partial.restore();
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Portal block placement failed", ex);
                    user.sendMessage(ChatColor.RED + "Portal placement failed: " + ex.getClass().getSimpleName() + ".");
                    return;
                }

                int disappearSeconds = Math.max(0, plugin.getConfig().getInt("nether-portal.disappear-after-seconds", 0));
                if (disappearSeconds > 0) {
                    List<org.bukkit.Chunk> retainedChunks = new ArrayList<>();
                    try {
                        for (long key : chunkKeys) {
                            int cx = (int) (key >> 32);
                            int cz = (int) key;
                            org.bukkit.Chunk chunk = portalWorld.getChunkAt(cx, cz);
                            if (!plugin.retainPluginChunkTicket(chunk)) {
                                throw new IllegalStateException("Could not retain portal chunk " + cx + "," + cz);
                            }
                            retainedChunks.add(chunk);
                        }
                    } catch (RuntimeException ticketError) {
                        PortalStructure partial = new PortalStructure(plugin, originals, placedTypes, retainedChunks);
                        partial.restore();
                        plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not retain temporary portal chunks", ticketError);
                        user.sendMessage(ChatColor.RED + "Portal cleanup could not be guaranteed; portal reverted.");
                        return;
                    }
                    PortalStructure structure = new PortalStructure(plugin, originals, placedTypes, retainedChunks);
                    temporaryPortals.add(structure);
                    long cleanupTicks = Math.min(20L * 60L * 60L * 24L * 7L, (long) disappearSeconds * 20L);
                    structure.cleanup = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        try {
                            structure.restore();
                        } finally {
                            temporaryPortals.remove(structure);
                        }
                    }, cleanupTicks);
                }

                // Spawn portal particles & sound at the target's portal first.
                for (int y = 0; y < 3; y++) {
                    for (int x = 0; x < 2; x++) {
                        Location inside = portal.clone().add(right.clone().multiply(x)).add(0, y, 0);
                        portalWorld.spawnParticle(Particle.PORTAL, inside, 30, .15, .15, .05, .2);
                    }
                }
                portalWorld.playSound(portalLanding, Sound.BLOCK_PORTAL_TRAVEL, 1f, 1f);
                user.playSound(user.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 1f, 1f);

                // 1 second (20 ticks) later, teleport the user directly onto the portal facing the target.
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!user.isOnline()) return;
                    if (dest.isOnline() && dest.getWorld().equals(portalWorld)) {
                        Vector latestToTarget = dest.getLocation().toVector().subtract(portalLanding.toVector());
                        if (latestToTarget.lengthSquared() >= 0.01) {
                            portalLanding.setDirection(latestToTarget);
                        }
                    }
                    user.setFallDistance(0.0f);
                    if (!user.teleport(portalLanding)) {
                        user.sendMessage(ChatColor.RED + "Portal teleport was rejected by server.");
                        return;
                    }
                    user.playSound(portalLanding, Sound.BLOCK_PORTAL_TRAVEL, 1f, .8f);
                    portalWorld.spawnParticle(Particle.PORTAL, portalLanding.clone().add(0, 1, 0), 100, .7, 1, .7, .3);
                }, 20L);
            });
        });
    }

    private Player resolvePortalTarget(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            Player byId = Bukkit.getPlayer(UUID.fromString(value));
            if (byId != null) return byId;
        } catch (IllegalArgumentException ignored) {
            // Older portal rods stored player names; keep them usable.
        }
        return Bukkit.getPlayerExact(value);
    }

    boolean giveRod(CommandSender sender, String playerName) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Player sender required to receive rod.");
            return true;
        }
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Target player offline.");
            return true;
        }
        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();
        meta.setDisplayName(ChatColor.DARK_PURPLE + "Nether Portal Rod");
        meta.setLore(Arrays.asList(ChatColor.GRAY + "Right-click to portal to " + target.getName()));
        meta.getPersistentDataContainer().set(portalKey, PersistentDataType.BYTE, (byte)1);
        meta.getPersistentDataContainer().set(targetKey, PersistentDataType.STRING, target.getUniqueId().toString());
        rod.setItemMeta(meta);
        Player user = (Player)sender;
        HashMap<Integer, ItemStack> rest = user.getInventory().addItem(rod);
        rest.values().forEach(item -> user.getWorld().dropItemNaturally(user.getLocation(), item));
        sender.sendMessage(ChatColor.GREEN + "Portal Rod bound to " + target.getName() + ".");
        return true;
    }
}