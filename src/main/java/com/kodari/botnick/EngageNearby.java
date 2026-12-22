package com.kodari.botnick;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class EngageNearby implements Listener {
    private final BotNick plugin;
    private final Map<UUID, UUID> assigned = new HashMap<>();
    private long lastFailureLogMillis;
    private PvPBotApi api;

    EngageNearby(BotNick plugin) {
        this.plugin = plugin;
    }

    void start() {
        api = PvPBotApi.connect(plugin, "nearby-enemy engage");
        if (api == null) return;
        long interval = Math.max(1L, plugin.getConfig().getLong("engage-nearby.interval-ticks", 10L));
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 40L, interval);
        plugin.getLogger().info("Nearby-enemy engage active.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        assigned.remove(event.getPlayer().getUniqueId());
        // Also remove any entry whose VALUE equals this player — the target quit.
        UUID qid = event.getPlayer().getUniqueId();
        assigned.entrySet().removeIf(e -> qid.equals(e.getValue()));
    }

    private static boolean canBeTargeted(Player p) {
        if (p == null || !p.isOnline() || p.isDead()) return false;
        GameMode mode = p.getGameMode();
        return mode != GameMode.SPECTATOR && mode != GameMode.CREATIVE;
    }

    private void tick() {
        if (api == null) return;
        double radius = Math.max(1.0, plugin.getConfig().getDouble("engage-nearby.radius", 16.0));
        double r2 = radius * radius;
        boolean onlyFormation = plugin.getConfig().getBoolean("engage-nearby.only-in-formation", true);
        boolean respectStop = plugin.getConfig().getBoolean("engage-nearby.respect-stop-attack", true);
        try {
            for (String faction : api.factionNames()) {
                boolean inFormation = api.formation(faction) != null;
                boolean stopped = respectStop && api.stopAttack(faction);
                boolean active = !stopped && (inFormation || !onlyFormation);
                for (Object bot : api.bots(faction)) {
                    UUID id = api.uuid(bot);
                    if (plugin.isTeamHidden(id)) {
                        assigned.remove(id);
                        continue;
                    }
                    Player self = api.player(bot);
                    if (self == null || !self.isOnline() || !api.alive(bot)) {
                        assigned.remove(id);
                        continue;
                    }
                    Player enemy = active ? nearestEnemy(id, self, r2) : null;
                    UUID mine = assigned.get(id);
                    Player current = api.forcedTarget(bot);
                    if (enemy != null) {
                        if (current == null
                                || (mine != null && mine.equals(current.getUniqueId()))
                                || !canBeTargeted(current)) {
                            if (current != enemy) api.setForcedTarget(bot, enemy);
                            assigned.put(id, enemy.getUniqueId());
                        }
                    } else if (mine != null) {
                        if (current != null && mine.equals(current.getUniqueId())) api.setForcedTarget(bot, null);
                        assigned.remove(id);
                    }
                }
            }
        } catch (Throwable t) {
            long now = System.currentTimeMillis();
            if (now - lastFailureLogMillis >= 10_000L) {
                lastFailureLogMillis = now;
                plugin.getLogger().warning("Nearby-enemy engage tick failed; will retry: " + t);
            }
        }
    }

    private Player nearestEnemy(UUID botId, Player self, double r2) throws Exception {
        Player best = null;
        double bestD = r2;
        if (self.getWorld() == null) return null;
        for (Player other : self.getWorld().getPlayers()) {
            if (other == self || !canBeTargeted(other)) continue;
            double d = other.getLocation().distanceSquared(self.getLocation());
            if (d > bestD) continue;
            if (api.friendly(botId, other.getUniqueId())) continue;
            best = other;
            bestD = d;
        }
        return best;
    }
}