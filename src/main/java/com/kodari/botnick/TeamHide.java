package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.World;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class TeamHide implements Listener {

    private static final class SavedState {
        final Object botObject;
        final String faction;
        final UUID previousTargetId;
        final boolean invisible;
        final boolean canPickupItems;
        final ItemStack[] armor;
        final Mover.State moveState = new Mover.State();

        SavedState(Object botObject, String faction, UUID previousTargetId,
                   boolean invisible, boolean canPickupItems, ItemStack[] armor) {
            this.botObject = botObject;
            this.faction = faction;
            this.previousTargetId = previousTargetId;
            this.invisible = invisible;
            this.canPickupItems = canPickupItems;
            this.armor = armor.clone();
        }
    }

    private final BotNick plugin;
    private final PvPBotApi api;
    private final Mover mover;
    private final NamespacedKey hornTargetKey;
    private final NamespacedKey hornFactionKey;
    private BukkitTask hornCircleTask;
    private BukkitTask targetGuardTask;
    private final Map<UUID, SavedState> hidden = new LinkedHashMap<>();
    private final Map<UUID, Set<UUID>> hiddenFromViewers = new HashMap<>();
    private final Set<String> pendingFactions = new HashSet<>();
    private final Map<UUID, ItemStack[]> hornArmor = new HashMap<>();
    private final Map<UUID, ItemStack[]> pendingArmorRestores = new HashMap<>();
    private final Map<UUID, Boolean> hornInvisibility = new HashMap<>();
    private Player target;
    private BukkitTask approachTask;

    TeamHide(BotNick plugin, PvPBotApi api) {
        this.plugin = plugin;
        this.api = api;
        this.mover = new Mover(plugin);
        this.hornTargetKey = new NamespacedKey(plugin, "teamhide_horn_target");
        this.hornFactionKey = new NamespacedKey(plugin, "teamhide_horn_faction");
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        targetGuardTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (hidden.isEmpty() && hornArmor.isEmpty()) return;
            if (api == null) return;
            try {
                for (String faction : api.factionNames()) {
                    for (Object bot : api.bots(faction)) {
                        try {
                            UUID id = api.uuid(bot);
                            if (id == null) continue;
                            if (!hidden.containsKey(id) && !hornArmor.containsKey(id)) continue;
                            Player forced = api.forcedTarget(bot);
                            if (forced != null) api.setForcedTarget(bot, null);
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
        }, 2L, 2L);
    }

    boolean isHidden(UUID id) {
        return id != null && (hidden.containsKey(id) || hornArmor.containsKey(id));
    }

    List<String> complete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 0) return out;
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String sub : List.of("horn", "attack", "cancel", "stop", "reveal", "status")) {
                if (sub.startsWith(last)) out.add(sub);
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(last)) out.add(p.getName());
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("horn") || sub.equals("attack"))) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(last)) out.add(p.getName());
            }
        }
        if (api != null) {
            try {
                for (String faction : api.factionNames()) {
                    if (faction.toLowerCase(Locale.ROOT).startsWith(last)) out.add(faction);
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    boolean command(CommandSender sender, String[] args) {
        if (api == null) {
            sender.sendMessage(color("&cPvPBot API unavailable; TeamHide disabled."));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(color("&e/teamhide <player> [faction] | horn [player] [faction] | attack [player] | cancel | status"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("horn")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(color("&cOnly players can receive TeamHide Horn."));
                return true;
            }
            Player player = (Player) sender;
            Player linked = null;
            String factionArg = null;
            if (args.length >= 2) {
                Player maybePlayer = Bukkit.getPlayerExact(args[1]);
                if (maybePlayer != null && maybePlayer.isOnline()) {
                    linked = maybePlayer;
                    if (args.length >= 3) factionArg = args[2];
                } else {
                    factionArg = args[1];
                }
            }
            giveHorn(player, linked, factionArg);
            return true;
        }
        if (sub.equals("attack")) {
            Player chosen = null;
            if (args.length >= 2) {
                chosen = Bukkit.getPlayerExact(args[1]);
                if (chosen == null || !chosen.isOnline()) {
                    sender.sendMessage(color("&cPlayer not found: " + args[1]));
                    return true;
                }
            }
            attack(sender, chosen);
            return true;
        }
        if (sub.equals("cancel") || sub.equals("stop") || sub.equals("reveal")) {
            cancel(sender);
            return true;
        }
        if (sub.equals("status")) {
            sender.sendMessage(color("&eTeamHide: &f" + hidden.size() + " &ehidden"
                    + (target != null ? " &7| target=&f" + target.getName() : "")
                    + (!pendingFactions.isEmpty() ? " &7| pending=&f" + String.join(",", pendingFactions) : "")));
            return true;
        }

        Player found = Bukkit.getPlayerExact(args[0]);
        if (found == null || !found.isOnline()) {
            sender.sendMessage(color("&cPlayer not found: " + args[0]));
            return true;
        }
        String factionArg = args.length >= 2 ? args[1] : null;
        hideForTarget(sender, found, factionArg);
        return true;
    }

    private void giveHorn(Player player, Player linked, String factionArg) {
        ItemStack horn = new ItemStack(Material.GOAT_HORN);
        ItemMeta meta = horn.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color("&6&lTeamHide Ambush Horn"));
            List<String> lore = new ArrayList<>();
            lore.add(color("&7Right-click to cloak/circle or reveal ambush"));
            if (linked != null) lore.add(color("&8Target: &f" + linked.getName()));
            if (factionArg != null && !factionArg.isBlank()) lore.add(color("&8Faction: &f" + factionArg));
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(hornTargetKey, PersistentDataType.STRING,
                    linked != null ? linked.getUniqueId().toString() : "");
            meta.getPersistentDataContainer().set(hornFactionKey, PersistentDataType.STRING,
                    factionArg != null ? factionArg : "");
            horn.setItemMeta(meta);
        }
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(horn);
        for (ItemStack item : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }
        player.sendMessage(color("&aGiven TeamHide Horn"
                + (linked != null ? " &7(target: &f" + linked.getName() + "&7)" : "")
                + (factionArg != null && !factionArg.isBlank() ? " &7(faction: &f" + factionArg + "&7)" : "")));
    }

    private void hideForTarget(CommandSender sender, Player targetPlayer, String factionFilter) {
        this.target = targetPlayer;
        pendingFactions.clear();
        if (factionFilter != null && !factionFilter.isBlank() && !factionFilter.equalsIgnoreCase("all")) {
            pendingFactions.add(factionFilter.toLowerCase(Locale.ROOT));
        }

        int count = 0;
        for (Map.Entry<String, Object> entry : safeBotsWithFaction()) {
            String faction = entry.getKey();
            Object bot = entry.getValue();
            UUID id;
            Player botPlayer;
            try {
                id = api.uuid(bot);
                botPlayer = api.player(bot);
            } catch (Exception ex) {
                continue;
            }
            if (id == null || botPlayer == null || !botPlayer.isOnline()) continue;
            if (!matchesFactionFilter(faction)) continue;

            if (!hidden.containsKey(id)) {
                Player prevTarget = safeForcedTarget(bot);
                ItemStack[] armor = snapshotArmor(botPlayer);
                hidden.put(id, new SavedState(
                        bot,
                        faction,
                        prevTarget != null ? prevTarget.getUniqueId() : null,
                        botPlayer.isInvisible(),
                        botPlayer.getCanPickupItems(),
                        armor
                ));
            }
            applyCloak(bot, botPlayer, targetPlayer);
            count++;
        }

        startApproach(targetPlayer);
        sender.sendMessage(color("&aTeamHide cloaked &f" + count + " &abot(s) for ambush on &f" + targetPlayer.getName() + "&a."));
    }

    private void applyCloak(Object bot, Player botPlayer, Player viewer) {
        try { api.setForcedTarget(bot, null); } catch (Throwable ignored) {}
        botPlayer.setInvisible(true);
        botPlayer.setCanPickupItems(false);
        clearArmor(botPlayer);

        if (viewer != null && viewer.isOnline()) {
            viewer.hidePlayer(plugin, botPlayer);
            hiddenFromViewers.computeIfAbsent(botPlayer.getUniqueId(), k -> new HashSet<>()).add(viewer.getUniqueId());
        }
    }

    private void startApproach(Player targetPlayer) {
        stopApproach();
        approachTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (hidden.isEmpty() || targetPlayer == null || !targetPlayer.isOnline() || targetPlayer.isDead()) {
                stopApproach();
                return;
            }
            World world = targetPlayer.getWorld();
            Location center = targetPlayer.getLocation();
            List<Map.Entry<UUID, SavedState>> entries = new ArrayList<>(hidden.entrySet());
            int total = Math.max(1, entries.size());

            for (int i = 0; i < entries.size(); i++) {
                UUID id = entries.get(i).getKey();
                SavedState state = entries.get(i).getValue();
                Player botPlayer = Bukkit.getPlayer(id);
                if (botPlayer == null || !botPlayer.isOnline() || botPlayer.isDead()) continue;
                if (botPlayer.getWorld() != world) continue;

                try { api.setForcedTarget(state.botObject, null); } catch (Throwable ignored) {}

                double angle = (Math.PI * 2.0 * i) / total;
                double radius = 6.5;
                Location desired = new Location(
                        world,
                        center.getX() + Math.cos(angle) * radius,
                        center.getY(),
                        center.getZ() + Math.sin(angle) * radius
                );
                Location next = mover.step(botPlayer, botPlayer.getLocation(), desired, 0.32, 0.6, false, state.moveState, targetPlayer.getEyeLocation());
                if (next != null) {
                    try {
                        api.teleport(state.botObject, next);
                    } catch (Throwable ignored) {
                        botPlayer.teleport(next);
                    }
                }
            }
        }, 4L, 4L);
    }

    private void stopApproach() {
        if (approachTask != null) {
            approachTask.cancel();
            approachTask = null;
        }
    }

    private void attack(CommandSender sender, Player overrideTarget) {
        Player atkTarget = overrideTarget != null ? overrideTarget : this.target;
        stopApproach();
        stopHornCircle();

        int revealed = 0;
        for (Map.Entry<UUID, SavedState> entry : new ArrayList<>(hidden.entrySet())) {
            UUID id = entry.getKey();
            SavedState state = entry.getValue();
            Player botPlayer = Bukkit.getPlayer(id);
            restoreBotVisuals(id, state, botPlayer);
            if (botPlayer != null && botPlayer.isOnline() && atkTarget != null && atkTarget.isOnline()) {
                try {
                    api.setForcedTarget(state.botObject, atkTarget);
                } catch (Throwable ignored) {}
            }
            revealed++;
        }
        hidden.clear();
        pendingFactions.clear();
        this.target = null;

        if (sender != null) {
            sender.sendMessage(color("&cTeamHide revealed &f" + revealed + " &abot(s)"
                    + (atkTarget != null ? " &cattacking &f" + atkTarget.getName() : "") + "&c!"));
        }
    }

    private void cancel(CommandSender sender) {
        stopApproach();
        stopHornCircle();
        int restored = 0;
        for (Map.Entry<UUID, SavedState> entry : new ArrayList<>(hidden.entrySet())) {
            restoreBotVisuals(entry.getKey(), entry.getValue(), Bukkit.getPlayer(entry.getKey()));
            restored++;
        }
        hidden.clear();
        pendingFactions.clear();
        target = null;
        if (sender != null) {
            sender.sendMessage(color("&eTeamHide cancelled; restored &f" + restored + " &abot(s)."));
        }
    }

    private void restoreBotVisuals(UUID id, SavedState state, Player botPlayer) {
        Set<UUID> viewers = hiddenFromViewers.remove(id);
        if (botPlayer != null && botPlayer.isOnline()) {
            botPlayer.setInvisible(state.invisible);
            botPlayer.setCanPickupItems(state.canPickupItems);
            restoreArmor(botPlayer, state.armor);
            if (viewers != null) {
                for (UUID viewerId : viewers) {
                    Player viewer = Bukkit.getPlayer(viewerId);
                    if (viewer != null && viewer.isOnline()) {
                        viewer.showPlayer(plugin, botPlayer);
                    }
                }
            }
        } else if (state.armor != null) {
            pendingArmorRestores.put(id, state.armor.clone());
        }
        try {
            api.setForcedTarget(state.botObject, null);
        } catch (Throwable ignored) {}
    }

    private void stopHornCircle() {
        if (hornCircleTask != null) {
            hornCircleTask.cancel();
            hornCircleTask = null;
        }
        for (Map.Entry<UUID, ItemStack[]> entry : new ArrayList<>(hornArmor.entrySet())) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null && p.isOnline()) {
                restoreArmor(p, entry.getValue());
                Boolean prevInvis = hornInvisibility.remove(entry.getKey());
                if (prevInvis != null) p.setInvisible(prevInvis);
            }
        }
        hornArmor.clear();
        hornInvisibility.clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onHornUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.GOAT_HORN) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.getPersistentDataContainer().has(hornTargetKey, PersistentDataType.STRING)) return;

        event.setCancelled(true);
        Player user = event.getPlayer();

        if (!hidden.isEmpty() || hornCircleTask != null) {
            String targetStr = meta.getPersistentDataContainer().get(hornTargetKey, PersistentDataType.STRING);
            Player override = null;
            if (targetStr != null && !targetStr.isBlank()) {
                try { override = Bukkit.getPlayer(UUID.fromString(targetStr)); } catch (IllegalArgumentException ignored) {}
            }
            attack(user, override);
            return;
        }

        String targetStr = meta.getPersistentDataContainer().get(hornTargetKey, PersistentDataType.STRING);
        String factionStr = meta.getPersistentDataContainer().get(hornFactionKey, PersistentDataType.STRING);
        Player chosen = null;
        if (targetStr != null && !targetStr.isBlank()) {
            try { chosen = Bukkit.getPlayer(UUID.fromString(targetStr)); } catch (IllegalArgumentException ignored) {}
        }
        if (chosen == null) chosen = user;
        hideForTarget(user, chosen, factionStr);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null) return;
        if (hidden.containsKey(attacker.getUniqueId())) {
            event.setCancelled(true);
            event.setDamage(0.0);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();

        ItemStack[] pending = pendingArmorRestores.remove(id);
        if (pending != null) {
            restoreArmor(player, pending);
        }

        for (Map.Entry<UUID, Set<UUID>> entry : hiddenFromViewers.entrySet()) {
            if (entry.getValue().contains(id)) {
                Player hiddenBot = Bukkit.getPlayer(entry.getKey());
                if (hiddenBot != null && hiddenBot.isOnline()) {
                    player.hidePlayer(plugin, hiddenBot);
                }
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        hiddenFromViewers.values().forEach(set -> set.remove(id));
        if (target != null && target.getUniqueId().equals(id)) {
            cancel(null);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();
        SavedState removed = hidden.remove(id);
        if (removed != null) {
            hiddenFromViewers.remove(id);
        }
        if (target != null && target.getUniqueId().equals(id)) {
            cancel(null);
        }
    }

    void shutdown() {
        stopApproach();
        stopHornCircle();
        for (Map.Entry<UUID, SavedState> entry : new ArrayList<>(hidden.entrySet())) {
            restoreBotVisuals(entry.getKey(), entry.getValue(), Bukkit.getPlayer(entry.getKey()));
        }
        hidden.clear();
        hiddenFromViewers.clear();
        pendingFactions.clear();
        target = null;
        if (targetGuardTask != null) {
            targetGuardTask.cancel();
            targetGuardTask = null;
        }
    }

    private boolean matchesFactionFilter(String faction) {
        if (pendingFactions.isEmpty()) return true;
        if (faction == null) return false;
        return pendingFactions.contains(faction.toLowerCase(Locale.ROOT));
    }

    private List<Map.Entry<String, Object>> safeBotsWithFaction() {
        List<Map.Entry<String, Object>> out = new ArrayList<>();
        if (api == null) return out;
        try {
            for (String faction : api.factionNames()) {
                List<Object> bots = api.bots(faction);
                if (bots == null) continue;
                for (Object bot : bots) {
                    out.add(Map.entry(faction, bot));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private Player safeForcedTarget(Object bot) {
        try {
            return api.forcedTarget(bot);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Player resolveAttacker(org.bukkit.entity.Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    private ItemStack[] snapshotArmor(Player player) {
        ItemStack[] inv = player.getInventory().getArmorContents();
        ItemStack[] copy = new ItemStack[inv.length];
        for (int i = 0; i < inv.length; i++) {
            copy[i] = inv[i] != null ? inv[i].clone() : null;
        }
        return copy;
    }

    private void clearArmor(Player player) {
        player.getInventory().setArmorContents(new ItemStack[4]);
    }

    private void restoreArmor(Player player, ItemStack[] armor) {
        if (armor == null) return;
        ItemStack[] copy = new ItemStack[4];
        for (int i = 0; i < Math.min(4, armor.length); i++) {
            copy[i] = armor[i] != null ? armor[i].clone() : null;
        }
        player.getInventory().setArmorContents(copy);
    }

    private static String color(String msg) {
        return ChatColor.translateAlternateColorCodes('&', msg);
    }
}