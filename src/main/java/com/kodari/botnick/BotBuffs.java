package com.kodari.botnick;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
final class BotBuffs implements Listener {
private final BotNick plugin;
private final PvPBotApi api;
private final Set<UUID> shieldUp = new HashSet<>();
private final Set<UUID> passive = new HashSet<>();
private final Set<UUID> strength = new HashSet<>();
private int ticks;
private boolean nmsResolved;
private boolean nmsFailed;
private Method getHandle;
private Method startUsing;
private Object offHand;
private Object mainHand;
BotBuffs(BotNick plugin, PvPBotApi api) {
this.plugin = plugin;
this.api = api;
}
void start() {
plugin.getServer().getPluginManager().registerEvents(this, plugin);
plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
}
void reload() {
nmsResolved = false;
nmsFailed = false;
}
boolean shield(CommandSender sender, String[] args) {
if (args.length == 0) {
msg(sender, "&eUsage: /botshield <up|passive|down> [all|faction|bot]");
return true;
}
String mode = args[0].toLowerCase(Locale.ROOT);
if (!mode.equals("up") && !mode.equals("passive") && !mode.equals("down")) {
msg(sender, "&eUsage: /botshield <up|passive|down> [all|faction|bot]");
return true;
}
List<Player> targets = resolve(args.length > 1 ? args[1] : "all");
if (targets.isEmpty()) {
msg(sender, "&cNo bots matched that.");
return true;
}
int done = 0;
for (Player bot : targets) {
UUID id = bot.getUniqueId();
switch (mode) {
case "up":
shieldUp.add(id);
passive.remove(id);
holdShield(bot);
break;
case "passive":
shieldUp.add(id);
passive.add(id);
holdShield(bot);
break;
default:
shieldUp.remove(id);
passive.remove(id);
lower(bot);
break;
}
done++;
}
String text = switch (mode) {
case "up" -> "holding their real shields up";
case "passive" -> "holding their real shields up and will not attack";
default -> "back to normal (shields down, free to attack)";
};
msg(sender, "&a" + done + " bot(s) " + text + ".");
return true;
}
boolean strength(CommandSender sender, String[] args) {
if (args.length == 0 || !(args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
msg(sender, "&eUsage: /botstrength <on|off> [all|faction|bot]");
return true;
}
boolean on = args[0].equalsIgnoreCase("on");
List<Player> targets = resolve(args.length > 1 ? args[1] : "all");
if (targets.isEmpty()) {
msg(sender, "&cNo bots matched that.");
return true;
}
int level = level();
for (Player bot : targets) {
if (on) {
strength.add(bot.getUniqueId());
applyStrength(bot);
} else {
strength.remove(bot.getUniqueId());
bot.removePotionEffect(PotionEffectType.STRENGTH);
}
}
msg(sender, on ? "&a" + targets.size() + " bot(s) now have Strength " + roman(level) + "."
: "&a" + targets.size() + " bot(s) lost Strength.");
return true;
}
boolean come(CommandSender sender, String[] args) {
if (!(sender instanceof Player)) {
msg(sender, "&cOnly players can use this command.");
return true;
}
Player you = (Player) sender;
List<Player> targets = resolve(args.length > 0 ? args[0] : "all");
targets.removeIf(p -> p.getUniqueId().equals(you.getUniqueId()));
if (targets.isEmpty()) {
msg(sender, "&cNo bots matched that.");
return true;
}
Map<UUID, Object> botObjects = new HashMap<>();
try {
if (api != null) {
for (String faction : api.factionNames()) {
for (Object bot : api.bots(faction)) botObjects.put(api.uuid(bot), bot);
}
}
} catch (Exception ignored) {}
int i = 0;
for (Player bot : targets) {
double angle = (Math.PI * 2.0) * (i++ / (double) targets.size());
org.bukkit.Location spot = you.getLocation().clone().add(Math.cos(angle) * 2.0, 0.0, Math.sin(angle) * 2.0);
if (!Collide.chunkLoaded(spot)) continue;
try {
Object botObject = botObjects.get(bot.getUniqueId());
if (botObject != null) api.teleport(botObject, spot);
else bot.teleport(spot);
} catch (Exception e) {
bot.teleport(spot);
}
}
msg(sender, "&a" + targets.size() + " bot(s) came to you.");
return true;
}
boolean heal(CommandSender sender, String[] args) {
List<Player> targets = resolve(args.length > 0 ? args[0] : "all");
if (targets.isEmpty()) {
msg(sender, "&cNo bots matched that.");
return true;
}
for (Player bot : targets) {
if (bot.isDead()) continue;
for (PotionEffect effect : new ArrayList<>(bot.getActivePotionEffects())) {
String key = effect.getType().getKey().getKey();
if (Set.of("poison", "wither", "slowness", "weakness", "blindness", "hunger", "nausea", "levitation").contains(key)) {
bot.removePotionEffect(effect.getType());
}
}
bot.setHealth(bot.getMaxHealth());
bot.setFoodLevel(20);
bot.setSaturation(20.0f);
bot.setFireTicks(0);
}
msg(sender, "&a" + targets.size() + " bot(s) healed.");
return true;
}
List<String> complete(String command, String[] args) {
List<String> out = new ArrayList<>();
boolean targetFirst = command.equals("botcome") || command.equals("botheal");
if (command.equals("botfly")) {
if (args.length == 1) {
for (String o : new String[]{"up", "down"}) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
return out;
}
if (args.length == 2 || args.length == 3) {
String prefix = args[args.length - 1];
boolean firstIsHeight = false;
if (args.length == 3) {
try { Double.parseDouble(args[1]); firstIsHeight = true; } catch (NumberFormatException ignored) {}
}
if (args.length == 2 || !firstIsHeight) {
for (String h : new String[]{"15", "25", "40", "60"}) if (h.startsWith(prefix)) out.add(h);
}
if (args.length == 2 || firstIsHeight) {
for (String target : complete("botcome", new String[]{prefix})) if (!out.contains(target)) out.add(target);
}
return out;
}
return out;
}
if (targetFirst) {
String[] shifted = new String[args.length + 1];
shifted[0] = "";
System.arraycopy(args, 0, shifted, 1, args.length);
args = shifted;
}
if (args.length == 1 && !targetFirst) {
String[] options = command.equals("botshield") ? new String[]{"up", "passive", "down"} : new String[]{"on", "off"};
for (String o : options) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
} else if (args.length == 2) {
String prefix = args[1].toLowerCase(Locale.ROOT);
if ("all".startsWith(prefix)) out.add("all");
try {
if (api != null) {
for (String faction : api.factionNames()) {
if (faction.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(faction);
}
}
} catch (Exception ignored) {}
for (Player p : Bukkit.getOnlinePlayers()) {
if (plugin.isBotEntity(p) && p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
}
}
return out;
}
List<Player> resolve(String what) {
List<Player> out = new ArrayList<>();
if (what.equalsIgnoreCase("all")) {
for (Player p : Bukkit.getOnlinePlayers()) if (plugin.isBotEntity(p)) out.add(p);
return out;
}
try {
if (api != null) {
for (String faction : api.factionNames()) {
if (!faction.equalsIgnoreCase(what)) continue;
for (Object bot : api.bots(faction)) {
Player p = api.player(bot);
if (p != null && p.isOnline()) out.add(p);
}
if (!out.isEmpty()) return out;
}
}
} catch (Exception ignored) {}
for (Player p : Bukkit.getOnlinePlayers()) {
if (plugin.isBotEntity(p) && plugin.matchesBot(p, what)) out.add(p);
}
return out;
}
private void tick() {
ticks++;
if (!shieldUp.isEmpty()) {
for (UUID id : new ArrayList<>(shieldUp)) {
Player p = Bukkit.getPlayer(id);
if (p != null && p.isOnline() && !p.isDead()) holdShield(p);
}
}
if (ticks % 40 == 0 && !strength.isEmpty()) {
for (UUID id : new ArrayList<>(strength)) {
Player p = Bukkit.getPlayer(id);
if (p != null && p.isOnline() && !p.isDead()) applyStrength(p);
}
}
}
@EventHandler
public void onQuit(PlayerQuitEvent event) {
UUID id = event.getPlayer().getUniqueId();
shieldUp.remove(id);
passive.remove(id);
strength.remove(id);
}
@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
public void onDamage(EntityDamageByEntityEvent event) {
Object source = event.getDamager();
if (source instanceof Projectile && ((Projectile) source).getShooter() instanceof Player) {
source = ((Projectile) source).getShooter();
}
if (source instanceof Player && passive.contains(((Player) source).getUniqueId())) {
event.setCancelled(true);
}
}
private void holdShield(Player p) {
if (plugin.isInventoryActionLocked(p)) return;
PlayerInventory inv = p.getInventory();
boolean offShield = inv.getItemInOffHand().getType() == Material.SHIELD;
boolean mainShield = inv.getItemInMainHand().getType() == Material.SHIELD;
if (!offShield && !mainShield) {
ItemStack[] contents = inv.getStorageContents();
for (int i = 0; i < contents.length; i++) {
if (contents[i] != null && contents[i].getType() == Material.SHIELD) {
ItemStack previousOff = inv.getItemInOffHand();
inv.setItemInOffHand(contents[i]);
inv.setItem(i, previousOff.getType().isAir() ? null : previousOff);
offShield = true;
break;
}
}
if (!offShield && plugin.getConfig().getBoolean("bot-buffs.give-shield-if-missing", true)) {
ItemStack previousOff = inv.getItemInOffHand();
inv.setItemInOffHand(new ItemStack(Material.SHIELD));
if (!previousOff.getType().isAir()) {
inv.addItem(previousOff);
}
offShield = true;
}
if (!offShield) return;
}
if (p.hasCooldown(Material.SHIELD)) return;
if (p.isBlocking() && p.isHandRaised()) return;
try {
if (!nmsResolved) resolveNms(p);
if (nmsFailed) return;
Object handle = getHandle.invoke(p);
if (p.isHandRaised() && !p.isBlocking()) {
p.clearActiveItem();
}
startUsing.invoke(handle, offShield ? offHand : mainHand);
} catch (Throwable t) {
nmsFailed = true;
plugin.getLogger().warning("Could not raise bot shields (server internals differ): " + t);
}
}
@SuppressWarnings({"unchecked", "rawtypes"})
private void resolveNms(Player sample) throws Exception {
nmsResolved = true;
getHandle = sample.getClass().getMethod("getHandle");
Object handle = getHandle.invoke(sample);
Class<?> handType = Class.forName("net.minecraft.world.InteractionHand");
startUsing = handle.getClass().getMethod("startUsingItem", handType);
offHand = Enum.valueOf((Class<Enum>) handType, "OFF_HAND");
mainHand = Enum.valueOf((Class<Enum>) handType, "MAIN_HAND");
}
private void lower(Player p) {
if (plugin.isInventoryActionLocked(p)) {
plugin.runWhenInventoryUnlocked(p, () -> lower(p));
return;
}
if (p.isBlocking() || p.isHandRaised()) p.clearActiveItem();
}
private int level() {
return Math.max(1, Math.min(255, plugin.getConfig().getInt("bot-buffs.strength-level", 4)));
}
private void applyStrength(Player p) {
PotionEffect current = p.getPotionEffect(PotionEffectType.STRENGTH);
int amplifier = level() - 1;
if (current != null && current.getAmplifier() == amplifier && current.getDuration() == PotionEffect.INFINITE_DURATION) return;
if (current != null) p.removePotionEffect(current.getType());
p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, PotionEffect.INFINITE_DURATION, amplifier, false, false, true));
}
private static String roman(int n) {
String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
return n >= 1 && n < r.length ? r[n] : String.valueOf(n);
}
private void msg(CommandSender sender, String text) {
sender.sendMessage(ChatColor.translateAlternateColorCodes('&', text));
}
}
