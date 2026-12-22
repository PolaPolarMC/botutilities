package com.kodari.botnick;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

final class LegionController {
   private final BotNick plugin;
   private final PvPBotApi api;
   private final Map<String, LegionController.Legion> legions = new LinkedHashMap<>();
   private Mover mover;

   LegionController(BotNick var1) {
      this.plugin = var1;
      this.api = PvPBotApi.connect(var1, "legions");
   }

   void start() {
      if (this.api != null) {
         this.mover = new Mover(this.plugin);
         this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::tick, 20L, 2L);
      }
   }

   List<String> complete(String[] var1) {
      ArrayList var2 = new ArrayList();
      if (var1.length == 1) {
         for (String var20 : new String[]{"create", "add", "target", "hunt", "style", "stop", "remove", "list"}) {
            if (var20.startsWith(var1[0].toLowerCase(Locale.ROOT))) {
               var2.add(var20);
            }
         }

         return var2;
      } else {
         String var3 = var1[0].toLowerCase(Locale.ROOT);
         if (var1.length == 2 && !var3.equals("create") && !var3.equals("list")) {
            for (String var18 : this.legions.keySet()) {
               if (var18.toLowerCase(Locale.ROOT).startsWith(var1[1].toLowerCase(Locale.ROOT))) {
                  var2.add(var18);
               }
            }

            return var2;
         } else if (var1.length != 3 || !var3.equals("target") && !var3.equals("hunt")) {
            if (var1.length == 3 && var3.equals("style")) {
               for (String var7 : new String[]{"wedge", "line", "column", "box", "flank", "surround"}) {
                  if (var7.startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                     var2.add(var7);
                  }
               }

               return var2;
            } else if (var1.length == 3 && (var3.equals("create") || var3.equals("add"))) {
               if ("all".startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                  var2.add("all");
               }

               if (this.api != null) {
                  try {
                     for (String var15 : this.api.factionNames()) {
                        if (var15.toLowerCase(Locale.ROOT).startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                           var2.add(var15);
                        }
                     }
                  } catch (Exception var8) {
                  }
               }

               for (Player var16 : Bukkit.getOnlinePlayers()) {
                  if (this.plugin.isBotEntity(var16) && var16.getName().toLowerCase(Locale.ROOT).startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                     var2.add(var16.getName());
                  }
               }

               return var2;
            } else {
               return var2;
            }
         } else {
            for (Player var5 : Bukkit.getOnlinePlayers()) {
               if (!this.plugin.isBotEntity(var5) && var5.getName().toLowerCase(Locale.ROOT).startsWith(var1[2].toLowerCase(Locale.ROOT))) {
                  var2.add(var5.getName());
               }
            }

            return var2;
         }
      }
   }

   boolean command(CommandSender var1, String[] var2) {
      if (this.api == null) {
         this.msg(var1, "&cPvPBot API is unavailable; legions cannot run.");
         return true;
      } else if (var2.length == 0) {
         this.msg(var1, "&eUsage: &f/botlegion <create|add|target|hunt|style|stop|remove|list> ...");
         return true;
      } else {
         String var3 = var2[0].toLowerCase(Locale.ROOT);
         switch (var3) {
            case "create":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: &f/botlegion create <legion> [all|faction|bot] [style]");
                  return true;
               }

               String var14 = var2[1].toLowerCase(Locale.ROOT);
               LegionController.Legion var16 = this.legions.computeIfAbsent(var14, var1x -> new LegionController.Legion(var2[1]));
               if (var2.length >= 3) {
                  var16.sources.add(var2[2].toLowerCase(Locale.ROOT));
               } else if (var16.sources.isEmpty()) {
                  var16.sources.add("all");
               }

               if (var2.length >= 4) {
                  var16.style = var2[3].toLowerCase(Locale.ROOT);
               }

               this.msg(var1, "&aLegion &f" + var16.name + " &aready (members: &f" + String.join(", ", var16.sources) + "&a, style: &f" + var16.style + "&a).");
               return true;
            case "add":
               if (var2.length < 3) {
                  this.msg(var1, "&eUsage: &f/botlegion add <legion> <all|faction|bot>");
                  return true;
               } else {
                  LegionController.Legion var13 = this.legions.get(var2[1].toLowerCase(Locale.ROOT));
                  if (var13 == null) {
                     this.msg(var1, "&cLegion not found: &f" + var2[1]);
                     return true;
                  }

                  var13.sources.add(var2[2].toLowerCase(Locale.ROOT));
                  this.msg(var1, "&aAdded &f" + var2[2] + " &ato legion &f" + var13.name + "&a.");
                  return true;
               }
            case "target":
            case "hunt":
               if (var2.length < 3) {
                  this.msg(var1, "&eUsage: &f/botlegion " + var3 + " <legion> <player> [style]");
                  return true;
               } else {
                  LegionController.Legion var12 = this.legions.get(var2[1].toLowerCase(Locale.ROOT));
                  if (var12 == null) {
                     this.msg(var1, "&cLegion not found: &f" + var2[1]);
                     return true;
                  } else {
                     Player var15 = Bukkit.getPlayerExact(var2[2]);
                     if (var15 == null) {
                        var15 = Bukkit.getPlayer(var2[2]);
                     }

                     if (var15 != null && var15.isOnline()) {
                        if (this.plugin.isBotEntity(var15)) {
                           this.msg(var1, "&cTarget must be a real player, not a bot.");
                           return true;
                        }

                        var12.targetPlayerId = var15.getUniqueId();
                        if (var2.length >= 4) {
                           var12.style = var2[3].toLowerCase(Locale.ROOT);
                        }

                        int var17 = this.assignTargetToLegion(var12, var15);
                        this.msg(
                           var1, "&aLegion &f" + var12.name + " &a(" + var17 + " bots in &f" + var12.style + "&a) is marching on &c" + var15.getName() + "&a!"
                        );
                        return true;
                     }

                     this.msg(var1, "&cTarget player not online: &f" + var2[2]);
                     return true;
                  }
               }
            case "style":
               if (var2.length < 3) {
                  this.msg(var1, "&eUsage: &f/botlegion style <legion> <wedge|line|column|box|flank|surround>");
                  return true;
               } else {
                  LegionController.Legion var11 = this.legions.get(var2[1].toLowerCase(Locale.ROOT));
                  if (var11 == null) {
                     this.msg(var1, "&cLegion not found: &f" + var2[1]);
                     return true;
                  }

                  var11.style = var2[2].toLowerCase(Locale.ROOT);
                  this.msg(var1, "&aLegion &f" + var11.name + " &aformation set to &f" + var11.style + "&a.");
                  return true;
               }
            case "stop":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: &f/botlegion stop <legion>");
                  return true;
               } else {
                  LegionController.Legion var10 = this.legions.get(var2[1].toLowerCase(Locale.ROOT));
                  if (var10 == null) {
                     this.msg(var1, "&cLegion not found: &f" + var2[1]);
                     return true;
                  }

                  this.clearTargets(var10);
                  var10.targetPlayerId = null;
                  var10.moveStates.clear();
                  this.msg(var1, "&eLegion &f" + var10.name + " &ehalted.");
                  return true;
               }
            case "remove":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: &f/botlegion remove <legion>");
                  return true;
               } else {
                  LegionController.Legion var9 = this.legions.remove(var2[1].toLowerCase(Locale.ROOT));
                  if (var9 == null) {
                     this.msg(var1, "&cLegion not found: &f" + var2[1]);
                     return true;
                  }

                  this.clearTargets(var9);
                  this.msg(var1, "&aRemoved legion &f" + var9.name + "&a.");
                  return true;
               }
            case "list":
               if (this.legions.isEmpty()) {
                  this.msg(var1, "&7No active legions.");
                  return true;
               } else {
                  for (LegionController.Legion var7 : this.legions.values()) {
                     Player var8 = var7.targetPlayerId == null ? null : Bukkit.getPlayer(var7.targetPlayerId);
                     this.msg(
                        var1,
                        "&d"
                           + var7.name
                           + " &7| members: &f"
                           + String.join(",", var7.sources)
                           + " &7| style: &f"
                           + var7.style
                           + " &7| target: &c"
                           + (var8 != null ? var8.getName() : "none")
                     );
                  }

                  return true;
               }
            default:
               this.msg(var1, "&eUsage: &f/botlegion <create|add|target|hunt|style|stop|remove|list> ...");
               return true;
         }
      }
   }

   private int assignTargetToLegion(LegionController.Legion var1, Player var2) {
      List<Object[]> var3 = this.resolveLegionBots(var1);
      int var4 = 0;

      for (Object[] var6 : var3) {
         Object var7 = var6[0];

         try {
            if (this.api.alive(var7)) {
               this.api.setForcedTarget(var7, var2);
               var4++;
            }
         } catch (Exception var9) {
         }
      }

      return var4;
   }

   private void clearTargets(LegionController.Legion var1) {
      for (Object[] var4 : this.resolveLegionBots(var1)) {
         Object var5 = var4[0];

         try {
            this.api.setForcedTarget(var5, null);
         } catch (Exception var7) {
         }
      }
   }

   private List<Object[]> resolveLegionBots(LegionController.Legion var1) {
      ArrayList var2 = new ArrayList();
      HashSet var3 = new HashSet();

      try {
         boolean var4 = var1.sources.contains("all");

         for (String var6 : this.api.factionNames()) {
            boolean var7 = var4 || var1.sources.contains(var6.toLowerCase(Locale.ROOT));

            for (Object var9 : this.api.bots(var6)) {
               UUID var10 = this.api.uuid(var9);
               if (var10 != null && !var3.contains(var10)) {
                  Player var11 = this.api.player(var9);
                  String var12 = var11 != null ? this.plugin.currentNickOf(var11) : "";
                  String var13 = var11 != null ? this.plugin.originalNameOf(var11) : "";
                  boolean var14 = var1.sources.contains(var12.toLowerCase(Locale.ROOT))
                     || var1.sources.contains(var13.toLowerCase(Locale.ROOT))
                     || var11 != null && var1.sources.contains(var11.getName().toLowerCase(Locale.ROOT));
                  if (var7 || var14) {
                     var3.add(var10);
                     var2.add(new Object[]{var9, var11, var10});
                  }
               }
            }
         }
      } catch (Exception var15) {
      }

      return var2;
   }

   private void tick() {
      if (!this.legions.isEmpty() && this.mover != null) {
         for (LegionController.Legion var2 : new ArrayList<>(this.legions.values())) {
            if (var2.targetPlayerId != null) {
               Player var3 = Bukkit.getPlayer(var2.targetPlayerId);
               if (var3 != null && var3.isOnline() && !var3.isDead()) {
                  List var4 = this.resolveLegionBots(var2);
                  if (!var4.isEmpty()) {
                     Location var5 = var3.getLocation();
                     World var6 = var5.getWorld();
                     if (var6 != null) {
                        double var7 = Math.toRadians(var5.getYaw());
                        double var9 = -Math.sin(var7);
                        double var11 = Math.cos(var7);
                        double var13 = Math.cos(var7);
                        double var15 = Math.sin(var7);
                        int var17 = var4.size();

                        for (int var18 = 0; var18 < var17; var18++) {
                           Object[] var19 = (Object[])var4.get(var18);
                           Object var20 = var19[0];
                           Player var21 = (Player)var19[1];
                           UUID var22 = (UUID)var19[2];
                           if (var21 != null && var21.isOnline() && !var21.isDead() && var21.getWorld() == var6) {
                              try {
                                 if (this.api.forcedTarget(var20) != var3) {
                                    this.api.setForcedTarget(var20, var3);
                                 }
                              } catch (Exception var39) {
                              }

                              double[] var23 = formationOffset(var2.style, var18, var17, var2.spacing, var9, var11, var13, var15);
                              double var24 = var5.getX() + var23[0];
                              double var26 = var5.getZ() + var23[1];
                              double var28 = Collide.standingY(var6, var24, var26, Math.max(var21.getLocation().getY(), var5.getY() + 2.0));
                              double var30 = Double.isNaN(var28) ? var5.getY() : var28;
                              Location var32 = new Location(var6, var24, var30, var26);
                              Location var33 = var21.getLocation();
                              double var34 = var33.distance(var5);
                              if (var34 <= 2.6) {
                                 var21.setSprinting(false);
                              } else {
                                 Mover.State var36 = var2.moveStates.computeIfAbsent(var22, var0 -> new Mover.State());
                                 Location var37 = this.mover.step(var21, var33, var32, var2.speed, 0.5, false, var36);
                                 if (var37 != null) {
                                    try {
                                       this.api.teleport(var20, var37);
                                       var21.setFallDistance(0.0F);
                                       var21.setSprinting(true);
                                    } catch (Exception var40) {
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               } else {
                  this.clearTargets(var2);
                  var2.targetPlayerId = null;
                  var2.moveStates.clear();
               }
            }
         }
      }
   }

   private static double[] formationOffset(String var0, int var1, int var2, double var3, double var5, double var7, double var9, double var11) {
      double var13 = Math.max(2.2, var3 * 1.15);
      switch (var0) {
         case "line":
            double var30 = (var2 - 1) / 2.0;
            double var36 = (var1 - var30) * var3;
            return new double[]{var9 * var36 - var5 * var13, var11 * var36 - var7 * var13};
         case "column":
            double var29 = var13 + var1 * var3;
            return new double[]{-var5 * var29, -var7 * var29};
         case "box":
            int var28 = Math.max(2, (int)Math.ceil(Math.sqrt(var2)));
            int var32 = var1 / var28;
            int var35 = var1 % var28;
            double var20 = (var28 - 1) / 2.0;
            double var22 = (var35 - var20) * var3;
            double var24 = var13 + var32 * var3;
            return new double[]{var9 * var22 - var5 * var24, var11 * var22 - var7 * var24};
         case "flank":
            int var27 = var1 % 2 == 0 ? -1 : 1;
            int var31 = var1 / 2 + 1;
            double var34 = var27 * (var13 + var31 * (var3 * 0.65));
            double var38 = (var31 - 1) * (var3 * 0.5);
            return new double[]{var9 * var34 - var5 * var38, var11 * var34 - var7 * var38};
         case "surround":
            double var26 = (Math.PI * 2) * var1 / Math.max(1, var2);
            double var33 = Math.cos(var26) * var13;
            double var37 = Math.sin(var26) * var13;
            return new double[]{var33, var37};
         case "wedge":
         default:
            int var17 = var1 == 0 ? 0 : (var1 % 2 == 1 ? -1 : 1);
            int var18 = (var1 + 1) / 2;
            double var19 = var17 * var18 * var3;
            double var21 = var13 + var18 * (var3 * 0.75);
            return new double[]{var9 * var19 - var5 * var21, var11 * var19 - var7 * var21};
      }
   }

   private void msg(CommandSender var1, String var2) {
      var1.sendMessage(ChatColor.translateAlternateColorCodes('&', var2));
   }

   private static final class Legion {
      final String name;
      final Set<String> sources = new HashSet<>();
      UUID targetPlayerId;
      String style = "wedge";
      double spacing = 2.5;
      double speed = 0.36;
      final Map<UUID, Mover.State> moveStates = new HashMap<>();

      Legion(String var1) {
         this.name = var1;
      }
   }

   void shutdown() {
      for (LegionController.Legion leg : new ArrayList<>(this.legions.values())) {
         this.clearTargets(leg);
         leg.moveStates.clear();
      }
      this.legions.clear();
   }
}
