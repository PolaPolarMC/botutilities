package com.kodari.botnick;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

final class BotCombat implements Listener {
    private final BotNick plugin;
    private PvPBotApi api;
    private final Map<UUID, String> factionOf = new HashMap<>();
    private final Set<Material> kitArmor = new HashSet<>();
    private final Set<String> kitFactions = new HashSet<>();
    private final java.util.List<Pattern> kitNames = new java.util.ArrayList<>();
    private final java.util.List<String> kitItemText = new java.util.ArrayList<>();
    private Set<String> lastFactions;

    BotCombat(BotNick plugin, PvPBotApi api) {
        this.plugin = plugin;
        this.api = api;
    }

    void start() {
        loadKits();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshFactions, 40L, 100L);
    }

    void loadKits() {
        kitArmor.clear();
        kitFactions.clear();
        kitNames.clear();
        kitItemText.clear();
        for (String s : plugin.getConfig().getStringList("bot-combat.protected-kits.armor")) {
            Material m = Material.matchMaterial(s);
            if (m != null) kitArmor.add(m);
        }
        for (String s : plugin.getConfig().getStringList("bot-combat.protected-kits.factions")) {
            kitFactions.add(s.toLowerCase(Locale.ROOT));
        }
        for (String s : plugin.getConfig().getStringList("bot-combat.protected-kits.name-regexes")) {
            try {
                kitNames.add(Pattern.compile(s));
            } catch (Exception e) {
                plugin.getLogger().warning("Invalid regex in bot-combat.protected-kits.name-regexes: " + s);
            }
        }
        for (String s : plugin.getConfig().getStringList("bot-combat.protected-kits.item-name-contains")) {
            kitItemText.add(s.toLowerCase(Locale.ROOT));
        }
        lastFactions = null;
    }

    private void refreshFactions() {
        if (kitFactions.isEmpty()) return;
        if (api == null && Bukkit.getPluginManager().isPluginEnabled("PvPBot")) {
            api = PvPBotApi.connect(plugin, "bot faction kits");
        }
        if (api == null) return;
        try {
            Collection<String> now = api.factionNames();
            if (lastFactions != null && lastFactions.equals(now)) return;
            lastFactions = new HashSet<>(now);
            factionOf.clear();
            for (String faction : now) {
                for (Object bot : api.bots(faction)) {
                    factionOf.put(api.uuid(bot), faction.toLowerCase(Locale.ROOT));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private Player botAttacker(Entity damager) {
        Entity source = damager;
        if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof Entity) {
            source = (Entity) ((Projectile) damager).getShooter();
        }
        return source instanceof Player && plugin.isBotEntity(source) ? (Player) source : null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = botAttacker(event.getDamager());
        if (attacker == null || !(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        if (!victim.getWorld().getPVP()) return;

        double factor;
        if (plugin.isBotEntity(victim)) {
            factor = isProtectedKit(victim)
                    ? plugin.getConfig().getDouble("bot-combat.bot-vs-protected-kit", 0.4)
                    : plugin.getConfig().getDouble("bot-combat.bot-vs-bot", 2.0);
        } else {
            factor = plugin.getConfig().getDouble("bot-combat.bot-vs-player", 0.6);
        }
        if (factor != 1.0) event.setDamage(event.getDamage() * Math.max(0.0, factor));
    }

    private boolean isProtectedKit(Player bot) {
        if (plugin.isSoulBot(bot.getUniqueId())
                && plugin.getConfig().getBoolean("soulkeepers.agyl.protected-kit", true)
                && "Agyl".equalsIgnoreCase(plugin.currentNickOf(bot))) {
            return true;
        }
        if (kitFactions.contains(factionOf.getOrDefault(bot.getUniqueId(), ""))) return true;
        String original = plugin.originalNameOf(bot);
        for (Pattern p : kitNames) {
            if (p.matcher(original).matches() || p.matcher(bot.getName()).matches()) return true;
        }
        if (kitArmor.isEmpty() && kitItemText.isEmpty()) return false;
        for (ItemStack armor : bot.getInventory().getArmorContents()) {
            if (matchesKit(armor)) return true;
        }
        return matchesKit(bot.getInventory().getItemInMainHand())
                || matchesKit(bot.getInventory().getItemInOffHand());
    }

    private boolean matchesKit(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        if (kitArmor.contains(item.getType())) return true;
        if (kitItemText.isEmpty() || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        if (!meta.hasDisplayName() || meta.displayName() == null) return false;
        String name = PlainTextComponentSerializer.plainText().serialize(meta.displayName()).toLowerCase(Locale.ROOT);
        for (String text : kitItemText) {
            if (name.contains(text)) return true;
        }
        return false;
    }
}