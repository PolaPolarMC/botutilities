package com.kodari.botnick;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
final class DimensionFix implements Listener {
private final BotNick plugin;
private boolean resolved;
private boolean unavailable;
private Method getHandle;
private Method isChanging;
private Method hasChanged;
private Field flagField;
DimensionFix(BotNick plugin) {
this.plugin = plugin;
}
void start() {
plugin.getServer().getScheduler().runTaskTimer(plugin, this::sweep, 20L, 10L);
}
@EventHandler
public void onWorldChange(PlayerChangedWorldEvent event) {
Player player = event.getPlayer();
if (!plugin.isBotEntity(player)) return;
plugin.getServer().getScheduler().runTask(plugin, () -> clear(player));
plugin.getServer().getScheduler().runTaskLater(plugin, () -> clear(player), 5L);
}
private void sweep() {
if (unavailable) return;
for (Player player : Bukkit.getOnlinePlayers()) {
if (plugin.isBotEntity(player)) clear(player);
}
}
private void clear(Player player) {
if (unavailable || !player.isOnline() || player.isDead()) return;
try {
if (!resolved) resolve(player);
if (unavailable) return;
Object handle = getHandle.invoke(player);
if (handle == null) return;
boolean changing = isChanging != null ? (boolean) isChanging.invoke(handle) : flagField.getBoolean(handle);
if (!changing) return;
if (hasChanged != null) hasChanged.invoke(handle);
else flagField.setBoolean(handle, false);
                if (plugin.getConfig().getBoolean("dimension-fix.debug", false)) {
                    String worldName = (player.getWorld() != null) ? player.getWorld().getName() : "unknown";
                    plugin.getLogger().info("Cleared changing-dimension invulnerability on bot " + player.getName()
                            + " in " + worldName);
                }
} catch (Throwable t) {
unavailable = true;
plugin.getLogger().warning("Dimension fix failed and was turned off: " + t);
}
}
private void resolve(Player sample) throws Exception {
resolved = true;
getHandle = sample.getClass().getMethod("getHandle");
Object handle = getHandle.invoke(sample);
if (handle == null) {
resolved = false;
return;
}
Class<?> type = handle.getClass();
isChanging = findMethod(type, "isChangingDimension");
hasChanged = findMethod(type, "hasChangedDimension");
if (isChanging == null || hasChanged == null) {
for (Class<?> c = type; c != null && flagField == null; c = c.getSuperclass()) {
for (Field f : c.getDeclaredFields()) {
if (f.getType() == boolean.class && f.getName().equals("isChangingDimension")) {
f.setAccessible(true);
flagField = f;
break;
}
}
}
if (flagField == null) {
unavailable = true;
plugin.getLogger().warning("Dimension fix unavailable: could not find the changing-dimension flag on "
+ type.getName() + ". This server's internals differ from what the fix expects.");
return;
}
isChanging = null;
hasChanged = null;
}
}
private static Method findMethod(Class<?> type, String name) {
for (Class<?> c = type; c != null; c = c.getSuperclass()) {
for (Method m : c.getDeclaredMethods()) {
if (m.getName().equals(name) && m.getParameterCount() == 0) {
m.setAccessible(true);
return m;
}
}
}
return null;
}
}