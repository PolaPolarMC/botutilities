package com.kodari.botnick;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bukkit-side port of selected VexBot survival/loadout behaviours.
 */
final class VexBotFeatures implements Listener {
    private final BotNick plugin;
    private final Map<UUID, Long> gappleHoldSinceMs = new HashMap<>();
    private final Map<UUID, Long> gappleCooldownUntilMs = new HashMap<>();
    private final Map<UUID, Long> webCooldown = new HashMap<>();
    private int tick;

    VexBotFeatures(BotNick plugin) {
        this.plugin = plugin;
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
        plugin.getLogger().info("VexBot-compatible survival and loadout features active.");
    }

    private void tick() {
        tick += 10;
        if (!plugin.getConfig().getBoolean("vexbot.enabled", true)) return;
        for (Player bot : new ArrayList<>(Bukkit.getOnlinePlayers())) {
            if (!plugin.isBotEntity(bot) || !bot.isOnline() || bot.isDead()) continue;
            if (isInventoryActionLocked(bot)) continue;
            if (plugin.getConfig().getBoolean("vexbot.loadout.auto-armor", true)) upgradeArmor(bot);
            if (plugin.getConfig().getBoolean("vexbot.loadout.auto-weapon", true)) upgradeWeapon(bot);
            if (plugin.getConfig().getBoolean("vexbot.durability.auto-swap-enabled", true)) swapLowDurabilityGear(bot);
            if (plugin.getConfig().getBoolean("vexbot.survival.auto-offhand", true)) manageOffhand(bot);
            if (plugin.getConfig().getBoolean("vexbot.loadout.auto-restock", true)) restock(bot);
            if (plugin.getConfig().getBoolean("vexbot.survival.web-escape", true) && tick % 20 == 0) escapeWeb(bot);
        }
    }

    /** Shared guard for every plugin feature that may swap or edit this bot's inventory. */
    boolean isInventoryActionLocked(Player bot) {
        if (bot == null) return false;
        UUID id = bot.getUniqueId();
        long now = System.currentTimeMillis();
        if (bot.isHandRaised()) {
            long started = gappleHoldSinceMs.computeIfAbsent(id, ignored -> now);
            if (bot.hasActiveItem()) {
                ItemStack active = bot.getActiveItem();
                boolean goldenApple = active != null && (active.getType() == Material.GOLDEN_APPLE
                        || active.getType() == Material.ENCHANTED_GOLDEN_APPLE);
                long maxUseMs = Math.max(2000L, Math.min(30000L,
                        plugin.getConfig().getLong("vexbot.gapple-max-use-ms", 10000L)));
                if (goldenApple && now - started >= maxUseMs) {
                    // A bot can retain a raised-hand state after path/AI cancellation. Interrupt only
                    // a stale apple use; do not consume or replace the held stack.
                    bot.clearActiveItem();
                    gappleHoldSinceMs.remove(id);
                    long settleMs = Math.max(0L, Math.min(1500L,
                            plugin.getConfig().getLong("vexbot.gapple-release-lock-ms", 250L)));
                    if (settleMs > 0L) gappleCooldownUntilMs.put(id, now + settleMs);
                    plugin.getLogger().warning("Cleared stuck golden-apple use for bot "
                            + bot.getUniqueId() + " after " + (now - started) + "ms; held item preserved.");
                }
            }
            return true;
        }
        // Raised-hand action ended: cover both successful eat and cancelled use with a short settle lock.
        if (gappleHoldSinceMs.remove(id) != null) {
            long settleMs = Math.max(0L, Math.min(1500L,
                    plugin.getConfig().getLong("vexbot.gapple-release-lock-ms", 250L)));
            if (settleMs > 0L) gappleCooldownUntilMs.put(id, now + settleMs);
        }
        Long until = gappleCooldownUntilMs.get(id);
        if (until == null) return false;
        if (until > now) return true;
        gappleCooldownUntilMs.remove(id);
        return false;
    }

    private void upgradeArmor(Player bot) {
        PlayerInventory inv = bot.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack candidate = inv.getItem(slot);
            if (candidate == null || candidate.getType().isAir()) continue;
            String name = candidate.getType().name();
            if (!isArmor(name)) continue;
            EquipmentSlot equipmentSlot = armorSlot(name);
            if (equipmentSlot == null) continue;
            ItemStack current = equipped(inv, equipmentSlot);
            if (equipmentSlot == EquipmentSlot.CHEST && current != null
                    && current.getType() == Material.ELYTRA) continue;
            if (armorScore(candidate) > armorScore(current) + 0.05) {
                ItemStack old = current == null ? null : current.clone();
                setEquipped(inv, equipmentSlot, candidate.clone());
                inv.setItem(slot, old);
            }
        }
    }

    private boolean isArmor(String n) {
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    private EquipmentSlot armorSlot(String n) {
        if (n.endsWith("_HELMET")) return EquipmentSlot.HEAD;
        if (n.endsWith("_CHESTPLATE")) return EquipmentSlot.CHEST;
        if (n.endsWith("_LEGGINGS")) return EquipmentSlot.LEGS;
        if (n.endsWith("_BOOTS")) return EquipmentSlot.FEET;
        return null;
    }

    private ItemStack equipped(PlayerInventory inv, EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> inv.getHelmet();
            case CHEST -> inv.getChestplate();
            case LEGS -> inv.getLeggings();
            case FEET -> inv.getBoots();
            default -> null;
        };
    }

    private void setEquipped(PlayerInventory inv, EquipmentSlot slot, ItemStack item) {
        switch (slot) {
            case HEAD -> inv.setHelmet(item);
            case CHEST -> inv.setChestplate(item);
            case LEGS -> inv.setLeggings(item);
            case FEET -> inv.setBoots(item);
            default -> {
            }
        }
    }

    private double armorScore(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        String n = item.getType().name();
        double base = n.startsWith("NETHERITE") ? 6 : n.startsWith("DIAMOND") ? 5 :
                n.startsWith("IRON") ? 4 : n.startsWith("CHAINMAIL") ? 3 :
                        n.startsWith("GOLDEN") ? 2 : n.startsWith("TURTLE") ? 2.5 :
                                n.startsWith("LEATHER") ? 1 : 0;
        base += item.getEnchantmentLevel(Enchantment.PROTECTION) * 0.8;
        base += item.getEnchantmentLevel(Enchantment.BLAST_PROTECTION) * 0.35;
        base += item.getEnchantmentLevel(Enchantment.PROJECTILE_PROTECTION) * 0.2;
        base += item.getEnchantmentLevel(Enchantment.FIRE_PROTECTION) * 0.2;
        return base;
    }

    private void upgradeWeapon(Player bot) {
        PlayerInventory inv = bot.getInventory();
        int best = inv.getHeldItemSlot();
        double score = weaponScore(inv.getItem(best));
        for (int i = 0; i < 36; i++) {
            double next = weaponScore(inv.getItem(i));
            if (next > score) {
                score = next;
                best = i;
            }
        }
        if (best != inv.getHeldItemSlot() && score > 0) {
            if (best < 9) {
                inv.setHeldItemSlot(best);
            } else {
                int held = inv.getHeldItemSlot();
                ItemStack heldItem = inv.getItem(held);
                ItemStack bestItem = inv.getItem(best);
                inv.setItem(held, bestItem);
                inv.setItem(best, heldItem);
            }
        }
    }

    private double weaponScore(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        String n = item.getType().name();
        boolean weapon = n.endsWith("_SWORD") || n.endsWith("_AXE") || n.equals("MACE")
                || n.equals("TRIDENT") || n.equals("BOW") || n.equals("CROSSBOW");
        if (!weapon) return 0;
        double base = n.startsWith("NETHERITE") ? 8 : n.startsWith("DIAMOND") ? 7 :
                n.startsWith("IRON") ? 6 : n.startsWith("STONE") ? 4 :
                        n.startsWith("GOLDEN") ? 3 : n.startsWith("WOODEN") ? 2 :
                                n.equals("MACE") ? 9 : n.equals("TRIDENT") ? 7.5 :
                                        n.equals("CROSSBOW") ? 6.5 : n.equals("BOW") ? 5.5 : 0;
        base += item.getEnchantmentLevel(Enchantment.SHARPNESS) * 0.8;
        base += item.getEnchantmentLevel(Enchantment.SMITE) * 0.3;
        base += item.getEnchantmentLevel(Enchantment.FIRE_ASPECT) * 0.25;
        return base;
    }

    private void swapLowDurabilityGear(Player bot) {
        double threshold = plugin.getConfig().getDouble("vexbot.durability.swap-at-percent", 0.25);
        threshold = Math.max(0.05, Math.min(0.90, threshold));
        PlayerInventory inv = bot.getInventory();

        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack worn = equipped(inv, slot);
            if (!isLowDurability(worn, threshold)) continue;
            int replacement = findBestReplacement(inv, worn, slot, threshold);
            if (replacement < 0) continue;
            ItemStack candidate = inv.getItem(replacement);
            inv.setItem(replacement, worn.clone());
            setEquipped(inv, slot, candidate);
        }

        ItemStack offhand = inv.getItemInOffHand();
        if (offhand != null && offhand.getType() == Material.SHIELD && isLowDurability(offhand, threshold)) {
            int replacement = findBestReplacement(inv, offhand, EquipmentSlot.OFF_HAND, threshold);
            if (replacement >= 0) {
                ItemStack candidate = inv.getItem(replacement);
                inv.setItem(replacement, offhand.clone());
                inv.setItemInOffHand(candidate);
            }
        }

        ItemStack held = inv.getItemInMainHand();
        if (isToolOrWeapon(held) && isLowDurability(held, threshold)) {
            int replacement = findBestReplacement(inv, held, EquipmentSlot.HAND, threshold);
            if (replacement >= 0) {
                int heldSlot = inv.getHeldItemSlot();
                ItemStack candidate = inv.getItem(replacement);
                inv.setItem(replacement, held.clone());
                inv.setItem(heldSlot, candidate);
            }
        }
    }

    private boolean isLowDurability(ItemStack item, double threshold) {
        if (item == null || item.getType().isAir() || item.getType().getMaxDurability() <= 0) return false;
        if (!(item.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable meta) || meta.isUnbreakable()) return false;
        int max = item.getType().getMaxDurability();
        return (double) (max - meta.getDamage()) / max <= threshold;
    }

    private int findBestReplacement(PlayerInventory inv, ItemStack worn, EquipmentSlot slot, double threshold) {
        if (worn == null || worn.getType().isAir()) return -1;
        int bestSlot = -1;
        double bestRemaining = -1.0;
        for (int i = 0; i < 36; i++) {
            ItemStack candidate = inv.getItem(i);
            if (candidate == null || candidate.getType().isAir() || !sameDurabilityFamily(worn, candidate, slot)) continue;
            if (candidate.getType().getMaxDurability() <= 0
                    || !(candidate.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable meta)
                    || meta.isUnbreakable()) continue;
            double remaining = (double) (candidate.getType().getMaxDurability() - meta.getDamage())
                    / candidate.getType().getMaxDurability();
            if (remaining <= threshold || remaining <= bestRemaining) continue;
            bestRemaining = remaining;
            bestSlot = i;
        }
        return bestSlot;
    }

    private boolean sameDurabilityFamily(ItemStack current, ItemStack candidate, EquipmentSlot slot) {
        String a = current.getType().name();
        String b = candidate.getType().name();
        if (slot == EquipmentSlot.OFF_HAND) return a.equals("SHIELD") && b.equals("SHIELD");
        if (slot == EquipmentSlot.CHEST && a.equals("ELYTRA")) return b.equals("ELYTRA");
        if (slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET) {
            return armorSlot(b) == slot;
        }
        return toolFamily(a).equals(toolFamily(b)) && !toolFamily(a).isEmpty();
    }

    private boolean isToolOrWeapon(ItemStack item) {
        return item != null && !item.getType().isAir() && !toolFamily(item.getType().name()).isEmpty();
    }

    private String toolFamily(String material) {
        for (String suffix : new String[]{"_PICKAXE", "_AXE", "_SHOVEL", "_HOE", "_SWORD"}) {
            if (material.endsWith(suffix)) return suffix;
        }
        return switch (material) {
            case "TRIDENT" -> "TRIDENT";
            case "BOW" -> "BOW";
            case "CROSSBOW" -> "CROSSBOW";
            case "MACE" -> "MACE";
            case "FISHING_ROD" -> "FISHING_ROD";
            case "SHEARS" -> "SHEARS";
            case "FLINT_AND_STEEL" -> "FLINT_AND_STEEL";
            default -> "";
        };
    }

    private void manageOffhand(Player bot) {
        PlayerInventory inv = bot.getInventory();
        ItemStack off = inv.getItemInOffHand();

        double maxHp = 20.0;
        AttributeInstance maxAttr = bot.getAttribute(Attribute.MAX_HEALTH);
        if (maxAttr != null) maxHp = maxAttr.getValue();

        boolean holdingGapple = off != null
                && (off.getType() == Material.GOLDEN_APPLE || off.getType() == Material.ENCHANTED_GOLDEN_APPLE);

        if (holdingGapple) {
            // Preserve an offhand apple, but do not treat merely holding it as active eating.
            // The shared lock starts only when isHandRaised() is true.
            return;
        }

        if (off != null && (off.getType() == Material.TOTEM_OF_UNDYING || off.getType() == Material.SHIELD)) {
            return;
        }

        Material wanted = bot.getHealth() <= maxHp * 0.55
                ? Material.TOTEM_OF_UNDYING : Material.SHIELD;
        int slot = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && it.getType() == wanted) {
                slot = i;
                break;
            }
        }
        if (slot < 0 && wanted == Material.SHIELD) {
            for (int i = 0; i < 36; i++) {
                ItemStack it = inv.getItem(i);
                if (it != null && it.getType() == Material.TOTEM_OF_UNDYING) {
                    slot = i;
                    break;
                }
            }
        }
        if (slot >= 0) {
            ItemStack found = inv.getItem(slot);
            inv.setItem(slot, off == null || off.getType().isAir() ? null : off);
            inv.setItemInOffHand(found);
        }
    }

    private void restock(Player bot) {
        UUID id = bot.getUniqueId();
        long now = System.currentTimeMillis();
        PlayerInventory inv = bot.getInventory();
        restockType(bot, inv, Material.ENDER_PEARL, 8, 4);
        restockType(bot, inv, Material.GOLDEN_APPLE, 7, 2);
        restockType(bot, inv, Material.ARROW, 6, 16);
        restockType(bot, inv, Material.FIREWORK_ROCKET, 5, 8);
        restockType(bot, inv, Material.COBWEB, 4, 4);
    }

    private void restockType(Player bot, PlayerInventory inv, Material type, int hotbarSlot, int threshold) {
        ItemStack hotbar = inv.getItem(hotbarSlot);
        int count = hotbar != null && hotbar.getType() == type ? hotbar.getAmount() : 0;
        if (count >= threshold) return;
        int maxStack = type.getMaxStackSize();
        for (int slot = 0; slot < 36; slot++) {
            if (slot == hotbarSlot) continue;
            ItemStack source = inv.getItem(slot);
            if (source == null || source.getType() != type) continue;
            int needed = Math.min(source.getAmount(), maxStack - count);
            if (needed <= 0) return;
            if (count == 0) {
                ItemStack oldHotbar = (hotbar != null && !hotbar.getType().isAir()) ? hotbar.clone() : null;
                ItemStack moved = source.clone();
                moved.setAmount(needed);
                inv.setItem(hotbarSlot, moved);
                int rem = source.getAmount() - needed;
                if (rem > 0) {
                    ItemStack remaining = source.clone();
                    remaining.setAmount(rem);
                    inv.setItem(slot, remaining);
                    if (oldHotbar != null) {
                        boolean placed = false;
                        for (int j = 0; j < 36; j++) {
                            if (j == slot || j == hotbarSlot) continue;
                            ItemStack at = inv.getItem(j);
                            if (at == null || at.getType().isAir()) {
                                inv.setItem(j, oldHotbar);
                                placed = true;
                                break;
                            }
                        }
                        if (!placed && bot.getWorld() != null) {
                            bot.getWorld().dropItemNaturally(bot.getLocation(), oldHotbar);
                        }
                    }
                } else {
                    inv.setItem(slot, oldHotbar);
                }
            } else {
                hotbar.setAmount(count + needed);
                int rem = source.getAmount() - needed;
                inv.setItem(slot, rem <= 0 ? null : cloneWithAmount(source, rem));
            }
            return;
        }
    }

    private static ItemStack cloneWithAmount(ItemStack src, int amount) {
        ItemStack c = src.clone();
        c.setAmount(amount);
        return c;
    }

    private void escapeWeb(Player bot) {
        long now = System.currentTimeMillis();
        if (now < webCooldown.getOrDefault(bot.getUniqueId(), 0L)) return;
        Block web = null;
        for (int y = -1; y <= 1 && web == null; y++) {
            for (int x = -1; x <= 1 && web == null; x++) {
                for (int z = -1; z <= 1 && web == null; z++) {
                    Block b = bot.getLocation().getBlock().getRelative(x, y, z);
                    if (b.getType() == Material.COBWEB) web = b;
                }
            }
        }
        if (web == null) return;
        PlayerInventory inv = bot.getInventory();
        ItemStack tool = inv.getItemInMainHand();
        if (tool == null || tool.getType().isAir()) {
            for (int i = 0; i < 36; i++) {
                ItemStack candidate = inv.getItem(i);
                if (candidate != null && (candidate.getType().name().endsWith("_SWORD") ||
                        candidate.getType() == Material.SHEARS)) {
                    if (i < 9) {
                        inv.setHeldItemSlot(i);
                    } else {
                        int held = inv.getHeldItemSlot();
                        ItemStack heldItem = inv.getItem(held);
                        inv.setItem(held, candidate);
                        inv.setItem(i, heldItem);
                    }
                    tool = candidate;
                    break;
                }
            }
        }
        web.breakNaturally(tool != null && !tool.getType().isAir() ? tool : new ItemStack(Material.AIR));
        webCooldown.put(bot.getUniqueId(), now + 1200L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        webCooldown.remove(id);
        gappleHoldSinceMs.remove(id);
        gappleCooldownUntilMs.remove(id);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFallDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player bot) || !plugin.isBotEntity(bot)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!plugin.getConfig().getBoolean("vexbot.survival.reduce-fall-damage", false)) return;
        event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void accelerateArmorWear(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player bot) || !plugin.isBotEntity(bot)) return;
        if (event.getFinalDamage() <= 0.0 || !plugin.getConfig().getBoolean("vexbot.durability.enabled", true)) return;
        int multiplier = Math.max(1, Math.min(64, plugin.getConfig().getInt("vexbot.durability.armor-multiplier", 8)));
        PlayerInventory inv = bot.getInventory();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack armor = equipped(inv, slot);
            if (armor == null || armor.getType().isAir() || armor.getType().getMaxDurability() <= 0) continue;
            if (!(armor.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable meta) || meta.isUnbreakable()) continue;
            int damage = meta.getDamage() + multiplier;
            if (damage >= armor.getType().getMaxDurability()) {
                setEquipped(inv, slot, null);
            } else {
                meta.setDamage(damage);
                armor.setItemMeta(meta);
                setEquipped(inv, slot, armor);
            }
        }
    }

}