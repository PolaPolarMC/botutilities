package com.kodari.botnick;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

final class BotSilence implements Listener {
    private final BotNick plugin;

    BotSilence(BotNick plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDeath(PlayerDeathEvent event) {
        Component msg = event.deathMessage();
        if (msg != null) event.deathMessage(plugin.renameBots(msg));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.isBotEntity(event.getPlayer())) return;
        if (plugin.getConfig().getBoolean("bot-silence.join-leave", true)) {
            event.joinMessage(null);
        } else {
            Component msg = event.joinMessage();
            if (msg != null) event.joinMessage(plugin.renameBots(msg));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        if (!plugin.isBotEntity(event.getPlayer())) return;
        if (plugin.getConfig().getBoolean("bot-silence.join-leave", true)) {
            event.quitMessage(null);
        } else {
            Component msg = event.quitMessage();
            if (msg != null) event.quitMessage(plugin.renameBots(msg));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!plugin.getConfig().getBoolean("bot-silence.advancements", true)) return;
        if (!plugin.isBotEntity(event.getPlayer())) return;
        try {
            event.message(null);
        } catch (RuntimeException e) {
            plugin.getLogger().fine("Could not suppress bot advancement message: " + e);
        }
    }
}