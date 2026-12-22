package com.kodari.botnick;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
final class HardcoreBots implements Listener {
private final BotNick plugin;
HardcoreBots(BotNick plugin) {
this.plugin = plugin;
}
private boolean applies(Player p) {
return plugin.isBotEntity(p) || plugin.getConfig().getBoolean("hardcore.apply-to-players", false);
}
private double radius() {
return Math.max(1.0, plugin.getConfig().getDouble("hardcore.radius", 500.0));
}
private void tellNearby(Location at, Component message, Player skip, boolean sound) {
World world = at.getWorld();
if (world == null) return;
double r2 = radius() * radius();
String key = plugin.getConfig().getString("hardcore.death-sound", "entity.wither.death");
float volume = (float) plugin.getConfig().getDouble("hardcore.sound-volume", 1.0);
float pitch = (float) plugin.getConfig().getDouble("hardcore.sound-pitch", 1.0);
for (Player p : world.getPlayers()) {
if (p == null || p.getLocation() == null) continue;
if (p == skip || p.getLocation().distanceSquared(at) > r2) continue;
if (message != null) p.sendMessage(message);
if (sound && key != null && !key.isEmpty()) p.playSound(p.getLocation(), key, SoundCategory.MASTER, volume, pitch);
}
}
@EventHandler(priority = EventPriority.HIGH)
public void onDeath(PlayerDeathEvent event) {
Player victim = event.getEntity();
if (!applies(victim)) return;
Location at = victim.getLocation();
if (plugin.getConfig().getBoolean("hardcore.local-death-messages", true)) {
Component message = event.deathMessage();
event.deathMessage(null);
tellNearby(at, message, victim, true);
} else {
tellNearby(at, null, victim, true);
}
if (plugin.getConfig().getBoolean("hardcore.lightning-on-death", false) && at.getWorld() != null) {
at.getWorld().strikeLightningEffect(at);
}
if (plugin.getConfig().getBoolean("hardcore.ban-bots-on-death", false) && plugin.isBotEntity(victim)) {
String name = plugin.originalNameOf(victim);
Bukkit.getScheduler().runTaskLater(plugin, () ->
Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "pvpbot remove " + name), 60L);
}
}
@EventHandler(priority = EventPriority.HIGH)
public void onJoin(PlayerJoinEvent event) {
Player p = event.getPlayer();
if (!plugin.isBotEntity(p) || !plugin.getConfig().getBoolean("hardcore.local-join-messages", true)) return;
if (plugin.getConfig().getBoolean("bot-silence.join-leave", true)) return;
Component message = event.joinMessage();
event.joinMessage(null);
tellNearby(p.getLocation(), message, p, false);
}
@EventHandler(priority = EventPriority.HIGH)
public void onQuit(PlayerQuitEvent event) {
Player p = event.getPlayer();
if (!plugin.isBotEntity(p) || !plugin.getConfig().getBoolean("hardcore.local-join-messages", true)) return;
if (plugin.getConfig().getBoolean("bot-silence.join-leave", true)) return;
Component message = event.quitMessage();
event.quitMessage(null);
tellNearby(p.getLocation(), message, p, false);
}
}
