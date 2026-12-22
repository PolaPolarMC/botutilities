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
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

final class NativePvPBots implements Listener {
   private final BotNick plugin;
   private final Map<UUID, NativePvPBots.BotUnit> bots = new LinkedHashMap<>();
   private final Map<String, List<ItemStack>> savedKits = new HashMap<>();
   private final Set<String> hostileFactions = new HashSet<>();
   private NativePvPBots.Preset activePreset = NativePvPBots.Preset.NORMAL;
   private Mover mover;

   NativePvPBots(BotNick var1) {
      this.plugin = var1;
   }

   void start() {
      this.mover = new Mover(this.plugin);
      this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
      this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::tick, 20L, 2L);
   }

   boolean isNativeBot(Entity var1) {
      return var1 != null && this.bots.containsKey(var1.getUniqueId());
   }

   List<NativePvPBots.BotUnit> allBots() {
      return new ArrayList<>(this.bots.values());
   }

   Set<UUID> nativeIds() {
      return new HashSet<>(this.bots.keySet());
   }

   List<NativePvPBots.BotUnit> botsInFaction(String var1) {
      ArrayList var2 = new ArrayList();
      if (var1 == null) {
         return var2;
      } else {
         String var3 = var1.toLowerCase(Locale.ROOT);

         for (NativePvPBots.BotUnit var5 : this.bots.values()) {
            if (var5.body.isValid() && !var5.body.isDead() && var3.equalsIgnoreCase(var5.faction)) {
               var2.add(var5);
            }
         }

         return var2;
      }
   }

   Set<String> factionNames() {
      HashSet var1 = new HashSet();

      for (NativePvPBots.BotUnit var3 : this.bots.values()) {
         if (var3.faction != null && !var3.faction.isEmpty()) {
            var1.add(var3.faction);
         }
      }

      return var1;
   }

   NativePvPBots.BotUnit spawnBot(Location var1, String var2, String var3, NativePvPBots.Preset var4, Player var5) {
      if (var1 != null && var1.getWorld() != null) {
         World var6 = var1.getWorld();
         Zombie var7 = (Zombie)var6.spawn(var1, Zombie.class, var0 -> {
            var0.setAdult();
            if (var0.shouldBurnInDay()) {
               var0.setPersistent(true);
            }

            var0.setCanPickupItems(true);
            var0.setCustomNameVisible(true);
         });
         var7.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, -1, 0, false, false, false));
         String var8 = var2 != null && !var2.isBlank() ? var2 : NameGen.random(6, 14, new HashSet<>());
         var7.setCustomName(ChatColor.translateAlternateColorCodes('&', var8));
         String var9 = var3 != null && !var3.isBlank() ? var3.toLowerCase(Locale.ROOT) : "default";
         NativePvPBots.Preset var10 = var4 != null ? var4 : this.activePreset;
         NativePvPBots.BotUnit var11 = new NativePvPBots.BotUnit(var7.getUniqueId(), var7, var8, var9, var10);
         var11.patrolAnchor = var1.clone();
         if (var5 != null) {
            this.equipFromPlayer(var11, var5);
         } else {
            this.equipDefaultPvPKit(var11);
         }

         this.bots.put(var11.id, var11);
         return var11;
      } else {
         return null;
      }
   }

   private void equipDefaultPvPKit(NativePvPBots.BotUnit var1) {
      EntityEquipment var2 = var1.body.getEquipment();
      if (var2 != null) {
         var2.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
         var2.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
         var2.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
         var2.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
         var2.setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD));
         var2.setItemInOffHand(new ItemStack(Material.SHIELD));
         var2.setHelmetDropChance(0.0F);
         var2.setChestplateDropChance(0.0F);
         var2.setLeggingsDropChance(0.0F);
         var2.setBootsDropChance(0.0F);
         var2.setItemInMainHandDropChance(0.0F);
         var2.setItemInOffHandDropChance(0.0F);
      }
   }

   private void equipFromPlayer(NativePvPBots.BotUnit var1, Player var2) {
      EntityEquipment var3 = var1.body.getEquipment();
      if (var3 != null) {
         ItemStack[] var4 = var2.getInventory().getArmorContents();
         if (var4.length >= 4) {
            if (var4[3] != null && !var4[3].getType().isAir()) {
               var3.setHelmet(var4[3].clone());
            }

            if (var4[2] != null && !var4[2].getType().isAir()) {
               var3.setChestplate(var4[2].clone());
            }

            if (var4[1] != null && !var4[1].getType().isAir()) {
               var3.setLeggings(var4[1].clone());
            }

            if (var4[0] != null && !var4[0].getType().isAir()) {
               var3.setBoots(var4[0].clone());
            }
         }

         ItemStack var5 = var2.getInventory().getItemInMainHand();
         if (var5 != null && !var5.getType().isAir()) {
            var3.setItemInMainHand(var5.clone());
         } else {
            var3.setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD));
         }

         ItemStack var6 = var2.getInventory().getItemInOffHand();
         if (var6 != null && !var6.getType().isAir()) {
            var3.setItemInOffHand(var6.clone());
         }
      }
   }

   private void tick() {
      if (!this.bots.isEmpty()) {
         List<UUID> var1 = new ArrayList<>();

         for (NativePvPBots.BotUnit var3 : this.bots.values()) {
            if (var3.body.isValid() && !var3.body.isDead()) {
               if (var3.cooldownTicks > 0) {
                  var3.cooldownTicks--;
               }

               LivingEntity var4 = this.resolveTarget(var3);
               if (var4 != null && var4.isValid() && !var4.isDead()) {
                  this.runCombatStep(var3, var4);
               } else if (var3.leaderId != null) {
                  Player var5 = Bukkit.getPlayer(var3.leaderId);
                  if (var5 != null && var5.isOnline() && var5.getWorld() == var3.body.getWorld()) {
                     this.followLeaderStep(var3, var5);
                  }
               } else if (var3.wander) {
                  this.wanderStep(var3);
               }
            } else {
               var1.add(var3.id);
            }
         }

         for (UUID var7 : var1) {
            this.builders.remove(var7);
         }
      }
   }

   private LivingEntity resolveTarget(NativePvPBots.BotUnit var1) {
      if (var1.targetId != null) {
         if (Bukkit.getEntity(var1.targetId) instanceof LivingEntity var3 && var3.isValid() && !var3.isDead()) {
            return var3;
         }

         Player var11 = Bukkit.getPlayer(var1.targetId);
         if (var11 != null && var11.isOnline() && !var11.isDead() && var11.getWorld() == var1.body.getWorld()) {
            return var11;
         }
      }

      double var10 = 324.0;
      LivingEntity var4 = null;
      if (var1.body.getWorld() == null) {
         return null;
      } else {
         for (NativePvPBots.BotUnit var6 : this.bots.values()) {
            if (!var6.id.equals(var1.id) && var6.body.isValid() && !var6.body.isDead() && var6.body.getWorld() == var1.body.getWorld()) {
               boolean var7 = !var1.faction.equalsIgnoreCase(var6.faction)
                  && (this.hostileFactions.contains(var1.faction + ":" + var6.faction) || var1.faction.equals("raiders"));
               if (var7) {
                  double var8 = var6.body.getLocation().distanceSquared(var1.body.getLocation());
                  if (var8 < var10) {
                     var10 = var8;
                     var4 = var6.body;
                  }
               }
            }
         }

         return var4;
      }
   }

   private void runCombatStep(NativePvPBots.BotUnit var1, LivingEntity var2) {
      Location var3 = var1.body.getLocation();
      Location var4 = var2.getLocation();
      if (var3.getWorld() == var4.getWorld()) {
         double var5 = var4.getX() - var3.getX();
         double var7 = var4.getZ() - var3.getZ();
         double var9 = Math.sqrt(var5 * var5 + var7 * var7);
         double var11 = (var1.id.hashCode() & 1) == 0 ? 1.0 : -1.0;
         long var13 = Bukkit.getCurrentTick() / 8L;
         if ((var13 & 1L) == 1L) {
            var11 = -var11;
         }

         double var15 = var9 > 0.01 ? -var7 / var9 * var11 * 0.45 * var1.preset.strafeIntensity : 0.0;
         double var17 = var9 > 0.01 ? var5 / var9 * var11 * 0.45 * var1.preset.strafeIntensity : 0.0;
         Location var19 = var4.clone().add(var15, 0.0, var17);
         if (this.mover != null && var1.body instanceof Mob var20) {
            var20.getPathfinder().moveTo(var19, 1.15);
         } else if (var9 > 1.6) {
            double var24 = Math.min(var1.preset.moveSpeed, Math.max(0.05, var9 - 1.4));
            Location var23 = var3.clone().add(var5 / Math.max(0.01, var9) * var24, 0.0, var7 / Math.max(0.01, var9) * var24);
            var23.setYaw(Mover.yawTo(var1.body.getEyeLocation(), var2.getEyeLocation()));
            var23.setPitch(Mover.pitchTo(var1.body.getEyeLocation(), var2.getEyeLocation()));
            var1.body.teleport(var23);
         }

         if (var9 <= var1.preset.attackReach && var1.cooldownTicks <= 0) {
            var1.body.swingMainHand();
            var2.damage(4.5, var1.body);
            var1.cooldownTicks = var1.preset.attackCooldownTicks;
         }
      }
   }

   private void followLeaderStep(NativePvPBots.BotUnit var1, Player var2) {
      Location var3 = var2.getLocation().clone().add(0.0, 0.0, 2.0);
      if (var1.body instanceof Mob var4 && var3.getWorld() == var1.body.getWorld()) {
         var4.getPathfinder().moveTo(var3, 1.1);
      }
   }

   private void wanderStep(NativePvPBots.BotUnit var1) {
      if (var1.patrolAnchor != null && var1.patrolAnchor.getWorld() == var1.body.getWorld()) {
         if (ThreadLocalRandom.current().nextInt(100) < 12 && var1.body instanceof Mob var2) {
            double var8 = ThreadLocalRandom.current().nextDouble(-8.0, 8.0);
            double var5 = ThreadLocalRandom.current().nextDouble(-8.0, 8.0);
            Location var7 = var1.patrolAnchor.clone().add(var8, 0.0, var5);
            var2.getPathfinder().moveTo(var7, 1.0);
         }
      }
   }

   @EventHandler
   public void onDamage(EntityDamageByEntityEvent var1) {
      if (var1.getDamager() instanceof Player var2 && this.bots.containsKey(var1.getEntity().getUniqueId())) {
         NativePvPBots.BotUnit var4 = this.bots.get(var1.getEntity().getUniqueId());
         if (var4.targetId == null) {
            var4.targetId = var2.getUniqueId();
         }
      }
   }

   @EventHandler
   public void onDeath(EntityDeathEvent var1) {
      this.builders.remove(var1.getEntity().getUniqueId());
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();

      for (NativePvPBots.BotUnit var4 : this.bots.values()) {
         if (var2.equals(var4.targetId)) {
            var4.targetId = null;
         }

         if (var2.equals(var4.leaderId)) {
            var4.leaderId = null;
         }
      }
   }

   void clearAll() {
      for (NativePvPBots.BotUnit var2 : new ArrayList<>(this.bots.values())) {
         if (var2.body.isValid()) {
            var2.body.remove();
         }
      }

      this.bots.clear();
   }

   boolean command(CommandSender var1, String[] var2) {
      if (var2.length == 0) {
         this.msg(
            var1,
            "&eUsage: &f/nbot <spawn <count> [faction] [casual|normal|sweaty]|attack <player>|follow <player>|preset <casual|normal|sweaty>|war <f1> <f2>|clear|list>"
         );
         return true;
      } else {
         String var3 = var2[0].toLowerCase(Locale.ROOT);
         switch (var3) {
            case "spawn":
               if (!(var1 instanceof Player var16)) {
                  this.msg(var1, "&cOnly a player can run /nbot spawn.");
                  return true;
               }

               int var20 = 1;
               if (var2.length >= 2) {
                  try {
                     var20 = Math.max(1, Math.min(50, Integer.parseInt(var2[1])));
                  } catch (NumberFormatException var12) {
                  }
               }

               String var22 = var2.length >= 3 ? var2[2] : "default";
               NativePvPBots.Preset var9 = var2.length >= 4 ? NativePvPBots.Preset.parse(var2[3]) : this.activePreset;

               for (int var10 = 0; var10 < var20; var10++) {
                  Location var11 = var16.getLocation().clone().add(var10 % 5 * 1.5 - 3.0, 0.0, var10 / 5 * 1.5 + 2.0);
                  this.spawnBot(var11, null, var22, var9, var16);
               }

               this.msg(var1, "&aSpawned &f" + var20 + " &anative PvP bot(s) in faction &f" + var22 + " &a(&f" + var9.name() + "&a).");
               return true;
            case "attack":
            case "hunt":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: &f/nbot attack <player>");
                  return true;
               } else {
                  Player var15 = Bukkit.getPlayerExact(var2[1]);
                  if (var15 == null) {
                     this.msg(var1, "&cPlayer not found: &f" + var2[1]);
                     return true;
                  }

                  for (NativePvPBots.BotUnit var21 : this.bots.values()) {
                     var21.targetId = var15.getUniqueId();
                  }

                  this.msg(var1, "&aAll native PvP bots are now engaging &f" + var15.getName() + "&a.");
                  return true;
               }
            case "follow":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: &f/nbot follow <player>");
                  return true;
               } else {
                  Player var14 = Bukkit.getPlayerExact(var2[1]);
                  if (var14 == null) {
                     this.msg(var1, "&cPlayer not found: &f" + var2[1]);
                     return true;
                  }

                  for (NativePvPBots.BotUnit var8 : this.bots.values()) {
                     var8.targetId = null;
                     var8.leaderId = var14.getUniqueId();
                  }

                  this.msg(var1, "&aNative PvP bots are now following &f" + var14.getName() + "&a.");
                  return true;
               }
            case "preset":
               if (var2.length < 2) {
                  this.msg(var1, "&eUsage: &f/nbot preset <casual|normal|sweaty>");
                  return true;
               }

               this.activePreset = NativePvPBots.Preset.parse(var2[1]);

               for (NativePvPBots.BotUnit var17 : this.bots.values()) {
                  var17.preset = this.activePreset;
               }

               this.msg(var1, "&aSet native PvP bot preset to &f" + this.activePreset.name() + "&a.");
               return true;
            case "war":
               if (var2.length < 3) {
                  this.msg(var1, "&eUsage: &f/nbot war <factionA> <factionB>");
                  return true;
               }

               String var6 = var2[1].toLowerCase(Locale.ROOT);
               String var7 = var2[2].toLowerCase(Locale.ROOT);
               this.hostileFactions.add(var6 + ":" + var7);
               this.hostileFactions.add(var7 + ":" + var6);
               this.msg(var1, "&aDeclared war between native factions &f" + var6 + " &aand &f" + var7 + "&a.");
               return true;
            case "clear":
               this.clearAll();
               this.msg(var1, "&aCleared all native PvP bots.");
               return true;
            case "list":
               this.msg(var1, "&aActive native PvP bots: &f" + this.bots.size() + " &a(preset: &f" + this.activePreset.name() + "&a)");
               return true;
            default:
               this.msg(var1, "&eUsage: &f/nbot <spawn|attack|follow|preset|war|clear|list>");
               return true;
         }
      }
   }

   private void msg(CommandSender var1, String var2) {
      var1.sendMessage(ChatColor.translateAlternateColorCodes('&', var2));
   }

   static final class BotUnit {
      final UUID id;
      final LivingEntity body;
      final String name;
      String faction;
      UUID targetId;
      UUID leaderId;
      NativePvPBots.Preset preset;
      int cooldownTicks;
      boolean wander;
      Location patrolAnchor;
      final Map<String, ItemStack> savedKit = new LinkedHashMap<>();

      BotUnit(UUID var1, LivingEntity var2, String var3, String var4, NativePvPBots.Preset var5) {
         this.id = var1;
         this.body = var2;
         this.name = var3;
         this.faction = var4;
         this.preset = var5;
      }
   }

   static enum Preset {
      CASUAL(0.24, 6.5, 16, 1.8, 0.25),
      NORMAL(0.35, 4.2, 10, 2.6, 0.55),
      SWEATY(0.48, 3.2, 6, 3.3, 0.88);

      final double moveSpeed;
      final double attackReach;
      final int attackCooldownTicks;
      final double strafeIntensity;
      final double critChance;

      private Preset(double nullxx, double nullxxx, int nullxxxx, double nullxxxxx, double nullxxxxxx) {
         this.moveSpeed = nullxx;
         this.attackReach = nullxxx;
         this.attackCooldownTicks = nullxxxx;
         this.strafeIntensity = nullxxxxx;
         this.critChance = nullxxxxxx;
      }

      static NativePvPBots.Preset parse(String var0) {
         if (var0 == null) {
            return NORMAL;
         } else {
            String var1 = var0.trim().toLowerCase(Locale.ROOT);

            return switch (var1) {
               case "casual", "easy" -> CASUAL;
               case "sweaty", "hard", "insane" -> SWEATY;
               default -> NORMAL;
            };
         }
      }
   }

   private final java.util.Set<UUID> builders = new java.util.HashSet<>();

   public void setBuilding(UUID id, boolean building) {
      if (id == null) return;
      if (building) this.builders.add(id);
      else this.builders.remove(id);
   }
}
