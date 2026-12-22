package com.kodari.botnick;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class NaturalSpawns {
   private static final long TWO_MINUTE_TICKS = 2400L;
   private final BotNick plugin;
   private final InvisBots invis;
   private final Map<String, Long> nextRun = new HashMap<>();
   private final Set<UUID> spawned = new HashSet<>();
   private long nextTwoMinuteTick = 2400L;
   private long ticks;

   NaturalSpawns(BotNick var1, InvisBots var2) {
      this.plugin = var1;
      this.invis = var2;
   }

   void start() {
      Bukkit.getScheduler().runTaskTimer(this.plugin, this::tick, 20L, 20L);
   }

   void reload() {
      this.nextRun.clear();
      this.nextTwoMinuteTick = this.ticks + 2400L;
   }

   private boolean isPvpBotReady() {
      Plugin var1 = Bukkit.getPluginManager().getPlugin("PvPBot");
      return var1 != null && var1.isEnabled();
   }

   private void tick() {
      this.ticks += 20L;
      boolean var1 = this.plugin.getConfig().getBoolean("natural-spawns.two-minute-loop.enabled", false);
      boolean var2 = this.plugin.getConfig().getBoolean("natural-spawns.enabled", false) || var1;
      if (var2) {
         if (this.isPvpBotReady()) {
            this.spawned.removeIf(var0 -> Bukkit.getPlayer(var0) == null);
            ConfigurationSection var3 = this.plugin.getConfig().getConfigurationSection("natural-spawns.areas");
            if (var3 != null) {
               for (String var5 : var3.getKeys(false)) {
                  ConfigurationSection var6 = var3.getConfigurationSection(var5);
                  if (var6 != null && var6.getBoolean("enabled", true)) {
                     long var7 = Math.max(1L, Math.min(86400L, var6.getLong("interval-seconds", 30L))) * 20L;
                     if (this.ticks >= this.nextRun.getOrDefault(var5, 0L)) {
                        this.nextRun.put(var5, this.ticks + var7);
                        this.spawnArea(var5, var6);
                     }
                  }
               }
            }

            if (var1 && this.ticks >= this.nextTwoMinuteTick) {
               this.nextTwoMinuteTick = this.ticks + 2400L;
               this.runTwoMinuteLoop();
            }
         }
      }
   }

   private void runTwoMinuteLoop() {
      ConfigurationSection var1 = this.plugin.getConfig().getConfigurationSection("natural-spawns.two-minute-loop");
      if (var1 != null) {
         String var2 = var1.getString("world", "world");
         World var3 = Bukkit.getWorld(var2);
         if (var3 != null) {
            double var4 = var1.getDouble("x", 0.5);
            double var6 = var1.getDouble("y", 100.0);
            double var8 = var1.getDouble("z", 0.5);
            Location var10 = new Location(var3, var4, var6, var8);
            String var11 = var1.getString("type", "normal").toLowerCase(Locale.ROOT);
            String var12 = var1.getString("faction", "").trim();
            String var13 = var1.getString("kit", "").trim();
            this.spawnViaCommandAndTeleport(var10, var11, var12, var13);
         }
      }
   }

   private void spawnViaCommandAndTeleport(Location var1, String var2, String var3, String var4) {
      if (var1 != null && var1.getWorld() != null) {
         if ((var2.equals("invisible") || var2.equals("soul")) && this.invis != null) {
            if (var2.equals("soul")) {
               this.invis.prepareSoulSpawn(1);
            } else {
               this.invis.prepareInvisSpawn(1);
            }
         }

         HashSet var5 = new HashSet();

         for (Player var7 : Bukkit.getOnlinePlayers()) {
            var5.add(var7.getUniqueId());
         }

         String var15 = "masspawn";
         if (var2.equals("random")) {
            var15 = "masspawnrandom";
         } else if (var2.equals("void")) {
            var15 = "masspawnvoid";
         } else if (var2.equals("neutral")) {
            var15 = "masspawnneutral";
         } else if (var2.equals("frozen")) {
            var15 = "masspawnfrozen";
         }

         String var16 = var4.isEmpty() ? "none" : var4;
         String var8 = var3.isEmpty() ? "none" : var3;
         String var9 = "pvpbot " + var15 + " 1 " + var16 + " " + var8;
         Bukkit.dispatchCommand(Bukkit.getConsoleSender(), var9);

         for (long var13 : new long[]{1L, 3L, 8L}) {
            Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
               for (Player var5x : Bukkit.getOnlinePlayers()) {
                  if (!var5.contains(var5x.getUniqueId()) && this.plugin.isBotEntity(var5x)) {
                     this.spawned.add(var5x.getUniqueId());
                     var5x.teleport(var1);
                     var5x.setFallDistance(0.0F);
                     if (this.invis != null && (var2.equals("invisible") || var2.equals("soul"))) {
                        this.invis.applyNatural(var5x, var2.equals("soul"));
                     }
                  }
               }
            }, var13);
         }
      }
   }

   private void spawnArea(String var1, ConfigurationSection var2) {
      String var3 = var2.getString("type", "normal").toLowerCase(Locale.ROOT);
      if (!List.of("normal", "random", "void", "neutral", "frozen", "invisible", "soul").contains(var3)) {
         this.plugin.getLogger().warning("Unknown natural spawn type '" + var3 + "' in area " + var1);
      } else if ((var3.equals("invisible") || var3.equals("soul")) && this.invis == null) {
         this.plugin.getLogger().warning("Natural spawn area " + var1 + " needs invisible-spawns.enabled: true.");
      } else {
         Location var4 = this.center(var1, var2);
         if (var4 != null) {
            World var5 = var4.getWorld();
            double var6 = Math.max(0.0, Math.min(128.0, var2.getDouble("radius", 24.0)));
            double var8 = Math.max(0.0, Math.min(var6, var2.getDouble("min-radius", 0.0)));
            double var10 = Math.max(0.0, Math.min(512.0, var2.getDouble("require-player-within", 64.0)));
            if (!var2.getString("mode", "coordinates").equalsIgnoreCase("coordinates") || !(var10 > 0.0) || this.hasNearbyPlayer(var4, var10)) {
               int var12 = Math.max(0, Math.min(500, var2.getInt("max-bots", 5)));
               int var13 = 0;

               for (Player var15 : var5.getPlayers()) {
                  if ((this.spawned.contains(var15.getUniqueId()) || this.plugin.isBotEntity(var15))
                     && this.horizontalDistanceSquared(var4, var15.getLocation()) <= var6 * var6) {
                     var13++;
                  }
               }

               int var19 = Math.min(Math.max(0, Math.min(50, var2.getInt("count", 1))), Math.max(0, var12 - var13));
               if (var19 != 0) {
                  String var20 = var2.getString("faction", "").trim();
                  String var16 = var2.getString("kit", "").trim();

                  for (int var17 = 0; var17 < var19; var17++) {
                     Location var18 = this.findLocation(var4, var8, var6);
                     if (var18 == null) {
                        var18 = var4;
                     }

                     this.spawnViaCommandAndTeleport(var18, var3, var20, var16);
                  }
               }
            }
         }
      }
   }

   private Location center(String var1, ConfigurationSection var2) {
      String var3 = var2.getString("mode", "coordinates");
      if (var3.equalsIgnoreCase("player")) {
         String var8 = var2.getString("player", "*");
         if (var8.equals("*")) {
            ArrayList var9 = new ArrayList();

            for (Player var7 : Bukkit.getOnlinePlayers()) {
               if (!this.plugin.isBotEntity(var7) && !this.spawned.contains(var7.getUniqueId())) {
                  var9.add(var7);
               }
            }

            return var9.isEmpty() ? null : ((Player)var9.get(ThreadLocalRandom.current().nextInt(var9.size()))).getLocation();
         } else {
            Player var5 = Bukkit.getPlayerExact(var8);
            return var5 != null && !this.plugin.isBotEntity(var5) && !this.spawned.contains(var5.getUniqueId()) ? var5.getLocation() : null;
         }
      } else if (!var3.equalsIgnoreCase("coordinates")) {
         this.plugin.getLogger().warning("Unknown natural spawn mode '" + var3 + "' in area " + var1);
         return null;
      } else {
         World var4 = Bukkit.getWorld(var2.getString("world", "world"));
         return var4 == null ? null : new Location(var4, var2.getDouble("x"), var2.getDouble("y"), var2.getDouble("z"));
      }
   }

   private boolean hasNearbyPlayer(Location var1, double var2) {
      if (var1 != null && var1.getWorld() != null) {
         for (Player var5 : var1.getWorld().getPlayers()) {
            if (!this.plugin.isBotEntity(var5) && !this.spawned.contains(var5.getUniqueId()) && var5.getLocation().distanceSquared(var1) <= var2 * var2) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private double horizontalDistanceSquared(Location var1, Location var2) {
      double var3 = var1.getX() - var2.getX();
      double var5 = var1.getZ() - var2.getZ();
      return var3 * var3 + var5 * var5;
   }

   private Location findLocation(Location var1, double var2, double var4) {
      World var6 = var1.getWorld();
      ThreadLocalRandom var7 = ThreadLocalRandom.current();

      for (int var8 = 0; var8 < 20; var8++) {
         double var9 = var7.nextDouble() * Math.PI * 2.0;
         double var11 = Math.sqrt(var2 * var2 + var7.nextDouble() * (var4 * var4 - var2 * var2));
         int var13 = (int)Math.floor(var1.getX() + Math.cos(var9) * var11);
         int var14 = (int)Math.floor(var1.getZ() + Math.sin(var9) * var11);
         if (var6.isChunkLoaded(var13 >> 4, var14 >> 4)) {
            int var15 = var1.getBlockY();

            for (int var16 = 0; var16 <= 32; var16++) {
               int var17 = var15 + (var16 % 2 == 0 ? var16 / 2 : -(var16 + 1) / 2);
               if (var17 > var6.getMinHeight() && var17 + 1 < var6.getMaxHeight()) {
                  Block var18 = var6.getBlockAt(var13, var17, var14);
                  Block var19 = var6.getBlockAt(var13, var17 + 1, var14);
                  Block var20 = var6.getBlockAt(var13, var17 - 1, var14);
                  if (var20.getType().isSolid() && var18.isPassable() && !var18.isLiquid() && var19.isPassable() && !var19.isLiquid()) {
                     Location var21 = new Location(var6, var13 + 0.5, var17, var14 + 0.5);
                     if (var6.getWorldBorder().isInside(var21)) {
                        return var21;
                     }
                  }
               }
            }
         }
      }

      return null;
   }

   boolean command(CommandSender var1, String[] var2) {
      if (var2.length == 0) {
         this.msg(
            var1,
            "&eUsage: /botnatural <on|off|toggle|status|loop <on|off|here>|spawn [area]|area <name> <on|off>|create <name> <player|here> [type] [faction] [kit]|remove <name>>"
         );
         return true;
      } else {
         String var3 = var2[0].toLowerCase(Locale.ROOT);
         switch (var3) {
            case "on":
            case "enable":
               this.plugin.getConfig().set("natural-spawns.enabled", true);
               this.plugin.saveConfig();
               this.reload();
               this.msg(var1, "&aNatural spawns enabled.");
               return true;
            case "off":
            case "disable":
               this.plugin.getConfig().set("natural-spawns.enabled", false);
               this.plugin.saveConfig();
               this.msg(var1, "&eNatural spawns disabled.");
               return true;
            case "loop":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: /botnatural loop <on|off|here> [type] [faction] [kit]");
                  return true;
               } else {
                  String var23 = var2[1].toLowerCase(Locale.ROOT);
                  if (!var23.equals("on") && !var23.equals("enable")) {
                     if (!var23.equals("off") && !var23.equals("disable")) {
                        if (!var23.equals("here")) {
                           this.msg(var1, "&eUsage: /botnatural loop <on|off|here> [type] [faction] [kit]");
                           return true;
                        }

                        if (!(var1 instanceof Player)) {
                           this.msg(var1, "&cOnly a player can use '/botnatural loop here'.");
                           return true;
                        }

                        Location var28 = ((Player)var1).getLocation();
                        String var32 = var2.length > 2 ? var2[2].toLowerCase(Locale.ROOT) : "normal";
                        String var36 = var2.length > 3 && !var2[3].equalsIgnoreCase("none") ? var2[3] : "";
                        String var38 = var2.length > 4 && !var2[4].equalsIgnoreCase("none") ? var2[4] : "";
                        this.plugin.getConfig().set("natural-spawns.enabled", true);
                        this.plugin.getConfig().set("natural-spawns.two-minute-loop.enabled", true);
                        if (var28 != null && var28.getWorld() != null) {
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.world", var28.getWorld().getName());
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.x", var28.getX());
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.y", var28.getY());
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.z", var28.getZ());
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.type", var32);
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.faction", var36);
                           this.plugin.getConfig().set("natural-spawns.two-minute-loop.kit", var38);
                           this.plugin.saveConfig();
                           this.reload();
                           String var40 = var28.getWorld() != null ? var28.getWorld().getName() : "unknown";
                           this.msg(
                              var1,
                              "&a2-minute bot loop set to &f"
                                 + var40
                                 + " ("
                                 + var28.getBlockX()
                                 + ", "
                                 + var28.getBlockY()
                                 + ", "
                                 + var28.getBlockZ()
                                 + ") &atype=&f"
                                 + var32
                                 + "&a."
                           );
                           return true;
                        }

                        this.msg(var1, "&cCould not determine world for your location.");
                        return true;
                     }

                     this.plugin.getConfig().set("natural-spawns.two-minute-loop.enabled", false);
                     this.plugin.saveConfig();
                     this.msg(var1, "&e2-minute bot spawn & TP loop disabled.");
                     return true;
                  }

                  this.plugin.getConfig().set("natural-spawns.enabled", true);
                  this.plugin.getConfig().set("natural-spawns.two-minute-loop.enabled", true);
                  if (!this.plugin.getConfig().contains("natural-spawns.two-minute-loop.world")) {
                     this.plugin.getConfig().set("natural-spawns.two-minute-loop.world", "world");
                     this.plugin.getConfig().set("natural-spawns.two-minute-loop.x", 0.5);
                     this.plugin.getConfig().set("natural-spawns.two-minute-loop.y", 100.0);
                     this.plugin.getConfig().set("natural-spawns.two-minute-loop.z", 0.5);
                     this.plugin.getConfig().set("natural-spawns.two-minute-loop.type", "normal");
                  }

                  this.plugin.saveConfig();
                  this.reload();
                  this.msg(var1, "&a2-minute bot spawn & TP loop enabled (every 120s).");
                  return true;
               }
            case "toggle":
               boolean var22 = !this.plugin.getConfig().getBoolean("natural-spawns.enabled", false);
               this.plugin.getConfig().set("natural-spawns.enabled", var22);
               this.plugin.saveConfig();
               if (var22) {
                  this.reload();
               }

               this.msg(var1, var22 ? "&aNatural spawns enabled." : "&eNatural spawns disabled.");
               return true;
            case "status":
            case "list":
               boolean var21 = this.plugin.getConfig().getBoolean("natural-spawns.enabled", false);
               boolean var27 = this.plugin.getConfig().getBoolean("natural-spawns.two-minute-loop.enabled", false);
               this.msg(
                  var1,
                  "&eNatural spawns: "
                     + (var21 ? "&aON" : "&cOFF")
                     + " &7| 2m loop: "
                     + (var27 ? "&aON" : "&cOFF")
                     + " &e(active spawned: &f"
                     + this.spawned.size()
                     + "&e)"
               );
               ConfigurationSection var31 = this.plugin.getConfig().getConfigurationSection("natural-spawns.areas");
               if (var31 != null && !var31.getKeys(false).isEmpty()) {
                  for (String var37 : var31.getKeys(false)) {
                     ConfigurationSection var39 = var31.getConfigurationSection(var37);
                     if (var39 != null) {
                        boolean var41 = var39.getBoolean("enabled", true);
                        String var13 = var39.getString("mode", "coordinates");
                        String var14 = var39.getString("type", "normal");
                        int var15 = var39.getInt("max-bots", 5);
                        long var16 = var39.getLong("interval-seconds", 30L);
                        this.msg(
                           var1,
                           "&7- &f"
                              + var37
                              + " &8["
                              + (var41 ? "&aON" : "&cOFF")
                              + "&8] &7mode=&f"
                              + var13
                              + " &7type=&f"
                              + var14
                              + " &7max=&f"
                              + var15
                              + " &7every &f"
                              + var16
                              + "s"
                        );
                     }
                  }

                  return true;
               }

               this.msg(var1, "&7No areas configured.");
               return true;
            case "spawn":
            case "now":
            case "trigger":
               if (!this.isPvpBotReady()) {
                  this.msg(var1, "&cPvPBot is not enabled.");
                  return true;
               } else {
                  ConfigurationSection var20 = this.plugin.getConfig().getConfigurationSection("natural-spawns.areas");
                  if (var20 != null && !var20.getKeys(false).isEmpty()) {
                     if (var2.length > 1) {
                        ConfigurationSection var26 = var20.getConfigurationSection(var2[1]);
                        if (var26 == null) {
                           this.msg(var1, "&cUnknown natural spawn area: &f" + var2[1]);
                           return true;
                        }

                        this.spawnArea(var2[1], var26);
                        this.msg(var1, "&aTriggered area &f" + var2[1] + "&a.");
                        return true;
                     } else {
                        for (String var30 : var20.getKeys(false)) {
                           ConfigurationSection var34 = var20.getConfigurationSection(var30);
                           if (var34 != null && var34.getBoolean("enabled", true)) {
                              this.spawnArea(var30, var34);
                           }
                        }

                        this.msg(var1, "&aTriggered enabled natural spawn areas.");
                        return true;
                     }
                  } else {
                     if (this.plugin.getConfig().getBoolean("natural-spawns.two-minute-loop.enabled", false)) {
                        this.runTwoMinuteLoop();
                        this.msg(var1, "&aTriggered 2-minute loop spawn & TP.");
                        return true;
                     }

                     this.msg(var1, "&cNo natural spawn areas configured.");
                     return true;
                  }
               }
            case "area":
               if (var2.length < 3) {
                  this.msg(var1, "&eUsage: /botnatural area <name> <on|off>");
                  return true;
               } else {
                  String var19 = var2[1];
                  ConfigurationSection var24 = this.plugin.getConfig().getConfigurationSection("natural-spawns.areas." + var19);
                  if (var24 == null) {
                     this.msg(var1, "&cUnknown natural spawn area: &f" + var19);
                     return true;
                  } else {
                     String var29 = var2[2].toLowerCase(Locale.ROOT);
                     if (!var29.equals("on") && !var29.equals("off") && !var29.equals("enable") && !var29.equals("disable")) {
                        this.msg(var1, "&eUsage: /botnatural area <name> <on|off>");
                        return true;
                     }

                     boolean var33 = var29.equals("on") || var29.equals("enable");
                     var24.set("enabled", var33);
                     this.plugin.saveConfig();
                     this.reload();
                     this.msg(var1, "&aArea &f" + var19 + "&a is now " + (var33 ? "&aON" : "&cOFF") + "&a.");
                     return true;
                  }
               }
            case "create":
            case "add":
               if (var2.length < 3) {
                  this.msg(var1, "&eUsage: /botnatural create <name> <player|here> [type] [faction] [kit]");
                  return true;
               } else {
                  String var18 = var2[1].replaceAll("[^A-Za-z0-9_-]", "");
                  if (var18.isEmpty()) {
                     this.msg(var1, "&cInvalid area name.");
                     return true;
                  } else {
                     String var7 = var2[2].toLowerCase(Locale.ROOT);
                     String var8 = var2.length > 3 ? var2[3].toLowerCase(Locale.ROOT) : "normal";
                     if (!List.of("normal", "random", "void", "neutral", "frozen", "invisible", "soul").contains(var8)) {
                        this.msg(var1, "&cInvalid type. Choose: normal, random, void, neutral, frozen, invisible, soul.");
                        return true;
                     } else {
                        String var9 = var2.length > 4 && !var2[4].equalsIgnoreCase("none") ? var2[4] : "";
                        String var10 = var2.length > 5 && !var2[5].equalsIgnoreCase("none") ? var2[5] : "";
                        String var11 = "natural-spawns.areas." + var18;
                        this.plugin.getConfig().set(var11 + ".enabled", true);
                        if (var7.equals("here")) {
                           if (!(var1 instanceof Player)) {
                              this.msg(var1, "&cOnly a player can use 'here'.");
                              return true;
                           }

                           Location var12 = ((Player)var1).getLocation();
                           this.plugin.getConfig().set(var11 + ".mode", "coordinates");
                           if (var12 == null || var12.getWorld() == null) {
                              this.msg(var1, "&cCould not determine world for your location.");
                              return true;
                           }

                           this.plugin.getConfig().set(var11 + ".world", var12.getWorld().getName());
                           this.plugin.getConfig().set(var11 + ".x", var12.getBlockX());
                           this.plugin.getConfig().set(var11 + ".y", var12.getBlockY());
                           this.plugin.getConfig().set(var11 + ".z", var12.getBlockZ());
                           this.plugin.getConfig().set(var11 + ".require-player-within", 64);
                        } else {
                           if (!var7.equals("player")) {
                              this.msg(var1, "&eSecond argument must be &fplayer&e or &fhere&e.");
                              return true;
                           }

                           this.plugin.getConfig().set(var11 + ".mode", "player");
                           this.plugin.getConfig().set(var11 + ".player", "*");
                        }

                        this.plugin.getConfig().set(var11 + ".type", var8);
                        this.plugin.getConfig().set(var11 + ".faction", var9);
                        this.plugin.getConfig().set(var11 + ".kit", var10);
                        this.plugin.getConfig().set(var11 + ".interval-seconds", 30);
                        this.plugin.getConfig().set(var11 + ".count", 1);
                        this.plugin.getConfig().set(var11 + ".max-bots", 5);
                        this.plugin.getConfig().set(var11 + ".min-radius", 8);
                        this.plugin.getConfig().set(var11 + ".radius", 24);
                        this.plugin.saveConfig();
                        this.reload();
                        this.msg(var1, "&aCreated natural spawn area &f" + var18 + "&a (" + var7 + ", type=" + var8 + ").");
                        return true;
                     }
                  }
               }
            case "remove":
            case "delete":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: /botnatural remove <name>");
                  return true;
               } else {
                  String var6 = "natural-spawns.areas." + var2[1];
                  if (!this.plugin.getConfig().contains(var6)) {
                     this.msg(var1, "&cUnknown natural spawn area: &f" + var2[1]);
                     return true;
                  }

                  this.plugin.getConfig().set(var6, null);
                  this.plugin.saveConfig();
                  this.reload();
                  this.msg(var1, "&aRemoved natural spawn area &f" + var2[1] + "&a.");
                  return true;
               }
            default:
               this.msg(
                  var1,
                  "&eUsage: /botnatural <on|off|toggle|status|loop <on|off|here>|spawn [area]|area <name> <on|off>|create <name> <player|here> [type] [faction] [kit]|remove <name>>"
               );
               return true;
         }
      }
   }

   List<String> complete(String[] var1) {
      ArrayList var2 = new ArrayList();
      String var3 = var1.length > 0 ? var1[0].toLowerCase(Locale.ROOT) : "";
      if (var1.length == 1) {
         for (String var21 : new String[]{"on", "off", "toggle", "status", "loop", "spawn", "area", "create", "remove"}) {
            if (var21.startsWith(var3)) {
               var2.add(var21);
            }
         }

         return var2;
      } else {
         ConfigurationSection var4 = this.plugin.getConfig().getConfigurationSection("natural-spawns.areas");
         String var5 = var1[1].toLowerCase(Locale.ROOT);
         if (var1.length == 2 && var3.equals("loop")) {
            for (String var27 : new String[]{"on", "off", "here"}) {
               if (var27.startsWith(var5)) {
                  var2.add(var27);
               }
            }

            return var2;
         } else if (var1.length != 2 || !var3.equals("spawn") && !var3.equals("area") && !var3.equals("remove") && !var3.equals("delete")) {
            if (var1.length == 3 && var3.equals("area")) {
               for (String var26 : new String[]{"on", "off"}) {
                  if (var26.startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                     var2.add(var26);
                  }
               }

               return var2;
            } else if (var1.length != 3 || !var3.equals("create") && !var3.equals("add")) {
               if (var1.length == 4 && (var3.equals("create") || var3.equals("add"))) {
                  for (String var25 : new String[]{"normal", "random", "void", "neutral", "frozen", "invisible", "soul"}) {
                     if (var25.startsWith(var1[3].toLowerCase(Locale.ROOT))) {
                        var2.add(var25);
                     }
                  }

                  return var2;
               } else {
                  return var2;
               }
            } else {
               for (String var9 : new String[]{"player", "here"}) {
                  if (var9.startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                     var2.add(var9);
                  }
               }

               return var2;
            }
         } else {
            if (var4 != null) {
               for (String var7 : var4.getKeys(false)) {
                  if (var7.toLowerCase(Locale.ROOT).startsWith(var5)) {
                     var2.add(var7);
                  }
               }
            }

            return var2;
         }
      }
   }

   private void msg(CommandSender var1, String var2) {
      var1.sendMessage(ChatColor.translateAlternateColorCodes('&', var2));
   }
}