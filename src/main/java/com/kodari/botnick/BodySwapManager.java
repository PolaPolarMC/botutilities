package com.kodari.botnick;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class BodySwapManager implements Listener {

    private static final class SwapSnapshot {
        final UUID playerId;
        final UUID botId;
        final boolean nativeBot;
        final int playerHeldSlot;
        final int botHeldSlot;
        final Location playerOrigLoc;
        final Location botOrigLoc;
        final ItemStack[] playerContents;
        final ItemStack[] playerArmor;
        final ItemStack playerOffhand;
        final Collection<PotionEffect> playerEffects;
        final String playerOrigNick;
        final Component playerOrigDisplay;
        final Component playerOrigTab;
        final ProfileProperty playerOrigSkin;
        final ItemStack[] botContents;
        final ItemStack[] botArmor;
        final ItemStack botOffhand;
        final String botOrigName;
        final String botOrigNick;
        final Component botOrigDisplay;
        final Component botOrigTab;
        final ProfileProperty botOrigSkin;

        SwapSnapshot(UUID playerId, UUID botId, boolean nativeBot, int playerHeldSlot, int botHeldSlot,
                     Location playerOrigLoc, Location botOrigLoc,
                     ItemStack[] playerContents, ItemStack[] playerArmor, ItemStack playerOffhand,
                     Collection<PotionEffect> playerEffects,
                     String playerOrigNick, Component playerOrigDisplay, Component playerOrigTab, ProfileProperty playerOrigSkin,
                     ItemStack[] botContents, ItemStack[] botArmor, ItemStack botOffhand,
                     String botOrigName, String botOrigNick, Component botOrigDisplay, Component botOrigTab, ProfileProperty botOrigSkin) {
            this.playerId = playerId;
            this.botId = botId;
            this.nativeBot = nativeBot;
            this.playerHeldSlot = playerHeldSlot;
            this.botHeldSlot = botHeldSlot;
            this.playerOrigLoc = playerOrigLoc;
            this.botOrigLoc = botOrigLoc;
            this.playerContents = playerContents;
            this.playerArmor = playerArmor;
            this.playerOffhand = playerOffhand;
            this.playerEffects = playerEffects;
            this.playerOrigNick = playerOrigNick;
            this.playerOrigDisplay = playerOrigDisplay;
            this.playerOrigTab = playerOrigTab;
            this.playerOrigSkin = playerOrigSkin;
            this.botContents = botContents;
            this.botArmor = botArmor;
            this.botOffhand = botOffhand;
            this.botOrigName = botOrigName;
            this.botOrigNick = botOrigNick;
            this.botOrigDisplay = botOrigDisplay;
            this.botOrigTab = botOrigTab;
            this.botOrigSkin = botOrigSkin;
        }
    }

    private final BotNick plugin;
    private final NativePvPBots nativeBots;
    private final Map<UUID, SwapSnapshot> activeSwaps = new HashMap<>();

    BodySwapManager(BotNick plugin, NativePvPBots nativeBots) {
        this.plugin = plugin;
        this.nativeBots = nativeBots;
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private static ProfileProperty extractTexture(PlayerProfile profile) {
        if (profile == null) return null;
        for (ProfileProperty prop : profile.getProperties()) {
            if ("textures".equals(prop.getName())) {
                return new ProfileProperty("textures", prop.getValue(), prop.getSignature());
            }
        }
        return null;
    }

    private static void applyTexture(Player player, ProfileProperty prop) {
        if (player == null || prop == null) return;
        PlayerProfile profile = player.getPlayerProfile();
        profile.removeProperty("textures");
        profile.setProperty(new ProfileProperty("textures", prop.getValue(), prop.getSignature()));
        player.setPlayerProfile(profile);
    }

    private static ItemStack[] cloneArray(ItemStack[] src) {
        if (src == null) return new ItemStack[0];
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            out[i] = src[i] != null ? src[i].clone() : null;
        }
        return out;
    }

    private Player findBotPlayer(String query) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!plugin.isBotEntity(p)) continue;
            if (p.getName().equalsIgnoreCase(query)
                    || plugin.currentNickOf(p).equalsIgnoreCase(query)
                    || plugin.originalNameOf(p).equalsIgnoreCase(query)) {
                return p;
            }
        }
        return null;
    }

    private boolean isBotReserved(UUID botId) {
        if (botId == null) return false;
        for (SwapSnapshot snapshot : activeSwaps.values()) {
            if (botId.equals(snapshot.botId)) return true;
        }
        return false;
    }

    private NativePvPBots.BotUnit findNativeBot(String query) {
        if (nativeBots == null) return null;
        for (NativePvPBots.BotUnit u : nativeBots.allBots()) {
            if (!u.body.isValid() || u.body.isDead()) continue;
            if (u.name.equalsIgnoreCase(query) || u.faction.equalsIgnoreCase(query)) {
                return u;
            }
        }
        return null;
    }

    boolean swapBodies(Player targetPlayer, String botQuery, CommandSender feedback) {
        if (targetPlayer == null || !targetPlayer.isOnline()) {
            if (feedback != null) msg(feedback, "&cTarget player is offline.");
            return false;
        }
        if (activeSwaps.containsKey(targetPlayer.getUniqueId()) || isBotReserved(targetPlayer.getUniqueId())) {
            if (feedback != null) msg(feedback, "&c" + targetPlayer.getName() + " is already participating in a body swap. Use swapback first.");
            return false;
        }

        Player botPlayer = findBotPlayer(botQuery);
        if (botPlayer != null && botPlayer.isOnline()) {
            if (targetPlayer.getUniqueId().equals(botPlayer.getUniqueId()) || isBotReserved(botPlayer.getUniqueId())
                    || activeSwaps.containsKey(botPlayer.getUniqueId())) {
                if (feedback != null) msg(feedback, "&cThat bot already participates in another body swap.");
                return false;
            }
            if (plugin.isInventoryActionLocked(targetPlayer) || plugin.isInventoryActionLocked(botPlayer)) {
                plugin.runWhenInventoryUnlocked(targetPlayer, () -> plugin.runWhenInventoryUnlocked(botPlayer,
                        () -> swapBodies(targetPlayer, botQuery, feedback)));
                if (feedback != null) msg(feedback, "&eBody swap queued until active item use finishes.");
                return true;
            }
            Location pLoc = targetPlayer.getLocation().clone();
            Location bLoc = botPlayer.getLocation().clone();
            int pHeldSlot = targetPlayer.getInventory().getHeldItemSlot();
            int bHeldSlot = botPlayer.getInventory().getHeldItemSlot();

            ItemStack[] pInv = cloneArray(targetPlayer.getInventory().getStorageContents());
            ItemStack[] pArmor = cloneArray(targetPlayer.getInventory().getArmorContents());
            ItemStack pOff = targetPlayer.getInventory().getItemInOffHand() != null ? targetPlayer.getInventory().getItemInOffHand().clone() : null;
            Collection<PotionEffect> pEffects = new ArrayList<>(targetPlayer.getActivePotionEffects());

            String pNick = plugin.currentNickOf(targetPlayer);
            Component pDisp = targetPlayer.displayName();
            Component pTab = targetPlayer.playerListName();
            ProfileProperty pSkin = extractTexture(targetPlayer.getPlayerProfile());

            ItemStack[] bInv = cloneArray(botPlayer.getInventory().getStorageContents());
            ItemStack[] bArmor = cloneArray(botPlayer.getInventory().getArmorContents());
            ItemStack bOff = botPlayer.getInventory().getItemInOffHand() != null ? botPlayer.getInventory().getItemInOffHand().clone() : null;

            String bOrig = plugin.originalNameOf(botPlayer);
            String bNick = plugin.currentNickOf(botPlayer);
            Component bDisp = botPlayer.displayName();
            Component bTab = botPlayer.playerListName();
            ProfileProperty bSkin = extractTexture(botPlayer.getPlayerProfile());

            SwapSnapshot snap = new SwapSnapshot(
                    targetPlayer.getUniqueId(), botPlayer.getUniqueId(), false, pHeldSlot, bHeldSlot,
                    pLoc, bLoc, pInv, pArmor, pOff, pEffects, pNick, pDisp, pTab, pSkin,
                    bInv, bArmor, bOff, bOrig, bNick, bDisp, bTab, bSkin
            );
            activeSwaps.put(targetPlayer.getUniqueId(), snap);
            plugin.markSwapped(targetPlayer.getUniqueId(), true);

            // Swap inventories, gear, offhand, nicks, skins, and positions
            targetPlayer.getInventory().setStorageContents(cloneArray(bInv));
            targetPlayer.getInventory().setArmorContents(cloneArray(bArmor));
            targetPlayer.getInventory().setItemInOffHand(bOff != null ? bOff.clone() : null);

            botPlayer.getInventory().setStorageContents(cloneArray(pInv));
            botPlayer.getInventory().setArmorContents(cloneArray(pArmor));
            botPlayer.getInventory().setItemInOffHand(pOff != null ? pOff.clone() : null);
            targetPlayer.getInventory().setHeldItemSlot(bHeldSlot);
            botPlayer.getInventory().setHeldItemSlot(pHeldSlot);

            plugin.setCustomNickAndSkin(targetPlayer, bNick, bSkin);
            plugin.setCustomNickAndSkin(botPlayer, pNick, pSkin);

            if (Collide.chunkLoaded(bLoc)) targetPlayer.teleport(bLoc);
            if (Collide.chunkLoaded(pLoc)) botPlayer.teleport(pLoc);

            if (feedback != null) {
                msg(feedback, "&aSwapped bodies between &f" + targetPlayer.getName() + " &aand bot &f" + bNick + "&a (gear, loot, nick & skin swapped).");
            }
            return true;
        }

        NativePvPBots.BotUnit nb = findNativeBot(botQuery);
        if (nb != null && nb.body.isValid() && !nb.body.isDead()) {
            if (targetPlayer.getUniqueId().equals(nb.id) || isBotReserved(nb.id) || activeSwaps.containsKey(nb.id)) {
                if (feedback != null) msg(feedback, "&cThat native bot already participates in another body swap.");
                return false;
            }
            if (plugin.isInventoryActionLocked(targetPlayer)) {
                plugin.runWhenInventoryUnlocked(targetPlayer, () -> swapBodies(targetPlayer, botQuery, feedback));
                if (feedback != null) msg(feedback, "&eBody swap queued until active item use finishes.");
                return true;
            }
            Location pLoc = targetPlayer.getLocation().clone();
            Location bLoc = nb.body.getLocation().clone();
            int pHeldSlot = targetPlayer.getInventory().getHeldItemSlot();

            ItemStack[] pInv = cloneArray(targetPlayer.getInventory().getStorageContents());
            ItemStack[] pArmor = cloneArray(targetPlayer.getInventory().getArmorContents());
            ItemStack pOff = targetPlayer.getInventory().getItemInOffHand() != null ? targetPlayer.getInventory().getItemInOffHand().clone() : null;
            Collection<PotionEffect> pEffects = new ArrayList<>(targetPlayer.getActivePotionEffects());

            String pNick = plugin.currentNickOf(targetPlayer);
            Component pDisp = targetPlayer.displayName();
            Component pTab = targetPlayer.playerListName();
            ProfileProperty pSkin = extractTexture(targetPlayer.getPlayerProfile());

            EntityEquipment eq = nb.body.getEquipment();
            ItemStack[] bArmor = eq != null ? new ItemStack[]{
                    eq.getBoots() != null ? eq.getBoots().clone() : null,
                    eq.getLeggings() != null ? eq.getLeggings().clone() : null,
                    eq.getChestplate() != null ? eq.getChestplate().clone() : null,
                    eq.getHelmet() != null ? eq.getHelmet().clone() : null
            } : new ItemStack[4];
            ItemStack bHand = eq != null && eq.getItemInMainHand() != null ? eq.getItemInMainHand().clone() : null;
            ItemStack bOff = eq != null && eq.getItemInOffHand() != null ? eq.getItemInOffHand().clone() : null;
            // Native PvP bots are ArmorStands: they have equipment slots, not a storage inventory.
            // Preserve only their equipped main-hand item as the borrowed hotbar item.
            ItemStack[] bInv = new ItemStack[]{bHand != null ? bHand.clone() : null};
            int heldSlot = targetPlayer.getInventory().getHeldItemSlot();

            SwapSnapshot snap = new SwapSnapshot(
                    targetPlayer.getUniqueId(), nb.id, true, pHeldSlot, 0,
                    pLoc, bLoc, pInv, pArmor, pOff, pEffects, pNick, pDisp, pTab, pSkin,
                    bInv, bArmor, bOff, nb.name, nb.name, Component.text(nb.name), Component.text(nb.name), null
            );
            activeSwaps.put(targetPlayer.getUniqueId(), snap);
            plugin.markSwapped(targetPlayer.getUniqueId(), true);

            ItemStack[] borrowedContents = cloneArray(pInv);
            if (heldSlot >= 0 && heldSlot < borrowedContents.length) {
                borrowedContents[heldSlot] = bHand != null ? bHand.clone() : null;
            }
            targetPlayer.getInventory().setStorageContents(borrowedContents);
            targetPlayer.getInventory().setArmorContents(cloneArray(bArmor));
            targetPlayer.getInventory().setItemInOffHand(bOff != null ? bOff.clone() : null);
            plugin.setCustomNickAndSkin(targetPlayer, nb.name, null);

            if (eq != null) {
                eq.setArmorContents(cloneArray(pArmor));
                ItemStack playerHeld = heldSlot >= 0 && heldSlot < pInv.length ? pInv[heldSlot] : null;
                eq.setItemInMainHand(playerHeld != null ? playerHeld.clone() : null);
                eq.setItemInOffHand(pOff != null ? pOff.clone() : null);
            }
            nb.body.setCustomName(ChatColor.translateAlternateColorCodes('&', pNick));

            if (Collide.chunkLoaded(bLoc)) targetPlayer.teleport(bLoc);
            if (Collide.chunkLoaded(pLoc)) nb.body.teleport(pLoc);

            if (feedback != null) {
                msg(feedback, "&aSwapped gear, held item, nick, and skin between &f" + targetPlayer.getName() + " &aand native bot &f" + nb.name + "&a (player keeps remaining inventory).");
            }
            return true;
        }

        if (feedback != null) {
            msg(feedback, "&cNo matching bot found for &f" + botQuery);
        }
        return false;
    }

    boolean swapBack(Player targetPlayer, CommandSender feedback) {
        return swapBack(targetPlayer, feedback, false);
    }

    private boolean swapBack(Player targetPlayer, CommandSender feedback, boolean force) {
        if (targetPlayer == null) return false;
        SwapSnapshot snap = activeSwaps.get(targetPlayer.getUniqueId());
        if (snap == null) {
            if (feedback != null) msg(feedback, "&c" + targetPlayer.getName() + " is not currently in a body swap.");
            return false;
        }
        if (!targetPlayer.isOnline()) return false;
        Player queuedBot = snap.nativeBot ? null : Bukkit.getPlayer(snap.botId);
        if (!force && (plugin.isInventoryActionLocked(targetPlayer)
                || (queuedBot != null && plugin.isInventoryActionLocked(queuedBot)))) {
            plugin.runWhenInventoryUnlocked(targetPlayer, () -> {
                if (queuedBot == null) swapBack(targetPlayer, feedback);
                else plugin.runWhenInventoryUnlocked(queuedBot, () -> swapBack(targetPlayer, feedback));
            });
            if (feedback != null) msg(feedback, "&eBody swap restore queued until active item use finishes.");
            return true;
        }

        if (targetPlayer.isOnline()) {
            targetPlayer.getInventory().setStorageContents(cloneArray(snap.playerContents));
            targetPlayer.getInventory().setArmorContents(cloneArray(snap.playerArmor));
            targetPlayer.getInventory().setItemInOffHand(snap.playerOffhand != null ? snap.playerOffhand.clone() : null);
            targetPlayer.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, snap.playerHeldSlot)));
            for (PotionEffect effect : snap.playerEffects) targetPlayer.addPotionEffect(effect);
            plugin.setCustomNickAndSkin(targetPlayer, snap.playerOrigNick, snap.playerOrigSkin);
            if (snap.playerOrigDisplay != null) targetPlayer.displayName(snap.playerOrigDisplay);
            if (snap.playerOrigTab != null) targetPlayer.playerListName(snap.playerOrigTab);
            if (snap.playerOrigLoc != null && snap.playerOrigLoc.getWorld() != null) {
                if (Collide.chunkLoaded(snap.playerOrigLoc)) targetPlayer.teleport(snap.playerOrigLoc);
            }
        }

        if (!snap.nativeBot) {
            Player botPlayer = Bukkit.getPlayer(snap.botId);
            if (botPlayer != null && botPlayer.isOnline()) {
                botPlayer.getInventory().setStorageContents(cloneArray(snap.botContents));
                botPlayer.getInventory().setArmorContents(cloneArray(snap.botArmor));
                botPlayer.getInventory().setItemInOffHand(snap.botOffhand != null ? snap.botOffhand.clone() : null);
                botPlayer.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, snap.botHeldSlot)));
                plugin.setCustomNickAndSkin(botPlayer, snap.botOrigNick, snap.botOrigSkin);
                if (snap.botOrigDisplay != null) botPlayer.displayName(snap.botOrigDisplay);
                if (snap.botOrigTab != null) botPlayer.playerListName(snap.botOrigTab);
                if (snap.botOrigLoc != null && snap.botOrigLoc.getWorld() != null) {
                    if (Collide.chunkLoaded(snap.botOrigLoc)) botPlayer.teleport(snap.botOrigLoc);
                }
            }
        } else if (nativeBots != null) {
            for (NativePvPBots.BotUnit u : nativeBots.allBots()) {
                if (u.id.equals(snap.botId) && u.body.isValid()) {
                    EntityEquipment eq = u.body.getEquipment();
                    if (eq != null) {
                        eq.setArmorContents(cloneArray(snap.botArmor));
                        eq.setItemInMainHand(snap.botContents.length > 0 && snap.botContents[0] != null ? snap.botContents[0].clone() : null);
                        eq.setItemInOffHand(snap.botOffhand != null ? snap.botOffhand.clone() : null);
                    }
                    u.body.setCustomName(ChatColor.translateAlternateColorCodes('&', snap.botOrigName));
                    if (snap.botOrigLoc != null && snap.botOrigLoc.getWorld() != null) {
                        if (Collide.chunkLoaded(snap.botOrigLoc)) u.body.teleport(snap.botOrigLoc);
                    }
                    break;
                }
            }
        }

        activeSwaps.remove(targetPlayer.getUniqueId());
        plugin.clearSwappedIdentity(targetPlayer.getUniqueId());
        plugin.markSwapped(targetPlayer.getUniqueId(), false);
        if (feedback != null) {
            msg(feedback, "&aRestored original body, gear, loot, nick, and skin for &f" + targetPlayer.getName() + "&a.");
        }
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player quitter = event.getPlayer();
        UUID quittingId = quitter.getUniqueId();
        // First restore if the quitter is the player who initiated the swap.
        // Forced restore is required before Bukkit persists their inventory.
        swapBack(quitter, null, true);

        // Also restore if quitter is the bot-side participant in someone else's swap;
        // otherwise Bukkit would save the player's borrowed inventory into the bot profile.
        for (Map.Entry<UUID, SwapSnapshot> entry : new ArrayList<>(activeSwaps.entrySet())) {
            SwapSnapshot snapshot = entry.getValue();
            if (snapshot.nativeBot || !quittingId.equals(snapshot.botId)) continue;
            Player owner = Bukkit.getPlayer(entry.getKey());
            if (owner != null && owner.isOnline()) swapBack(owner, null, true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (activeSwaps.containsKey(event.getPlayer().getUniqueId())) {
            swapBack(event.getPlayer(), null);
        }
    }

    void shutdown() {
        for (UUID id : new ArrayList<>(activeSwaps.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) swapBack(player, null, true);
        }
    }

    boolean command(CommandSender sender, String[] args) {
        if (args.length == 0) {
            msg(sender, "&eUsage: &f/bodyswap <swap <bot>|back|for <player> <bot>|forback <player>>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "swap" -> {
                if (!(sender instanceof Player p)) {
                    msg(sender, "&cOnly a player can run /bodyswap swap <bot>.");
                    return true;
                }
                if (args.length < 2) {
                    msg(sender, "&eUsage: &f/bodyswap swap <bot>");
                    return true;
                }
                swapBodies(p, args[1], sender);
                return true;
            }
            case "back" -> {
                if (!(sender instanceof Player p)) {
                    msg(sender, "&cOnly a player can run /bodyswap back.");
                    return true;
                }
                swapBack(p, sender);
                return true;
            }
            case "for" -> {
                if (args.length < 3) {
                    msg(sender, "&eUsage: &f/bodyswap for <player> <bot>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    msg(sender, "&cPlayer not found: &f" + args[1]);
                    return true;
                }
                swapBodies(target, args[2], sender);
                return true;
            }
            case "forback" -> {
                if (args.length < 2) {
                    msg(sender, "&eUsage: &f/bodyswap forback <player>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    msg(sender, "&cPlayer not found: &f" + args[1]);
                    return true;
                }
                swapBack(target, sender);
                return true;
            }
            default -> {
                msg(sender, "&eUsage: &f/bodyswap <swap <bot>|back|for <player> <bot>|forback <player>>");
                return true;
            }
        }
    }

    private void msg(CommandSender sender, String s) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', s));
    }
}
