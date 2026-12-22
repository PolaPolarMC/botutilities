package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class RallyPoints implements Listener {
    private static volatile RallyPoints INSTANCE;

    private final BotNick plugin;
    private final Mover mover;
    private final File file;
    private final NamespacedKey hornPointKey;
    private final NamespacedKey hornFactionKey;
    private final Map<String, RallyPoint> points = new LinkedHashMap<>();
    private final Map<String, RallyMarch> marches = new HashMap<>();
    private PvPBotApi cachedApi;
    private long cachedApiAt;

    private static final class RallyPoint {
        final String name;
        final String worldName;
        final double x, y, z;
        final float yaw, pitch;

        RallyPoint(String name, Location loc) {
            World w = loc.getWorld();
            if (w == null) throw new IllegalArgumentException("RallyPoint world null");
            this.name = name;
            this.worldName = w.getName();
            this.x = loc.getX();
            this.y = loc.getY();
            this.z = loc.getZ();
            this.yaw = loc.getYaw();
            this.pitch = loc.getPitch();
        }

        Location toLocation() {
            World w = Bukkit.getWorld(worldName);
            return w == null ? null : new Location(w, x, y, z, yaw, pitch);
        }
    }

    private static final class BotMarch {
        final UUID botId;
        final Mover.State moveState = new Mover.State();
        Entity boat;
        double lastDistanceSq = Double.MAX_VALUE;

        BotMarch(UUID botId) { this.botId = botId; }
    }

    private static final class RallyMarch {
        final String rallyName;
        final Location destination;
        final String factionFilter;
        final long startTime = System.currentTimeMillis();
        final Map<UUID, BotMarch> bots = new LinkedHashMap<>();
        Location virtualLeader;
        boolean stopped;
        int ticks;

        RallyMarch(String rallyName, Location destination, String factionFilter) {
            this.rallyName = rallyName;
            this.destination = destination.clone();
            this.factionFilter = factionFilter;
        }
    }

    RallyPoints(BotNick plugin) {
        this.plugin = plugin;
        this.mover = new Mover(plugin);
        this.file = new File(plugin.getDataFolder(), "rally-points.yml");
        this.hornPointKey = new NamespacedKey(plugin, "rally_horn_point");
        this.hornFactionKey = new NamespacedKey(plugin, "rally_horn_faction");
        load();
        INSTANCE = this;
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickMarches, 20L, 2L);
    }

    void shutdown() {
        for (RallyMarch m : new ArrayList<>(marches.values())) {
            stopMarch(m, null);
        }
        marches.clear();
        cachedApi = null;
        INSTANCE = null;
    }

    static boolean isBotInMarch(UUID id) {
        RallyPoints p = INSTANCE;
        return p != null && p.inMarch(id);
    }

    static boolean handleVoiceCommand(Player speaker, String transcript) {
        RallyPoints p = INSTANCE;
        if (p == null || transcript == null) return false;
        return p.onVoiceTranscript(speaker, transcript);
    }

    boolean inMarch(UUID id) {
        if (id == null) return false;
        for (RallyMarch m : marches.values()) {
            if (m.bots.containsKey(id)) return true;
        }
        return false;
    }

    private PvPBotApi api(String reason) {
        long now = System.currentTimeMillis();
        if (cachedApi == null || now - cachedApiAt > 5000L) {
            cachedApi = PvPBotApi.connect(plugin, reason);
            cachedApiAt = now;
        }
        return cachedApi;
    }

    private boolean onVoiceTranscript(Player speaker, String transcript) {
        String low = transcript.toLowerCase(Locale.ROOT).trim();
        if (low.contains("rally stop") || low.contains("halt rally") || low.equals("stop rally")) {
            stopMarches(speaker, "all");
            return true;
        }
        for (String name : points.keySet()) {
            if (low.contains("rally " + name) || low.contains("march " + name) || low.contains("go to " + name)) {
                startMarch(speaker, name, null);
                return true;
            }
        }
        return false;
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yaml.getConfigurationSection("points");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            String world = sec.getString(key + ".world");
            World w = world == null ? null : Bukkit.getWorld(world);
            if (w == null) continue;
            String canonical = key.toLowerCase(Locale.ROOT);
            points.put(canonical, new RallyPoint(canonical, new Location(
                    w,
                    sec.getDouble(key + ".x"),
                    sec.getDouble(key + ".y"),
                    sec.getDouble(key + ".z"),
                    (float) sec.getDouble(key + ".yaw", 0),
                    (float) sec.getDouble(key + ".pitch", 0))));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (RallyPoint pt : points.values()) {
            String path = "points." + pt.name;
            yaml.set(path + ".world", pt.worldName);
            yaml.set(path + ".x", pt.x);
            yaml.set(path + ".y", pt.y);
            yaml.set(path + ".z", pt.z);
            yaml.set(path + ".yaw", pt.yaw);
            yaml.set(path + ".pitch", pt.pitch);
        }
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save rally-points.yml: " + e.getMessage());
        }
    }

    boolean command(CommandSender sender, String[] args) {
        if (args.length == 0) { usage(sender); return true; }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create", "add" -> {
                if (!(sender instanceof Player p)) { msg(sender, "&cOnly players can create rally points."); return true; }
                if (args.length < 2) { msg(sender, "&eUsage: /rallypoint create <name>"); return true; }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (!name.matches("[a-z0-9_-]{1,32}")) { msg(sender, "&cName must be 1-32 letters/numbers/_/-"); return true; }
                if (points.containsKey(name)) { msg(sender, "&cRally point &f" + name + " &cexists."); return true; }
                Location loc = p.getLocation().clone();
                if (loc.getWorld() == null) return true;
                points.put(name, new RallyPoint(name, loc));
                save();
                msg(sender, "&aRally point &f" + name + " &acreated.");
                return true;
            }
            case "delete", "remove", "del" -> {
                if (args.length < 2) { msg(sender, "&eUsage: /rallypoint delete <name>"); return true; }
                String name = args[1].toLowerCase(Locale.ROOT);
                if (points.remove(name) == null) { msg(sender, "&cNot found: &f" + name); return true; }
                save();
                for (RallyMarch m : new ArrayList<>(marches.values())) {
                    if (m.rallyName.equalsIgnoreCase(name)) stopMarch(m, sender);
                }
                msg(sender, "&aDeleted &f" + name + "&a.");
                return true;
            }
            case "list" -> {
                if (points.isEmpty()) { msg(sender, "&7No rally points."); return true; }
                for (RallyPoint pt : points.values()) {
                    msg(sender, "&7- &f" + pt.name + " &7@ " + pt.worldName + " " + (int) pt.x + "," + (int) pt.y + "," + (int) pt.z);
                }
                return true;
            }
            case "info", "show" -> {
                if (args.length < 2) { msg(sender, "&eUsage: /rallypoint info <name>"); return true; }
                RallyPoint pt = points.get(args[1].toLowerCase(Locale.ROOT));
                if (pt == null) { msg(sender, "&cNot found: &f" + args[1]); return true; }
                msg(sender, "&e" + pt.name + ": " + pt.worldName + " " + (int) pt.x + "," + (int) pt.y + "," + (int) pt.z);
                return true;
            }
            case "goto", "go", "march" -> {
                if (args.length < 2) { msg(sender, "&eUsage: /rallypoint goto <name> [faction|all]"); return true; }
                return startMarch(sender, args[1].toLowerCase(Locale.ROOT), args.length > 2 ? args[2] : null);
            }
            case "stop", "cancel" -> {
                return stopMarches(sender, args.length > 1 ? args[1] : null);
            }
            case "horn", "givehorn" -> {
                if (!(sender instanceof Player p)) { msg(sender, "&cPlayers only."); return true; }
                if (args.length < 2) { msg(sender, "&eUsage: /rallypoint horn <name> [faction]"); return true; }
                RallyPoint pt = points.get(args[1].toLowerCase(Locale.ROOT));
                if (pt == null) { msg(sender, "&cNot found: &f" + args[1]); return true; }
                String faction = args.length > 2 && !args[2].equalsIgnoreCase("all") ? args[2].toLowerCase(Locale.ROOT) : null;
                giveHorn(p, pt.name, faction);
                return true;
            }
            default -> { usage(sender); return true; }
        }
    }

    private void usage(CommandSender sender) {
        msg(sender, "&e/rallypoint <create|delete|list|info|goto|stop|horn>");
    }

    private void giveHorn(Player player, String rallyName, String faction) {
        ItemStack horn = new ItemStack(Material.GOAT_HORN);
        ItemMeta meta = horn.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color("&b&lRally Horn &r&7(" + rallyName + ")"));
            List<String> lore = new ArrayList<>();
            lore.add(color("&7Right-click march/stop &f" + rallyName));
            if (faction != null) lore.add(color("&8Faction: &f" + faction));
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(hornPointKey, PersistentDataType.STRING, rallyName);
            if (faction != null) meta.getPersistentDataContainer().set(hornFactionKey, PersistentDataType.STRING, faction);
            horn.setItemMeta(meta);
        }
        for (ItemStack overflow : player.getInventory().addItem(horn).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), overflow);
        }
        player.sendMessage(color("&aHorn bound to &f" + rallyName + "&a."));
    }

    @EventHandler
    public void onHornUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.GOAT_HORN) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        String rallyName = meta.getPersistentDataContainer().get(hornPointKey, PersistentDataType.STRING);
        if (rallyName == null || rallyName.isBlank()) return;

        event.setCancelled(true);
        Player user = event.getPlayer();
        String faction = meta.getPersistentDataContainer().get(hornFactionKey, PersistentDataType.STRING);
        String key = marchKeyFor(faction);
        RallyMarch existing = marches.get(key);
        if (existing != null && existing.rallyName.equalsIgnoreCase(rallyName)) {
            stopMarch(existing, user);
            return;
        }
        startMarch(user, rallyName, faction);
    }

    private boolean startMarch(CommandSender sender, String rallyName, String factionArg) {
        RallyPoint pt = points.get(rallyName.toLowerCase(Locale.ROOT));
        if (pt == null) { msg(sender, "&cNo rally point: &f" + rallyName); return true; }
        Location dest = pt.toLocation();
        if (dest == null) { msg(sender, "&cWorld unloaded."); return true; }

        String factionFilter = factionArg == null || factionArg.equalsIgnoreCase("all") ? null : factionArg.toLowerCase(Locale.ROOT);
        String marchKey = marchKeyFor(factionFilter);

        RallyMarch existing = marches.get(marchKey);
        if (existing != null) stopMarch(existing, null);

        RallyMarch march = new RallyMarch(pt.name, dest, factionFilter);
        int count = collectMarchBots(march);
        if (count == 0) { msg(sender, "&cNo bots found."); return true; }

        marches.put(marchKey, march);
        msg(sender, "&aMarching &f" + count + " &abot(s) to &f" + pt.name + "&a.");
        return true;
    }

    private int collectMarchBots(RallyMarch march) {
        int count = 0;
        Set<UUID> seen = new HashSet<>();
        try {
            PvPBotApi api = api("rally march");
            if (api == null) return 0;
            for (String faction : api.factionNames()) {
                if (march.factionFilter != null && !faction.equalsIgnoreCase(march.factionFilter)) continue;
                for (Object botObj : api.bots(faction)) {
                    UUID id = api.uuid(botObj);
                    if (id == null || !seen.add(id)) continue;
                    Player bot = api.player(botObj);
                    if (bot == null || !bot.isOnline() || bot.isDead()) continue;
                    if (bot.getWorld() != march.destination.getWorld()) continue;
                    march.bots.put(id, new BotMarch(id));
                    count++;
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Rally bot collection failed: " + t.getMessage());
        }
        if (count > 0) {
            double sx = 0, sy = 0, sz = 0;
            int n = 0;
            for (UUID id : march.bots.keySet()) {
                Player bot = Bukkit.getPlayer(id);
                if (bot == null || !bot.isOnline()) continue;
                Location loc = bot.getLocation();
                sx += loc.getX(); sy += loc.getY(); sz += loc.getZ();
                n++;
            }
            march.virtualLeader = n > 0
                    ? new Location(march.destination.getWorld(), sx / n, sy / n, sz / n)
                    : march.destination.clone();
        }
        return count;
    }

    private boolean stopMarches(CommandSender sender, String factionArg) {
        if (marches.isEmpty()) { msg(sender, "&7No active rallies."); return true; }
        if (factionArg == null || factionArg.equalsIgnoreCase("all")) {
            for (RallyMarch m : new ArrayList<>(marches.values())) stopMarch(m, null);
            msg(sender, "&eStopped all rallies.");
        } else {
            String key = marchKeyFor(factionArg.toLowerCase(Locale.ROOT));
            RallyMarch m = marches.remove(key);
            if (m != null) {
                stopMarch(m, null);
                msg(sender, "&eStopped &f" + factionArg + "&e.");
            } else {
                msg(sender, "&7No rally for &f" + factionArg);
            }
        }
        return true;
    }

    private void cleanupBoat(BotMarch bm) {
        if (bm == null || bm.boat == null) return;
        Entity boat = bm.boat;
        bm.boat = null;
        for (Entity passenger : new ArrayList<>(boat.getPassengers())) {
            boat.removePassenger(passenger);
        }
        if (boat.isValid()) boat.remove();
    }

    private void stopMarch(RallyMarch march, CommandSender notify) {
        march.stopped = true;
        for (BotMarch bm : march.bots.values()) cleanupBoat(bm);
        march.bots.clear();
        marches.entrySet().removeIf(e -> e.getValue() == march);
        if (notify != null) msg(notify, "&eRally stopped.");
    }

    private String marchKeyFor(String faction) {
        return faction == null || faction.isBlank() || faction.equalsIgnoreCase("all") ? "*" : faction.toLowerCase(Locale.ROOT);
    }

    private void tickMarches() {
        if (marches.isEmpty()) return;
        for (RallyMarch march : new ArrayList<>(marches.values())) {
            if (march.stopped) { marches.values().remove(march); continue; }
            try {
                tickMarch(march);
            } catch (Throwable t) {
                plugin.getLogger().warning("Rally tick failed: " + t.getMessage());
                stopMarch(march, null);
            }
        }
    }

    private void tickMarch(RallyMarch march) {
        march.ticks++;
        march.bots.values().removeIf(bm -> {
            Player bot = Bukkit.getPlayer(bm.botId);
            if (bot == null || !bot.isOnline() || bot.isDead() || bot.getWorld() != march.destination.getWorld()) {
                cleanupBoat(bm);
                return true;
            }
            return false;
        });
        if (march.bots.isEmpty()) { stopMarch(march, null); return; }

        if (march.virtualLeader == null) march.virtualLeader = march.destination.clone();
        Location v = march.virtualLeader;
        Location d = march.destination;
        double dx = d.getX() - v.getX();
        double dy = d.getY() - v.getY();
        double dz = d.getZ() - v.getZ();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double speed = Math.max(0.15, Math.min(0.5, plugin.getConfig().getDouble("rally.march-speed", 0.30)));
        if (dist > 0.3) {
            double step = Math.min(speed, dist);
            v.setX(v.getX() + (dx / dist) * step);
            v.setY(v.getY() + (dy / dist) * step);
            v.setZ(v.getZ() + (dz / dist) * step);
        }

        String style = plugin.getConfig().getString("rally.formation-style", "wedge");
        double spacing = Math.max(0.5, plugin.getConfig().getDouble("rally.spacing", 2.5));
        Formations.Offset[] offsets = Formations.forStyle(style, Math.max(1, march.bots.size()), spacing);

        double fdx = d.getX() - v.getX();
        double fdz = d.getZ() - v.getZ();
        double facingYaw = fdx * fdx + fdz * fdz > 0.01 ? Math.toDegrees(Math.atan2(-fdx, fdz)) : d.getYaw();
        double rad = Math.toRadians(facingYaw);
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        double rx = Math.cos(rad), rz = Math.sin(rad);

        int index = 0;
        for (UUID botId : new ArrayList<>(march.bots.keySet())) {
            BotMarch bm = march.bots.get(botId);
            Player bot = Bukkit.getPlayer(botId);
            if (bot == null || !bot.isOnline() || bot.isDead()) continue;

            Formations.Offset off = index < offsets.length
                    ? offsets[index]
                    : (offsets.length > 0 ? offsets[offsets.length - 1] : new Formations.Offset(0, 0));
            index++;

            Location target = new Location(d.getWorld(),
                    v.getX() + fx * off.along() + rx * off.across(),
                    v.getY(),
                    v.getZ() + fz * off.along() + rz * off.across(),
                    (float) facingYaw, 0f);
            moveBot(bot, bm, target, march, speed);
        }
    }

    private void moveBot(Player bot, BotMarch bm, Location target, RallyMarch march, double speed) {
        boolean inWater = isInWater(bot);
        if (inWater && bm.boat == null) {
            bm.boat = spawnBoat(bot);
        } else if (!inWater && bm.boat != null) {
            cleanupBoat(bm);
        }

        if (bm.boat != null && bm.boat.isValid()) {
            boatMoveTo(bm.boat, target);
        } else {
            double distSq = bot.getLocation().distanceSquared(target);
            if (distSq > 400) {
                if (Collide.chunkLoaded(target)) bot.teleport(target);
            } else {
                Location next = mover.step(bot, bot.getLocation(), target, speed, 0.6, false, bm.moveState);
                if (next != null && Collide.chunkLoaded(next)) bot.teleport(next);
            }
            bot.setFallDistance(0f);
        }

        Location eye = bot.getEyeLocation();
        Vector toDest = march.destination.toVector().subtract(eye.toVector());
        if (toDest.lengthSquared() > 0.01) {
            Location look = bot.getLocation().clone();
            look.setDirection(toDest);
            bot.setRotation(look.getYaw(), look.getPitch());
        }
        bm.lastDistanceSq = bot.getLocation().distanceSquared(target);
    }

    private boolean isInWater(Player bot) {
        if (bot.isInsideVehicle() && bot.getVehicle() instanceof Boat) {
            Block below = bot.getVehicle().getLocation().clone().add(0, -1, 0).getBlock();
            return below.isLiquid();
        }
        Location loc = bot.getLocation();
        return loc.getBlock().isLiquid() || loc.clone().add(0, -1, 0).getBlock().isLiquid();
    }

    private Entity spawnBoat(Player bot) {
        try {
            Location loc = bot.getLocation();
            Entity boat = loc.getWorld().spawnEntity(loc, EntityType.OAK_BOAT);
            boat.setPersistent(false);
            boat.setInvulnerable(true);
            boat.addPassenger(bot);
            return boat;
        } catch (Throwable t) {
            plugin.getLogger().warning("Rally boat spawn failed: " + t.getMessage());
            return null;
        }
    }

    private void boatMoveTo(Entity boat, Location target) {
        Location now = boat.getLocation();
        double dx = target.getX() - now.getX();
        double dy = target.getY() - now.getY();
        double dz = target.getZ() - now.getZ();
        double horizDist = Math.sqrt(dx * dx + dz * dz);

        if (horizDist > 18 || Math.abs(dy) > 8) {
            boat.teleport(target, new io.papermc.paper.entity.TeleportFlag[]{
                    io.papermc.paper.entity.TeleportFlag.EntityState.RETAIN_PASSENGERS});
            boat.setVelocity(new Vector(0, 0, 0));
            return;
        }

        float desiredYaw = horizDist > 0.35 ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : target.getYaw();
        boat.setRotation(approachYaw(now.getYaw(), desiredYaw, 16.0f), 0f);

        Vector curVel = boat.getVelocity();
        double maxSpeed = 0.42;
        double vx = horizDist > 0.20 ? (dx / horizDist) * Math.min(maxSpeed, horizDist * 0.24) : 0.0;
        double vz = horizDist > 0.20 ? (dz / horizDist) * Math.min(maxSpeed, horizDist * 0.24) : 0.0;
        boat.setVelocity(new Vector(curVel.getX() * 0.35 + vx * 0.65, curVel.getY(), curVel.getZ() * 0.35 + vz * 0.65));
    }

    private static float approachYaw(float current, float target, float maxStep) {
        float diff = (target - current + 540f) % 360f - 180f;
        if (Math.abs(diff) <= maxStep) return target;
        return current + Math.signum(diff) * maxStep;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        for (RallyMarch m : new ArrayList<>(marches.values())) {
            BotMarch bm = m.bots.remove(id);
            cleanupBoat(bm);
        }
    }

    List<String> complete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            for (String s : new String[]{"create", "delete", "list", "info", "goto", "stop", "horn"}) {
                if (s.startsWith(p)) out.add(s);
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("delete") || sub.equals("info") || sub.equals("goto") || sub.equals("horn"))) {
            String p = args[1].toLowerCase(Locale.ROOT);
            for (String name : points.keySet()) if (name.startsWith(p)) out.add(name);
            return out;
        }
        if (args.length == 3 && (sub.equals("goto") || sub.equals("horn") || sub.equals("stop"))) {
            String p = args[2].toLowerCase(Locale.ROOT);
            if ("all".startsWith(p)) out.add("all");
            PvPBotApi api = api("rally tab");
            if (api != null) {
                try {
                    for (String f : api.factionNames()) if (f.toLowerCase(Locale.ROOT).startsWith(p)) out.add(f);
                } catch (Exception ignored) {}
            }
        }
        return out;
    }

    private static String color(String msg) { return ChatColor.translateAlternateColorCodes('&', msg); }
    private void msg(CommandSender sender, String text) { if (sender != null) sender.sendMessage(color(text)); }
}