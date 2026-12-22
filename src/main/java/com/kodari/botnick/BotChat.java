package com.kodari.botnick;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

final class BotChat implements Listener {
    private final BotNick plugin;
    private final Map<UUID, Long> lastSpoke = new HashMap<>();

    BotChat(BotNick plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null && plugin.isBotEntity(killer)) speak(killer, "bot-chat.kill-lines", 10 + rnd(30));
        if (plugin.isBotEntity(victim)) speak(victim, "bot-chat.death-lines", 40 + rnd(40));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastSpoke.remove(event.getPlayer().getUniqueId());
    }

    private static int rnd(int bound) {
        return ThreadLocalRandom.current().nextInt(bound);
    }

    private void speak(Player bot, String key, int delayTicks) {
        if (ThreadLocalRandom.current().nextDouble() > plugin.getConfig().getDouble("bot-chat.chance", 0.25)) return;
        List<String> lines = plugin.getConfig().getStringList(key);
        if (lines.isEmpty()) return;
        long now = System.currentTimeMillis();
        long cooldown = plugin.getConfig().getLong("bot-chat.cooldown-seconds", 30L) * 1000L;
        if (now - lastSpoke.getOrDefault(bot.getUniqueId(), 0L) < cooldown) return;
        lastSpoke.put(bot.getUniqueId(), now);
        String line = lines.get(rnd(lines.size()));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!bot.isOnline()) return;
            String display = plugin.currentNickOf(bot);
            Component message = Component.text("<" + display + "> " + line);
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!plugin.isBotEntity(viewer)) viewer.sendMessage(message);
            }
        }, delayTicks);
    }
}