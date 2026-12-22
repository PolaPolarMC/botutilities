package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.command.PluginCommand;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

final class CannonCommands implements CommandExecutor, Listener {
    private static final int MAX_ACTIVE_PROJECTILES = 128;

    private static final class PendingPearlTarget {
        final Location destination;
        final long delayTicks;
        final long expiresAtMs;
        PendingPearlTarget(Location destination, long delayTicks, long expiresAtMs) {
            this.destination = destination;
            this.delayTicks = delayTicks;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private final BotNick plugin;
    private final NativePvPBots nativeBots;
    private final File root;
    private final Set<UUID> firing = new HashSet<>();
    private final Set<UUID> travelling = new HashSet<>();
    private final Map<UUID, PendingPearlTarget> armedPearls = new HashMap<>();
    private SchematicBuilds builds;

    CannonCommands(BotNick plugin, NativePvPBots nativeBots) {
        this.plugin = plugin;
        this.nativeBots = nativeBots;
        this.root = new File(plugin.getDataFolder(), "schematics");
    }

    void shutdown() {
        if (builds != null) builds.shutdown();
        firing.clear();
        travelling.clear();
        armedPearls.clear();
    }

    void start() {
        for (File dir : new File[]{root, new File(root, "arrow cannon"), new File(root, "pearl cannon")}) {
            if (!dir.isDirectory() && !dir.mkdirs()) plugin.getLogger().warning("Could not create " + dir);
        }
        if (Bukkit.getPluginManager().isPluginEnabled("WorldEdit")) {
            builds = new SchematicBuilds(plugin, nativeBots, root);
        } else {
            plugin.getLogger().info("Install WorldEdit to enable schematic building.");
        }
        for (String name : new String[]{"botbuild", "arrowcannon", "pearlcannon"}) {
            PluginCommand command = plugin.getCommand(name);
            if (command != null) command.setExecutor(this);
        }
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        if (!sender.hasPermission("botnick.admin")) return true;
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("botbuild")) {
            if (args.length == 1 && args[0].equalsIgnoreCase("stop")) {
                if (builds == null) message(player, "&cWorldEdit is not installed.");
                else builds.stop(player);
                return true;
            }
            return build(player, "", args, 0);
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("build")) {
            return build(player, name.equals("arrowcannon") ? "arrow cannon" : "pearl cannon", args, 1);
        }
        if (name.equals("pearlcannon") && args.length >= 1) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("arm") || sub.equals("fire") || sub.equals("launch")) {
                return armPearl(player, args);
            }
            if (sub.equals("disarm") || sub.equals("cancel")) {
                if (armedPearls.remove(player.getUniqueId()) != null) {
                    message(player, "&7Disarmed pearl cannon.");
                } else {
                    message(player, "&7Pearl cannon was not armed.");
                }
                return true;
            }
            if (sub.equals("lineup")) {
                return lineupBotsAndThrowPearls(player, args);
            }
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("fire")) {
            if (name.equals("arrowcannon")) return fireArrows(player, args);
        }
        return false;
    }

    private boolean build(Player player, String folder, String[] args, int index) {
        int remaining = args.length - index;
        if (remaining == 0) {
            message(player, "&eUsage: /" + (folder.isEmpty() ? "botbuild" : folder.replace(" ", "") + " build") + " <file.litematic|.schem> [x y z]");
            return true;
        }
        if (remaining != 1 && remaining != 4) return false;
        if (builds == null) {
            message(player, "&cInstall WorldEdit and restart the server to build schematics.");
            return true;
        }
        Location base = player.getLocation().getBlock().getLocation();
        if (remaining == 4) {
            try {
                int x = Integer.parseInt(args[index + 1]);
                int y = Integer.parseInt(args[index + 2]);
                int z = Integer.parseInt(args[index + 3]);
                base = new Location(player.getWorld(), x, y, z);
            } catch (NumberFormatException ex) {
                message(player, "&cCoordinates must be whole numbers.");
                return true;
            }
        }
        builds.build(player, folder, args[index], base);
        return true;
    }

    private boolean fireArrows(Player player, String[] args) {
        if (args.length > 3) return false;
        int count;
        double cube;
        try {
            count = args.length > 1 ? Integer.parseInt(args[1]) : plugin.getConfig().getInt("construction.arrow-count", 1000);
            cube = args.length > 2 ? Double.parseDouble(args[2]) : 5.0;
        } catch (NumberFormatException ex) {
            message(player, "&cCount and cube size must be numbers.");
            return true;
        }
        int max = Math.max(1, Math.min(5000, plugin.getConfig().getInt("construction.max-arrows", 5000)));
        if (count < 1 || count > max || !Double.isFinite(cube) || cube < 0 || cube > 64) {
            message(player, "&cCount must be 1-" + max + " and cube size 0-64 blocks.");
            return true;
        }
        UUID id = player.getUniqueId();
        if (!firing.add(id)) {
            message(player, "&cYour last volley is still firing.");
            return true;
        }
        int range = Math.max(1, Math.min(128, plugin.getConfig().getInt("construction.arrow-range", 64)));
        int perTick = Math.max(1, Math.min(100, plugin.getConfig().getInt("construction.arrows-per-tick", 50)));
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();
        Block targetBlock = player.getTargetBlockExact(range);
        Location target = targetBlock == null ? eye.clone().add(direction.clone().multiply(range))
                : targetBlock.getLocation().add(0.5, 0.5, 0.5);
        World world = player.getWorld();
        List<Arrow> arrows = new ArrayList<>();
        double spread = cube;
        new BukkitRunnable() {
            int left = count;

            @Override
            public void run() {
                if (!player.isOnline() || player.getWorld() != world) left = 0;
                for (int i = 0; i < perTick && left > 0; i++, left--) {
                    ThreadLocalRandom random = ThreadLocalRandom.current();
                    Vector offset = new Vector((random.nextDouble() - 0.5) * spread,
                            (random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * spread);
                    Vector aim = target.toVector().add(offset).subtract(eye.toVector());
                    if (aim.lengthSquared() < 0.01) aim = direction.clone();
                    double flightTicks = aim.length() / 3.0;
                    aim.setY(aim.getY() + 0.025 * flightTicks * flightTicks);
                    Arrow arrow = world.spawnArrow(eye.clone().add(direction.clone().multiply(0.6)), aim.normalize(), 3.0f, 0.0f);
                    arrow.setShooter(player);
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                    arrows.add(arrow);
                }
                if (left <= 0) {
                    firing.remove(id);
                    cancel();
                    Bukkit.getScheduler().runTaskLater(plugin, () -> arrows.forEach(Arrow::remove), 400L);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        message(player, "&aFiring " + count + " arrows into a " + cube + "-block-wide cube around your aim.");
        return true;
    }

    private boolean armPearl(Player player, String[] args) {
        if (args.length < 4 || args.length > 6) return false;
        double x, y, z;
        try {
            x = Double.parseDouble(args[1]);
            y = Double.parseDouble(args[2]);
            z = Double.parseDouble(args[3]);
        } catch (NumberFormatException ex) {
            message(player, "&cCoordinates must be numbers.");
            return true;
        }
        double delaySeconds = 2.0;
        World world = player.getWorld();
        if (args.length >= 5) {
            try {
                double requestedDelay = Double.parseDouble(args[4]);
                if (!Double.isFinite(requestedDelay)) throw new NumberFormatException("Delay must be finite.");
                delaySeconds = Math.max(0.25, Math.min(30.0, requestedDelay));
            } catch (NumberFormatException notDelay) {
                World maybeWorld = Bukkit.getWorld(args[4]);
                if (maybeWorld == null) {
                    message(player, "&cInvalid delay or world name: &f" + args[4]);
                    return true;
                }
                world = maybeWorld;
            }
        }
        if (args.length >= 6) {
            World maybeWorld = Bukkit.getWorld(args[5]);
            if (maybeWorld == null) {
                message(player, "&cUnknown destination world: &f" + args[5]);
                return true;
            }
            world = maybeWorld;
        }
        if (world == null) world = player.getWorld();

        Location destination = new Location(world, x, y, z, player.getLocation().getYaw(), player.getLocation().getPitch());
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || Math.abs(x) > 29999984 || Math.abs(z) > 29999984
                || y < world.getMinHeight() + 1 || y >= world.getMaxHeight() - 1
                || !world.getWorldBorder().isInside(destination)) {
            message(player, "&cThose coordinates are outside this world's bounds or border.");
            return true;
        }
        long delayTicks = Math.round(delaySeconds * 20.0);
        armedPearls.put(player.getUniqueId(), new PendingPearlTarget(destination, delayTicks, System.currentTimeMillis() + 60_000L));
        message(player, "&dPearl cannon armed for &f" + destination.getBlockX() + ", " + destination.getBlockY() + ", " + destination.getBlockZ()
                + " &d(" + String.format(Locale.ROOT, "%.1f", delaySeconds) + "s delay). Throw an Ender Pearl to fire!");
        return true;
    }

    private Set<UUID> botsInFaction(String factionQuery) {
        Set<UUID> matched = new HashSet<>();
        String target = factionQuery.toLowerCase(Locale.ROOT);
        PvPBotApi api = PvPBotApi.connect(plugin, "pearlcannon");
        if (api != null) {
            try {
                for (String faction : api.factionNames()) {
                    if (faction == null) continue;
                    String fLower = faction.toLowerCase(Locale.ROOT);
                    if (fLower.equals(target) || fLower.contains(target)) {
                        for (Object botObj : api.bots(faction)) {
                            UUID id = extractUuid(botObj);
                            if (id != null) matched.add(id);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (matched.isEmpty() && target.equals("soulkeepers") && plugin.invisBots() != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (plugin.invisBots().isSoul(p.getUniqueId())) matched.add(p.getUniqueId());
            }
        }
        if (matched.isEmpty() && target.equals("null")) {
            matched.addAll(plugin.voidBotIds());
        }
        return matched;
    }

    private UUID extractUuid(Object botObj) {
        if (botObj == null) return null;
        if (botObj instanceof UUID u) return u;
        if (botObj instanceof Player p) return p.getUniqueId();
        try {
            var m = botObj.getClass().getMethod("getUniqueId");
            Object res = m.invoke(botObj);
            if (res instanceof UUID u) return u;
        } catch (Throwable ignored) {
        }
        try {
            var m = botObj.getClass().getMethod("uuid");
            Object res = m.invoke(botObj);
            if (res instanceof UUID u) return u;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private boolean lineupBotsAndThrowPearls(Player player, String[] args) {
        if (args.length > 3) {
            message(player, "&cUsage: /pearlcannon lineup <faction> [count]");
            return true;
        }
        if (args.length < 2 || args[1].trim().isEmpty()) {
            message(player, "&cSpecify a faction: &f/pearlcannon lineup <faction> [count]");
            return true;
        }
        String factionQuery = args[1].trim();
        int maxBots = 12;
        if (args.length >= 3) {
            try {
                maxBots = Math.max(1, Math.min(64, Integer.parseInt(args[2])));
            } catch (NumberFormatException ex) {
                message(player, "&cBot count must be a whole number.");
                return true;
            }
        }
        Set<UUID> factionBotIds = botsInFaction(factionQuery);
        List<Player> bots = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getUniqueId().equals(player.getUniqueId())
                    && plugin.isBotEntity(p)
                    && factionBotIds.contains(p.getUniqueId())) {
                bots.add(p);
                if (bots.size() >= maxBots) break;
            }
        }
        if (bots.isEmpty()) {
            message(player, "&cNo online bots found in faction &f" + factionQuery + "&c.");
            return true;
        }

        World world = player.getWorld();
        Vector forward = player.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 0.001) forward = new Vector(0, 0, 1);
        forward.normalize();
        Location targetSpot = player.getEyeLocation().clone().add(forward.clone().multiply(3.5));

        PendingPearlTarget armed = armedPearls.get(player.getUniqueId());
        Location sharedDest = (armed != null && System.currentTimeMillis() <= armed.expiresAtMs) ? armed.destination.clone() : null;
        long sharedDelay = (armed != null && System.currentTimeMillis() <= armed.expiresAtMs) ? armed.delayTicks : 40L;

        message(player, "&dLining up &f" + bots.size() + " &dbot(s) to throw their pearls in...");
        for (int i = 0; i < bots.size(); i++) {
            Player bot = bots.get(i);
            int queuePos = i + 1;
            Location lineSpot = player.getLocation().clone().subtract(forward.clone().multiply(queuePos * 1.4));
            lineSpot.setYaw(player.getLocation().getYaw());
            lineSpot.setPitch(player.getLocation().getPitch());
            if (bot.getWorld() == world && Collide.chunkLoaded(lineSpot)) {
                bot.teleport(lineSpot);
            }
            if (sharedDest != null) {
                armedPearls.put(bot.getUniqueId(), new PendingPearlTarget(sharedDest.clone(), sharedDelay, System.currentTimeMillis() + 30_000L));
            }
            long throwDelay = 10L * queuePos;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!bot.isOnline() || bot.getWorld() != world) return;
                Vector aim = targetSpot.toVector().subtract(bot.getEyeLocation().toVector());
                if (aim.lengthSquared() < 0.01) aim = bot.getEyeLocation().getDirection();
                EnderPearl pearl = bot.launchProjectile(EnderPearl.class);
                pearl.setVelocity(aim.normalize().multiply(1.3));
            }, throwDelay);
        }
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (builds != null) builds.onQuit(event.getPlayer());
        armedPearls.remove(id);
        travelling.remove(id);
        firing.remove(id);
    }

    @EventHandler
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof EnderPearl pearl)) return;
        if (!(pearl.getShooter() instanceof Player player)) return;

        UUID id = player.getUniqueId();
        PendingPearlTarget armed = armedPearls.get(id);
        if (armed == null) return;
        if (System.currentTimeMillis() > armed.expiresAtMs) {
            armedPearls.remove(id);
            return;
        }
        if (!travelling.add(id)) return;

        armedPearls.remove(id);
        Location destination = armed.destination.clone();
        long delayTicks = armed.delayTicks;
        World destWorld = destination.getWorld();

        // Remove the real thrown pearl so it disappears with particles
        Location pLoc = pearl.getLocation().clone();
        World pw = pLoc.getWorld();
        if (pw != null) {
            pw.spawnParticle(Particle.PORTAL, pLoc, 30, 0.25, 0.25, 0.25, 0.35);
        }
        pearl.remove();

        if (destWorld == null) {
            travelling.remove(id);
            message(player, "&cPearl destination has no world.");
            return;
        }

        message(player, "&dPearl consumed — teleporting in &f" + String.format(Locale.ROOT, "%.1f", delayTicks / 20.0) + "s&d...");
        int chunkX = Math.floorDiv(destination.getBlockX(), 16);
        int chunkZ = Math.floorDiv(destination.getBlockZ(), 16);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                travelling.remove(id);
                return;
            }
            // Request chunk asynchronously at teleport time. Never block server thread with Chunk#load(true).
            destWorld.getChunkAtAsync(chunkX, chunkZ, true).whenComplete((chunk, loadError) -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        if (loadError != null) {
                            Throwable cause = loadError instanceof java.util.concurrent.CompletionException && loadError.getCause() != null
                                    ? loadError.getCause() : loadError;
                            plugin.getLogger().log(java.util.logging.Level.WARNING,
                                    "Pearl destination chunk load failed at " + chunkX + "," + chunkZ, cause);
                            if (player.isOnline()) message(player, "&cPearl teleport failed: chunk load failed (" + cause.getClass().getSimpleName() + ").");
                            return;
                        }
                        if (!player.isOnline() || chunk == null || !chunk.isLoaded()) return;
                        destination.setYaw(player.getLocation().getYaw());
                        destination.setPitch(player.getLocation().getPitch());
                        player.setFallDistance(0f);
                        if (!player.teleport(destination)) {
                            message(player, "&cPearl teleport was rejected by server.");
                            return;
                        }
                        destWorld.playSound(destination, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 1.0f);
                        destWorld.spawnParticle(Particle.PORTAL, destination.clone().add(0, 1, 0), 60, 0.5, 0.8, 0.5, 0.5);
                        destWorld.spawnParticle(Particle.REVERSE_PORTAL, destination.clone().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.1);
                        message(player, "&aTeleported to &f" + destination.getBlockX() + ", " + destination.getBlockY() + ", " + destination.getBlockZ() + "&a.");
                    } finally {
                        travelling.remove(id);
                    }
                });
            });
        }, delayTicks);
    }

    static void message(CommandSender sender, String text) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&7[&dBotNick&7] " + text));
    }
}
