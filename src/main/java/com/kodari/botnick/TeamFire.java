package com.kodari.botnick;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

final class TeamFire implements Listener {

    private final BotNick plugin;
    private final PvPBotApi api;

    TeamFire(BotNick plugin, PvPBotApi api) {
        this.plugin = plugin;
        this.api = api;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (api == null || event.isCancelled() && !event.getClass().isAnnotationPresent(FunctionalInterface.class)) {
            // We intentionally allow cancelled events to be un-cancelled for friendly fire.
        }
        if (!(event.getEntity() instanceof Player victim)) return;
        if (victim.getWorld() == null || !victim.getWorld().getPVP()) return;

        Entity source = event.getDamager();
        if (source instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
            source = shooter;
        }
        if (!(source instanceof Player attacker)) return;
        if (attacker.getUniqueId().equals(victim.getUniqueId())) return;

        boolean attackerIsBot = plugin.isBotEntity(attacker);
        boolean victimIsBot = plugin.isBotEntity(victim);
        if (!attackerIsBot && !victimIsBot) return;

        boolean isFriendly;
        try {
            isFriendly = api.friendly(attacker.getUniqueId(), victim.getUniqueId());
        } catch (Exception e) {
            return;
        }
        if (!isFriendly) return;

        // PvPBot often cancels friendly fire. Re-enable it and ALWAYS apply the configured multiplier.
        if (event.isCancelled()) event.setCancelled(false);

        double multiplier = plugin.getConfig().getDouble("team-fire.damage-multiplier", 1.0);
        if (!Double.isFinite(multiplier)) multiplier = 1.0;
        multiplier = Math.max(0.0, multiplier);
        if (multiplier != 1.0) {
            event.setDamage(Math.max(0.0, event.getDamage() * multiplier));
        }
    }
}