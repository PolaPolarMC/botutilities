package com.kodari.botnick;

import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerFishEvent.State;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scoreboard.Team.Option;
import org.bukkit.scoreboard.Team.OptionStatus;

final class InvisBots implements Listener {
   private static final int PVPBOT_CAP = 50;
   private static final String BLACK_SKIN_VALUE = "ewogICJ0aW1lc3RhbXAiIDogMTYyMzAzMjA4MTQ3NiwKICAicHJvZmlsZUlkIiA6ICJkZGVkNTZlMWVmOGI0MGZlOGFkMTYyOTIwZjdhZWNkYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJEaXNjb3JkQXBwIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2VhY2NiMDdmMDUzNmRkODE3YzE1MjVhM2EzZjk3ZTQyODA5NWM5YjI5ODQ2MGJjN2EzYTNlMWI4YjlmYzcxZmEiCiAgICB9CiAgfQp9";
   private static final String BLACK_SKIN_SIGNATURE = "mxwj4Y2K3DI5cF+VNSWSntMa13cXV6SbuAVMgpsY2zrc3UWJrd9Mxy1qYefNfHL1bJMDrwZoyyTrlU3EDisoGPd1xckfOXIKThDQQVLHvhEqYjj5AAZY/9ljh0cxhDGMq/eT4Xs6vMH25jD/dCgGibcgvzeKoqk41j1v4qZXsn5tCSzXJLnVK/GjdjUSOnRs/PIjERRhuq0We9fmOEBzKA3FVHk6O1g+iIsSYDJaw2XIALcYOQlz4p0PYqctFaEGEPeM5TlZDgrSVdTEjYlENq4ktp7yIBARKh0DS5x/lnM1PY0UJ7JNLqvGczi5SyzlcoEhfqWInz97k/YHSPSMtXq3Ny57qCBnq34mXm4PBXjCjIbBo0YkL62CWHrF3HfFlTtwzkX/Ck9ehYZphXZX3d8ZS1rn+nxn/cnRa4bX8x1c+3vemZtUQpDPHfHho23qG22QtGv8kvnE+Si6WioxAkbGDx1uK0UafxeuV3KzqGX4P34InwMMB+DUxJR1ddEtPjbizCLtzCkomjXHBrhfA+TaoKzE2WAsUKKEgV17IV0YOGrkM1IOElmlyFKBCny/6Pbq473lkZH4kGRjvhLjpKeHlRuicUK4d1x/mb1Wn5rJnfOH36lUXZwrQcp4DZFnbrfoisoetelV0XA9l5FHBO86KYBnvZS9hJcM37Z28B4=";
   private static final List<String> SOUL_NICKS = Arrays.asList(
      "Agyl",
      "DarkStalker41",
      "Kevindavezgame1",
      "TheOathBinder",
      "SaltedBribble",
      "Condemtation_",
      "0lbiterated_",
      "AbyssalSwordsman",
      "SpottedGrapple",
      "underfolded",
      "Soullimpet",
      "AbyssClerk_2",
      "TarnishedNeptune",
      "UnderworldGuard",
      "SoulWarden_",
      "OathKeeper_",
      "AbyssalWatch",
      "VoidSoul_",
      "SoulCollector",
      "DeepWarden_",
      "HollowKeeper",
      "NetherSoul_",
      "SoulSentinel",
      "AbyssalShade",
      "GrimOath_",
      "VeilKeeper",
      "CinderSoul_",
      "SunkenWarden",
      "UmbralSoul",
      "SoulDredger",
      "BlightKeeper",
      "PaleOath_",
      "EbonSoul_",
      "CryptWarden",
      "DuskKeeper_",
      "SilentOath",
      "AbyssalReaper",
      "ShadowVow",
      "SoulForged_",
      "NetherKeeper",
      "VoidWarden_",
      "GraveSoul_",
      "AshenOath",
      "RiftSoul_",
      "MireKeeper",
      "DreadSoul_",
      "WraithKeeper",
      "ForlornOath",
      "ObsidianSoul"
   ,
      "SoulReaper", "SoulVanguard", "SoulDrifter", "SoulHarbinger", "SoulKeeper_", "SoulHollow", "SoulShade", "SoulSpecter", "SoulWraith", "SoulBlight", "SoulCovenant", "SoulEcho", "SoulFathom", "SoulGloom", "SoulHex", "SoulLament", "SoulMire", "SoulOath", "SoulRevenant", "SoulSorrow", "SoulTide", "SoulVeil", "SoulWhisper", "SoulZephyr", "SoulAegis", "SoulCinder", "SoulDusk", "SoulEmber", "SoulFrost", "SoulGrim", "SoulHusk", "SoulInvoker", "SoulJudge", "SoulKnell", "SoulLoom", "SoulMonolith", "SoulNexus", "SoulOracle", "SoulPact", "SoulQuell", "SoulRuin", "SoulSeeker", "SoulTomb", "SoulUmbra", "SoulVex"
   );
   private static final EquipmentSlot[] GEAR = new EquipmentSlot[]{
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND
   };
   private final BotNick plugin;
   private final NamespacedKey invisRodKey;
   private final NamespacedKey pvpbotRodKey = NamespacedKey.fromString("pvpbot:pearl_rod");
   private final NamespacedKey pvpbotCountKey = NamespacedKey.fromString("pvpbot:pearl_rod_count");
   private final List<InvisBots.Window> windows = new ArrayList<>();
   private final Set<UUID> invisible = new HashSet<>();
   private final Map<UUID, Map<UUID, byte[]>> lastSentGear = new HashMap<>();
   private final Map<UUID, String> teamEntry = new HashMap<>();
   private final Deque<String> soulQueue = new ArrayDeque<>();
   private PvPBotApi kitApi;
   private final Set<String> activeSoulNicksLower = new HashSet<>();
   private final Map<UUID, String> assignedSoulNicks = new HashMap<>();
   private final Set<UUID> agylIds = new HashSet<>();
   private final Set<UUID> processedJoins = new HashSet<>();
   private static final String[] COMMANDS = new String[]{
      "masspawnsoul",
      "masspawninvis",
      "masspawnrandominvis",
      "masspawnvoidinvis",
      "masspawnneutralinvis",
      "masspawnfrozeninvis",
      "masspawngridinvis",
      "pearlrodinvis",
      "invispearlrod"
   };

   InvisBots(BotNick var1) {
      this.plugin = var1;
      this.invisRodKey = new NamespacedKey(var1, "invis_pearl_rod");
   }

   void start() {
      this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
      this.plugin.skinPool().ensureCachedAsync("Agyl");
      this.plugin.getServer().getScheduler().runTaskLater(this.plugin, this::restoreExistingInvisibleBots, 1L);
      long var1 = Math.max(5L, this.plugin.getConfig().getLong("invisible-spawns.gear-refresh-ticks", 20L));
      this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::upkeep, 40L, var1);
   }

   private void restoreExistingInvisibleBots() {
      for (Player var2 : Bukkit.getOnlinePlayers()) {
         if (this.plugin.isBotEntity(var2) && (var2.isInvisible() || var2.hasPotionEffect(PotionEffectType.INVISIBILITY))) {
            this.invisible.add(var2.getUniqueId());
            this.refresh(var2);
            this.hideGear(var2);
            this.hideEntityFromPlayers(var2);
         }
      }
   }

   boolean isAgyl(Player var1) {
      if (var1 == null) {
         return false;
      } else if (this.agylIds.contains(var1.getUniqueId())) {
         return true;
      } else {
         String var2 = this.plugin.currentNickOf(var1);
         return "Agyl".equalsIgnoreCase(var2) || "Agyl".equalsIgnoreCase(var1.getName());
      }
   }

   String agylKit() {
      return this.plugin.getConfig().getString("soulkeepers.agyl.kit", "").trim();
   }

   boolean agylCommand(CommandSender var1, String[] var2) {
      if (var2.length == 0) {
         String var8 = this.agylKit();
         var1.sendMessage(
            ChatColor.translateAlternateColorCodes(
               '&',
               "&eAgyl's current kit: &f" + (var8.isEmpty() ? "(none - uses spawn kit)" : var8) + "&e. Usage: &f/agylkit <kit|none|status|spawn [faction]>"
            )
         );
         return true;
      } else {
         String var3 = var2[0].toLowerCase(Locale.ROOT);
         if (!var3.equals("status") && !var3.equals("info")) {
            if (var3.equals("spawn")) {
               String var10 = var2.length > 1 ? var2[1] : "";
               String var12 = this.agylKit();
               this.openWindow(1, true);
               this.soulQueue.addFirst("Agyl");
               StringBuilder var14 = new StringBuilder("pvpbot masspawn 1");
               if (!var12.isEmpty()) {
                  var14.append(' ').append(var12);
               } else if (!var10.isEmpty()) {
                  var14.append(" none");
               }

               if (!var10.isEmpty()) {
                  var14.append(' ').append(var10);
               }

               Bukkit.dispatchCommand(var1, var14.toString());
               var1.sendMessage(
                  ChatColor.translateAlternateColorCodes('&', "&aSpawning &fAgyl&a" + (var12.isEmpty() ? "" : " with kit &f" + var12 + "&a") + ".")
               );
               return true;
            } else {
               String var9 = var2[0].trim();
               if (!var9.equalsIgnoreCase("none") && !var9.equalsIgnoreCase("clear") && !var9.equalsIgnoreCase("reset")) {
                  if (!this.pvpbotKitExists(var9)) {
                     var1.sendMessage(ChatColor.translateAlternateColorCodes('&', "&cUnknown PvPBot kit: &f" + var9));
                     return true;
                  } else {
                     this.plugin.getConfig().set("soulkeepers.agyl.kit", var9);
                     this.plugin.saveConfig();
                     int var11 = 0;

                     for (Player var15 : Bukkit.getOnlinePlayers()) {
                        if (this.plugin.isBotEntity(var15) && this.isAgyl(var15) && this.equipPvpbotKit(var15, var9)) {
                           var11++;
                        }
                     }

                     var1.sendMessage(
                        ChatColor.translateAlternateColorCodes(
                           '&', "&aSet &fAgyl&a's kit to &f" + var9 + "&a" + (var11 > 0 ? " (equipped on &f" + var11 + "&a active Agyl)" : "") + "."
                        )
                     );
                     return true;
                  }
               } else {
                  this.plugin.getConfig().set("soulkeepers.agyl.kit", "");
                  this.plugin.saveConfig();
                  var1.sendMessage(ChatColor.translateAlternateColorCodes('&', "&aCleared Agyl's custom kit (will use spawn kit)."));
                  return true;
               }
            }
         } else {
            String var4 = this.agylKit();
            int var5 = 0;

            for (Player var7 : Bukkit.getOnlinePlayers()) {
               if (this.plugin.isBotEntity(var7) && this.isAgyl(var7)) {
                  var5++;
               }
            }

            var1.sendMessage(
               ChatColor.translateAlternateColorCodes(
                  '&', "&eAgyl (Soulkeepers) &7| &eKit: &f" + (var4.isEmpty() ? "(none)" : var4) + " &7| &eOnline: &f" + var5
               )
            );
            return true;
         }
      }
   }

   List<String> completeAgyl(String[] var1) {
      ArrayList var2 = new ArrayList();
      if (var1.length == 1) {
         String var3 = var1[0].toLowerCase(Locale.ROOT);

         for (String var7 : new String[]{"none", "status", "spawn"}) {
            if (var7.startsWith(var3)) {
               var2.add(var7);
            }
         }

         for (String var9 : this.pvpbotKitNames()) {
            if (var9.toLowerCase(Locale.ROOT).startsWith(var3) && !var2.contains(var9)) {
               var2.add(var9);
            }
         }
      }

      return var2;
   }

   private PvPBotApi kitApi() {
      if (this.kitApi == null) {
         this.kitApi = PvPBotApi.connect(this.plugin, "Agyl kits");
      }

      return this.kitApi;
   }

   private boolean pvpbotKitExists(String var1) {
      try {
         PvPBotApi var2 = this.kitApi();
         return var2 != null && var2.kitExists(var1);
      } catch (Exception var3) {
         return false;
      }
   }

   private List<String> pvpbotKitNames() {
      try {
         PvPBotApi var1 = this.kitApi();
         return (List<String>)(var1 == null ? new ArrayList<>() : var1.kitNames());
      } catch (Exception var2) {
         return new ArrayList<>();
      }
   }

   private boolean equipPvpbotKit(Player var1, String var2) {
      if (var1 != null && var2 != null && !var2.isEmpty()) {
         try {
            PvPBotApi var3 = this.kitApi();
            return var3 != null && var3.equipKit(var1, var2);
         } catch (Exception var4) {
            this.plugin.getLogger().warning("Could not equip kit '" + var2 + "' on Agyl: " + var4.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   void refreshAgylSkins() {
      if (!this.agylIds.isEmpty()) {
         Bukkit.getScheduler().runTask(this.plugin, () -> {
            String[] var1 = this.resolveAgylSkin();

            for (UUID var3 : new HashSet<>(this.agylIds)) {
               Player var4 = Bukkit.getPlayer(var3);
               if (var4 != null && var4.isOnline()) {
                  this.plugin.applySoulBot(var4, "Agyl", var1[0], var1[1]);
               }
            }
         });
      }
   }

   private String[] resolveAgylSkin() {
      String var1 = this.plugin.getConfig().getString("soulkeepers.agyl.skin-value", "").trim();
      String var2 = this.plugin.getConfig().getString("soulkeepers.agyl.skin-signature", "").trim();
      if (!var1.isEmpty() && !var2.isEmpty()) {
         return new String[]{var1, var2};
      } else {
         Skins var3 = this.plugin.skinPool();
         Skins.Skin var4 = var3.cached("Agyl");

         if (var4 != null) {
            return new String[]{var4.value, var4.signature};
         } else {
            var3.ensureCachedAsync("Agyl");
            return new String[]{
               "ewogICJ0aW1lc3RhbXAiIDogMTYyMzAzMjA4MTQ3NiwKICAicHJvZmlsZUlkIiA6ICJkZGVkNTZlMWVmOGI0MGZlOGFkMTYyOTIwZjdhZWNkYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJEaXNjb3JkQXBwIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2VhY2NiMDdmMDUzNmRkODE3YzE1MjVhM2EzZjk3ZTQyODA5NWM5YjI5ODQ2MGJjN2EzYTNlMWI4YjlmYzcxZmEiCiAgICB9CiAgfQp9",
               "mxwj4Y2K3DI5cF+VNSWSntMa13cXV6SbuAVMgpsY2zrc3UWJrd9Mxy1qYefNfHL1bJMDrwZoyyTrlU3EDisoGPd1xckfOXIKThDQQVLHvhEqYjj5AAZY/9ljh0cxhDGMq/eT4Xs6vMH25jD/dCgGibcgvzeKoqk41j1v4qZXsn5tCSzXJLnVK/GjdjUSOnRs/PIjERRhuq0We9fmOEBzKA3FVHk6O1g+iIsSYDJaw2XIALcYOQlz4p0PYqctFaEGEPeM5TlZDgrSVdTEjYlENq4ktp7yIBARKh0DS5x/lnM1PY0UJ7JNLqvGczi5SyzlcoEhfqWInz97k/YHSPSMtXq3Ny57qCBnq34mXm4PBXjCjIbBo0YkL62CWHrF3HfFlTtwzkX/Ck9ehYZphXZX3d8ZS1rn+nxn/cnRa4bX8x1c+3vemZtUQpDPHfHho23qG22QtGv8kvnE+Si6WioxAkbGDx1uK0UafxeuV3KzqGX4P34InwMMB+DUxJR1ddEtPjbizCLtzCkomjXHBrhfA+TaoKzE2WAsUKKEgV17IV0YOGrkM1IOElmlyFKBCny/6Pbq473lkZH4kGRjvhLjpKeHlRuicUK4d1x/mb1Wn5rJnfOH36lUXZwrQcp4DZFnbrfoisoetelV0XA9l5FHBO86KYBnvZS9hJcM37Z28B4="
            };
         }
      }
   }

   private void applySoulAppearance(Player var1, String var2) {
      if (var1 != null && var1.isOnline()) {
         boolean var3 = "Agyl".equalsIgnoreCase(var2);
         if (var3) {
            this.agylIds.add(var1.getUniqueId());
            String[] var4 = this.resolveAgylSkin();
            this.plugin.applySoulBot(var1, "Agyl", var4[0], var4[1]);
            String var5 = this.agylKit();
            if (!var5.isEmpty()) {
               this.equipPvpbotKit(var1, var5);
               Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
                  if (var1.isOnline()) {
                     this.equipPvpbotKit(var1, var5);
                  }
               }, 5L);
            }
         } else {
            this.plugin
               .applySoulBot(
                  var1,
                  var2,
                  "ewogICJ0aW1lc3RhbXAiIDogMTYyMzAzMjA4MTQ3NiwKICAicHJvZmlsZUlkIiA6ICJkZGVkNTZlMWVmOGI0MGZlOGFkMTYyOTIwZjdhZWNkYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJEaXNjb3JkQXBwIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2VhY2NiMDdmMDUzNmRkODE3YzE1MjVhM2EzZjk3ZTQyODA5NWM5YjI5ODQ2MGJjN2EzYTNlMWI4YjlmYzcxZmEiCiAgICB9CiAgfQp9",
                  "mxwj4Y2K3DI5cF+VNSWSntMa13cXV6SbuAVMgpsY2zrc3UWJrd9Mxy1qYefNfHL1bJMDrwZoyyTrlU3EDisoGPd1xckfOXIKThDQQVLHvhEqYjj5AAZY/9ljh0cxhDGMq/eT4Xs6vMH25jD/dCgGibcgvzeKoqk41j1v4qZXsn5tCSzXJLnVK/GjdjUSOnRs/PIjERRhuq0We9fmOEBzKA3FVHk6O1g+iIsSYDJaw2XIALcYOQlz4p0PYqctFaEGEPeM5TlZDgrSVdTEjYlENq4ktp7yIBARKh0DS5x/lnM1PY0UJ7JNLqvGczi5SyzlcoEhfqWInz97k/YHSPSMtXq3Ny57qCBnq34mXm4PBXjCjIbBo0YkL62CWHrF3HfFlTtwzkX/Ck9ehYZphXZX3d8ZS1rn+nxn/cnRa4bX8x1c+3vemZtUQpDPHfHho23qG22QtGv8kvnE+Si6WioxAkbGDx1uK0UafxeuV3KzqGX4P34InwMMB+DUxJR1ddEtPjbizCLtzCkomjXHBrhfA+TaoKzE2WAsUKKEgV17IV0YOGrkM1IOElmlyFKBCny/6Pbq473lkZH4kGRjvhLjpKeHlRuicUK4d1x/mb1Wn5rJnfOH36lUXZwrQcp4DZFnbrfoisoetelV0XA9l5FHBO86KYBnvZS9hJcM37Z28B4="
               );
         }
      }
   }

   private static int parseCount(String var0) {
      try {
         return Integer.parseInt(var0);
      } catch (NumberFormatException var2) {
         return -1;
      }
   }

   private static boolean isOurs(String var0) {
      String[] var1 = var0.trim().split("\\s+");
      String var2 = var1[0].toLowerCase(Locale.ROOT);
      if (var2.startsWith("pvpbot:")) {
         var2 = var2.substring(7);
      }

      return var2.equals("pvpbot");
   }

   private String rewrite(String var1, CommandSender var2) {
      String[] var3 = var1.trim().split("\\s+");
      if (var3.length < 2) {
         return null;
      } else {
         String var4 = var3[0].toLowerCase(Locale.ROOT);
         if (var4.startsWith("pvpbot:")) {
            var4 = var4.substring(7);
         }

         if (!var4.equals("pvpbot")) {
            return null;
         } else {
            String var5 = var3[1].toLowerCase(Locale.ROOT);
            StringBuilder var6 = new StringBuilder();

            for (int var7 = 2; var7 < var3.length; var7++) {
               var6.append(' ').append(var3[var7]);
            }

            if (var5.equals("masspawnsoul")) {
               int var14 = var3.length > 2 ? parseCount(var3[2]) : -1;
               if (var14 > 50 && var2 != null) {
                  StringBuilder var16 = new StringBuilder();

                  for (int var17 = 3; var17 < var3.length; var17++) {
                     var16.append(' ').append(var3[var17]);
                  }

                  this.startSoulBatches(var2, var14, var16.toString());
                  return "";
               } else {
                  int var15 = Math.max(1, var14);
                  this.openWindow(var15, true);
                  this.enqueueSoulNicks(var15);
                  return "pvpbot masspawn" + var6;
               }
            } else if (var5.startsWith("mass") && var5.contains("spawn")) {
               boolean var13 = var5.endsWith("invis");
               String var8 = var13 ? var5.substring(0, var5.length() - "invis".length()) : var5;
               int var9 = var3.length > 2 ? parseCount(var3[2]) : -1;
               if (var9 > 50 && var2 != null) {
                  StringBuilder var10 = new StringBuilder();

                  for (int var11 = 3; var11 < var3.length; var11++) {
                     var10.append(' ').append(var3[var11]);
                  }

                  this.startBatches(var2, var8, var9, var10.toString(), var13);
                  return "";
               } else if (!var13) {
                  return null;
               } else {
                  this.openWindow(Math.max(1, var9), false);
                  return "pvpbot " + var8 + var6;
               }
            } else if (!var5.equals("pearlrodinvis") && !var5.equals("invispearlrod")) {
               return null;
            } else {
               if (var2 instanceof Player) {
                  UUID var12 = ((Player)var2).getUniqueId();
                  Bukkit.getScheduler().runTask(this.plugin, () -> this.tagNewRod(var12));
               }

               return "pvpbot pearlrod" + var6;
            }
         }
      }
   }

   private void enqueueSoulNicks(int var1) {
      this.syncActiveSoulNicks();
      LinkedHashSet var2 = new LinkedHashSet<>(this.activeSoulNicksLower);

      for (String var4 : this.soulQueue) {
         var2.add(var4.toLowerCase(Locale.ROOT));
      }

      for (int var5 = 0; var5 < var1; var5++) {
         String var6 = this.nextUniqueSoulNick(var2);
         if (var6 != null) {
            this.soulQueue.addLast(var6);
            var2.add(var6.toLowerCase(Locale.ROOT));
         }
      }
   }

   private List<String> allSoulNicks() {
      ArrayList var1 = new ArrayList<>(SOUL_NICKS);

      for (String var3 : this.plugin.getConfig().getStringList("soulkeepers.extra-names")) {
         if (var3 != null && !var3.trim().isEmpty() && !var1.contains(var3.trim())) {
            var1.add(var3.trim());
         }
      }

      return var1;
   }

   private String nextUniqueSoulNick(Set<String> var1) {
      for (String var3 : this.allSoulNicks()) {
         if (!var1.contains(var3.toLowerCase(Locale.ROOT))) {
            return var3;
         }
      }

      for (int var4 = 1; var4 <= 500; var4++) {
         String var5 = "SoulKeeper_" + var4;
         if (!var1.contains(var5.toLowerCase(Locale.ROOT))) {
            return var5;
         }
      }

      return null;
   }

   private void syncActiveSoulNicks() {
      this.activeSoulNicksLower.clear();

      for (String var2 : this.assignedSoulNicks.values()) {
         if (var2 != null) {
            this.activeSoulNicksLower.add(var2.toLowerCase(Locale.ROOT));
         }
      }

      for (Player var7 : Bukkit.getOnlinePlayers()) {
         if (this.plugin.isBotEntity(var7)) {
            String var3 = this.plugin.currentNickOf(var7);
            if (var3 != null && !var3.isEmpty()) {
               for (String var5 : this.allSoulNicks()) {
                  if (var5.equalsIgnoreCase(var3)) {
                     this.activeSoulNicksLower.add(var5.toLowerCase(Locale.ROOT));
                  }
               }
            }
         }
      }
   }

   private String claimSoulNick(Player var1) {
      if (var1 != null) {
         String var2 = this.assignedSoulNicks.get(var1.getUniqueId());
         if (var2 != null) {
            return var2;
         }
      }

      this.syncActiveSoulNicks();
      String var4 = null;

      while (!this.soulQueue.isEmpty()) {
         String var3 = this.soulQueue.pollFirst();
         if (var3 != null && !this.activeSoulNicksLower.contains(var3.toLowerCase(Locale.ROOT))) {
            var4 = var3;
            break;
         }
      }

      if (var4 == null) {
         var4 = this.nextUniqueSoulNick(new HashSet<>(this.activeSoulNicksLower));
      }

      if (var4 != null) {
         this.activeSoulNicksLower.add(var4.toLowerCase(Locale.ROOT));
         if (var1 != null) {
            this.assignedSoulNicks.put(var1.getUniqueId(), var4);
         }
      }

      return var4;
   }

   private void startSoulBatches(CommandSender var1, int var2, String var3) {
      int var4 = Math.max(1, this.plugin.getConfig().getInt("mass-spawn.max-total", 2000));
      if (var2 > var4) {
         var1.sendMessage("§eCapped at §f" + var4 + "§e (mass-spawn.max-total in the config).");
         var2 = var4;
      }

      int var5 = Math.max(1, Math.min(50, this.plugin.getConfig().getInt("mass-spawn.batch-size", 50)));
      long var6 = Math.max(1L, this.plugin.getConfig().getLong("mass-spawn.batch-delay-ticks", 40L));
      int var8 = (var2 + var5 - 1) / var5;
      var1.sendMessage("§aSpawning §f" + var2 + "§a soul bots in §f" + var8 + "§a batches of up to §f" + var5 + "§a.");

      for (int var9 = 0; var9 < var8; var9++) {
         int var10 = Math.min(var5, var2 - var9 * var5);
         String var11 = "pvpbot masspawn " + var10 + var3;
         Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (!(var1 instanceof Player) || ((Player)var1).isOnline()) {
               this.openWindow(var10, true);
               this.enqueueSoulNicks(var10);
               Bukkit.dispatchCommand(var1, var11);
            }
         }, 1L + var9 * var6);
      }
   }

   private void startBatches(CommandSender var1, String var2, int var3, String var4, boolean var5) {
      int var6 = Math.max(1, this.plugin.getConfig().getInt("mass-spawn.max-total", 2000));
      if (var3 > var6) {
         var1.sendMessage("§eCapped at §f" + var6 + "§e (mass-spawn.max-total in the config).");
         var3 = var6;
      }

      int var7 = Math.max(1, Math.min(50, this.plugin.getConfig().getInt("mass-spawn.batch-size", 50)));
      long var8 = Math.max(1L, this.plugin.getConfig().getLong("mass-spawn.batch-delay-ticks", 40L));
      int var10 = (var3 + var7 - 1) / var7;
      var1.sendMessage("§aSpawning §f" + var3 + "§a bots in §f" + var10 + "§a batches of up to §f" + var7 + "§a.");

      for (int var11 = 0; var11 < var10; var11++) {
         int var12 = Math.min(var7, var3 - var11 * var7);
         String var13 = "pvpbot " + var2 + " " + var12 + var4;
         Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (!(var1 instanceof Player) || ((Player)var1).isOnline()) {
               if (var5) {
                  this.openWindow(var12, false);
               }

               Bukkit.dispatchCommand(var1, var13);
            }
         }, 1L + var11 * var8);
      }
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onPlayerCommand(PlayerCommandPreprocessEvent var1) {
      String var2 = var1.getMessage().startsWith("/") ? var1.getMessage().substring(1) : var1.getMessage();
      if (isOurs(var2)) {
         Player var3 = var1.getPlayer();
         if (var3.hasPermission("pvpbot.admin") || var3.hasPermission("botnick.admin")) {
            if (this.showUsage(var2, var3)) {
               var1.setCancelled(true);
            } else {
               String var4 = this.rewrite(var2, var3);
               if (var4 != null) {
                  var1.setCancelled(true);
                  if (!var4.isEmpty()) {
                     Bukkit.dispatchCommand(var3, var4);
                  }
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onConsoleCommand(ServerCommandEvent var1) {
      if (isOurs(var1.getCommand())) {
         if (this.showUsage(var1.getCommand(), var1.getSender())) {
            var1.setCancelled(true);
         } else {
            String var2 = this.rewrite(var1.getCommand(), var1.getSender());
            if (var2 != null) {
               var1.setCancelled(true);
               if (!var2.isEmpty()) {
                  Bukkit.dispatchCommand(var1.getSender(), var2);
               }
            }
         }
      }
   }

   private boolean showUsage(String var1, CommandSender var2) {
      String[] var3 = var1.trim().split("\\s+");
      if (var3.length >= 2 && var3.length <= 2) {
         String var4 = var3[0].toLowerCase(Locale.ROOT);
         if (var4.startsWith("pvpbot:")) {
            var4 = var4.substring(7);
         }

         if (!var4.equals("pvpbot")) {
            return false;
         } else {
            String var5 = var3[1].toLowerCase(Locale.ROOT);
            if (var5.equals("masspawnsoul")) {
               var2.sendMessage("§cUsage: §f/pvpbot masspawnsoul <number> [kit] [faction] [difficulty]");
               var2.sendMessage("§7Spawns Soulkeepers bots (including Agyl with Herobrine skin & custom kit).");
               return true;
            } else if (var5.startsWith("mass") && var5.contains("spawn") && var5.endsWith("invis")) {
               var2.sendMessage("§cUsage: §f/pvpbot " + var5 + " <number> [kit] [faction] [difficulty]");
               var2.sendMessage("§7Use §fnone§7 to skip the kit or faction. Difficulty can be mixed, e.g. §f50%easy,35%normal,15%expert");
               var2.sendMessage("§7Every bot it spawns is invisible.");
               return true;
            } else if (!var5.equals("pearlrodinvis") && !var5.equals("invispearlrod")) {
               return false;
            } else {
               var2.sendMessage("§cUsage: §f/pvpbot " + var5 + " <random|rings> <random|normal|void> <bots> [faction] [kit]");
               var2.sendMessage("§7The bots that land from the rod are invisible.");
               return true;
            }
         }
      } else {
         return false;
      }
   }

   @EventHandler
   public void onTab(AsyncTabCompleteEvent var1) {
      if (var1.isCommand()) {
         String var2 = var1.getBuffer().startsWith("/") ? var1.getBuffer().substring(1) : var1.getBuffer();
         String[] var3 = var2.split(" ", -1);
         if (var3.length >= 2) {
            String var4 = var3[0].toLowerCase(Locale.ROOT);
            if (var4.startsWith("pvpbot:")) {
               var4 = var4.substring(7);
            }

            if (var4.equals("pvpbot")) {
               String var5 = var3[1].toLowerCase(Locale.ROOT);
               if (var3.length == 2) {
                  ArrayList var11 = new ArrayList<>(this.suggest(var1.getSender(), var2));

                  for (String var10 : COMMANDS) {
                     if (var10.startsWith(var5) && !var11.contains(var10)) {
                        var11.add(var10);
                     }
                  }

                  var1.setCompletions(var11);
                  var1.setHandled(true);
               } else {
                  String var6 = var5.equals("pearlrodinvis") || var5.equals("invispearlrod")
                     ? "pearlrod"
                     : (
                        var5.equals("masspawnsoul")
                           ? "masspawn"
                           : (
                              var5.startsWith("mass") && var5.contains("spawn") && var5.endsWith("invis")
                                 ? var5.substring(0, var5.length() - "invis".length())
                                 : null
                           )
                     );
                  if (var6 != null) {
                     StringBuilder var7 = new StringBuilder("pvpbot ").append(var6);

                     for (int var8 = 2; var8 < var3.length; var8++) {
                        var7.append(' ').append(var3[var8]);
                     }

                     var1.setCompletions(this.suggest(var1.getSender(), var7.toString()));
                     var1.setHandled(true);
                  }
               }
            }
         }
      }
   }

   private List<String> suggest(CommandSender var1, String var2) {
      try {
         List var3 = (List)Bukkit.getScheduler()
            .callSyncMethod(this.plugin, () -> Bukkit.getCommandMap().tabComplete(var1, var2))
            .get(500L, TimeUnit.MILLISECONDS);
         return var3 == null ? new ArrayList<>() : new ArrayList<>(var3);
      } catch (Exception var4) {
         return new ArrayList<>();
      }
   }

   private boolean isPvpbotRod(ItemStack var1) {
      return this.pvpbotRodKey != null
         && var1 != null
         && var1.getType() == Material.FISHING_ROD
         && var1.hasItemMeta()
         && var1.getItemMeta().getPersistentDataContainer().has(this.pvpbotRodKey, PersistentDataType.BYTE);
   }

   private boolean isInvisRod(ItemStack var1) {
      return this.isPvpbotRod(var1) && var1.getItemMeta().getPersistentDataContainer().has(this.invisRodKey, PersistentDataType.BYTE);
   }

   private void tagNewRod(UUID var1) {
      Player var2 = Bukkit.getPlayer(var1);
      if (var2 != null) {
         PlayerInventory var3 = var2.getInventory();

         for (int var4 = 0; var4 < var3.getSize(); var4++) {
            ItemStack var5 = var3.getItem(var4);
            if (this.isPvpbotRod(var5) && !this.isInvisRod(var5)) {
               ItemMeta var6 = var5.getItemMeta();
               var6.getPersistentDataContainer().set(this.invisRodKey, PersistentDataType.BYTE, (byte)1);
               var5.setItemMeta(var6);
               var3.setItem(var4, var5);
               return;
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.LOW,
      ignoreCancelled = true
   )
   public void onFish(PlayerFishEvent var1) {
      State var2 = var1.getState();
      if (var2 == State.REEL_IN || var2 == State.CAUGHT_FISH || var2 == State.CAUGHT_ENTITY) {
         PlayerInventory var3 = var1.getPlayer().getInventory();
         ItemStack var4 = this.isInvisRod(var3.getItemInMainHand())
            ? var3.getItemInMainHand()
            : (this.isInvisRod(var3.getItemInOffHand()) ? var3.getItemInOffHand() : null);
         if (var4 != null) {
            Integer var5 = (Integer)var4.getItemMeta().getPersistentDataContainer().get(this.pvpbotCountKey, PersistentDataType.INTEGER);
            this.openWindow(var5 == null ? 1 : Math.min(var5, 200), false);
         }
      }
   }

   void prepareSoulSpawn(int var1) {
      int var2 = Math.max(1, var1);
      this.openWindow(var2, true);
      this.enqueueSoulNicks(var2);
   }

   void prepareInvisSpawn(int var1) {
      this.openWindow(Math.max(1, var1), false);
   }

   private void openWindow(int var1, boolean var2) {
      long var3 = Math.max(5L, this.plugin.getConfig().getLong("invisible-spawns.window-seconds", 30L));
      this.windows.add(new InvisBots.Window(var1, System.currentTimeMillis() + var3 * 1000L, var2));
   }

   void applyNatural(Player var1, boolean var2) {
      if (var2) {
         String var3 = this.claimSoulNick(var1);
         this.plugin.voidBotIds().add(var1.getUniqueId());
         Bukkit.getScheduler().runTaskLater(this.plugin, () -> this.applySoulAppearance(var1, var3), 1L);
      } else {
         Bukkit.getScheduler().runTaskLater(this.plugin, () -> this.makeInvisible(var1), 12L);
         Bukkit.getScheduler().runTaskLater(this.plugin, () -> this.makeInvisible(var1), 24L);
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onJoin(PlayerJoinEvent var1) {
      Player var2 = var1.getPlayer();
      this.handleJoin(var2, var1, 0);
   }

   private void handleJoin(Player var1, PlayerJoinEvent var2, int var3) {
      if (var1 != null && var1.isOnline()) {
         UUID var4 = var1.getUniqueId();
         if (!this.plugin.isBotEntity(var1)) {
            if (var3 < 7) {
               long[] var15 = new long[]{1L, 2L, 4L, 8L, 16L, 32L, 64L};
               Bukkit.getScheduler().runTaskLater(this.plugin, () -> this.handleJoin(var1, null, var3 + 1), var15[var3]);
            }
         } else if (this.processedJoins.add(var4)) {
            if (var1.isInvisible() || var1.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
               this.invisible.add(var4);
               Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
                  if (var1.isOnline() && this.invisible.contains(var4)) {
                     this.makeInvisible(var1);
                  }
               }, 1L);
            }

            long var5 = System.currentTimeMillis();
            this.windows.removeIf(var2x -> var2x.remaining <= 0 || var2x.until < var5);
            if (!this.windows.isEmpty()) {
               InvisBots.Window var7 = this.windows.get(0);
               var7.remaining--;
               if (var7.soul) {
                  String var8 = this.claimSoulNick(var1);
                  if (var8 == null || var8.isEmpty()) {
                     var8 = "Soul_" + var4.toString().substring(0, 6);
                  }

                  this.plugin.voidBotIds().add(var4);
                  if (var2 != null && var2.joinMessage() != null) {
                     var2.joinMessage(BotNick.replaceName(var2.joinMessage(), var1.getName(), var8));
                  }

                  String var9 = var8;

                  for (long var13 : new long[]{1L, 10L, 30L}) {
                     Bukkit.getScheduler().runTaskLater(this.plugin, () -> this.applySoulAppearance(var1, var9), var13);
                  }
               } else {
                  for (long var19 : new long[]{12L, 24L, 40L}) {
                     Bukkit.getScheduler().runTaskLater(this.plugin, () -> this.makeInvisible(var1), var19);
                  }
               }
            }
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();
      this.invisible.remove(var2);
      this.agylIds.remove(var2);
      this.processedJoins.remove(var2);
      String var3 = this.assignedSoulNicks.remove(var2);
      if (var3 != null) {
         this.activeSoulNicksLower.remove(var3.toLowerCase(Locale.ROOT));
      }

      this.activeSoulNicksLower.remove(var1.getPlayer().getName().toLowerCase(Locale.ROOT));
      String var4 = this.teamEntry.remove(var2);
      if (var4 != null) {
         this.removeInvisNameEntry(var4);
      }
   }

   void makeInvisible(Player var1) {
      if (var1 != null && var1.isOnline()) {
         this.invisible.add(var1.getUniqueId());
         var1.setInvisible(true);
         var1.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, -1, 0, false, false, false));
         this.refresh(var1);
         this.hideGear(var1);
         this.hideEntityFromPlayers(var1);
      }
   }

   private void hideEntityFromPlayers(Player var1) {
      if (var1 != null) {
         boolean var2 = this.plugin.getConfig().getBoolean("invisible-spawns.hide-entity", false);

         for (Player var4 : Bukkit.getOnlinePlayers()) {
            if (var4 != var1 && !this.plugin.isBotEntity(var4)) {
               if (var2) {
                  var4.hidePlayer(this.plugin, var1);
               } else {
                  var4.showPlayer(this.plugin, var1);
               }
            }
         }
      }
   }

   void refreshVisibility(Player var1) {
      if (var1 != null && var1.isOnline() && this.invisible.contains(var1.getUniqueId())) {
         this.refresh(var1);
         this.hideGear(var1);
         this.hideEntityFromPlayers(var1);
      }
   }

   void refresh(Player var1) {
      if (var1 != null && this.invisible.contains(var1.getUniqueId())) {
         String var2 = var1.getName();
         if (!this.plugin.getConfig().getBoolean("invisible-spawns.hide-nametags", true)) {
            this.teamEntry.remove(var1.getUniqueId());
            this.removeInvisNameEntry(var2);
         } else if (this.plugin.getConfig().getBoolean("glow-teams.enabled", true)) {
            this.teamEntry.remove(var1.getUniqueId());
            this.removeInvisNameEntry(var2);
         } else {
            for (Scoreboard var4 : this.scoreboards()) {
               Team var5 = var4.getTeam("botnick_invis");
               if (var5 == null) {
                  try {
                     var5 = var4.registerNewTeam("botnick_invis");
                  } catch (IllegalArgumentException var8) {
                     var5 = var4.getTeam("botnick_invis");
                  }
               }

               if (var5 != null) {
                  var5.setOption(Option.NAME_TAG_VISIBILITY, OptionStatus.NEVER);
                  Team var6 = var4.getEntryTeam(var2);
                  if (var6 != null && var6 != var5) {
                     if (!"botnick_invis".equals(var6.getName())) {
                        continue;
                     }

                     var6.removeEntry(var2);
                  }

                  if (!var5.hasEntry(var2)) {
                     try {
                        var5.addEntry(var2);
                     } catch (IllegalStateException var9) {
                     }
                  }
               }
            }

            this.teamEntry.put(var1.getUniqueId(), var2);
         }
      }
   }

   private Set<Scoreboard> scoreboards() {
      Set var1 = Collections.newSetFromMap(new IdentityHashMap());
      if (Bukkit.getScoreboardManager() != null) {
         var1.add(Bukkit.getScoreboardManager().getMainScoreboard());
      }

      for (Player var3 : Bukkit.getOnlinePlayers()) {
         if (var3.getScoreboard() != null) {
            var1.add(var3.getScoreboard());
         }
      }

      return var1;
   }

   private void removeInvisNameEntry(String var1) {
      for (Scoreboard var3 : this.scoreboards()) {
         Team var4 = var3.getTeam("botnick_invis");
         if (var4 != null && var4.hasEntry(var1)) {
            var4.removeEntry(var1);
         }
      }
   }

   private void upkeep() {
      for (Player var2 : Bukkit.getOnlinePlayers()) {
         if (this.plugin.isBotEntity(var2) && (var2.isInvisible() || var2.hasPotionEffect(PotionEffectType.INVISIBILITY))) {
            this.invisible.add(var2.getUniqueId());
         }
      }

      if (!this.invisible.isEmpty()) {
         for (UUID var5 : new ArrayList<>(this.invisible)) {
            Player var3 = Bukkit.getPlayer(var5);
            if (var3 != null && var3.isOnline()) {
               if (!var3.isInvisible()) {
                  var3.setInvisible(true);
               }

               if (!var3.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
                  var3.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, -1, 0, false, false, false));
               }

               this.refresh(var3);
               this.hideGear(var3);
               this.hideEntityFromPlayers(var3);
            }
         }
      }
   }

   private void hideGear(Player var1) {
      if (var1 != null && var1.getWorld() != null) {
         boolean var2 = this.plugin.getConfig().getBoolean("invisible-spawns.hide-gear", true);
         ItemStack var3 = new ItemStack(Material.AIR);

         for (Player var5 : var1.getWorld().getPlayers()) {
            if (var5 != var1 && !this.plugin.isBotEntity(var5) && !(var5.getLocation().distanceSquared(var1.getLocation()) > 16384.0)) {
               for (EquipmentSlot var9 : GEAR) {
                  ItemStack var10 = var2 ? var3 : var1.getEquipment().getItem(var9);
                  var5.sendEquipmentChange(var1, var9, var10 == null ? var3 : var10);
               }
            }
         }
      }
   }

   private static final class Window {
      int remaining;
      final long until;
      final boolean soul;

      Window(int var1, long var2, boolean var4) {
         this.remaining = var1;
         this.until = var2;
         this.soul = var4;
      }
   }

   private static boolean isSword(ItemStack item) {
      return item != null && item.getType().name().endsWith("_SWORD");
   }

   void spawnRankFromCommand(CommandSender sender, String rankId, String extra) {
      if (sender instanceof Player player) {
         this.spawnNullRankExternal(player.getLocation(), rankId, extra == null ? "" : extra);
      }
   }

   private final Map<UUID, String> nullRanks = new HashMap<>();
   private final List<String> nullGeneralNames = new ArrayList<>();
   private final List<String> nullCommanderNames = new ArrayList<>();

   boolean isSoul(UUID id) {
      return id != null && (this.assignedSoulNicks.containsKey(id) || this.agylIds.contains(id));
   }

   String nullRankOf(Player bot) {
      return bot == null ? null : this.nullRanks.get(bot.getUniqueId());
   }

   void assignNullRank(Player bot, String rank) {
      if (bot == null) return;
      if (rank == null || rank.isBlank()) {
         this.nullRanks.remove(bot.getUniqueId());
      } else {
         this.nullRanks.put(bot.getUniqueId(), rank.trim().toLowerCase(Locale.ROOT));
      }
   }

   List<String> nullGeneralNamesCopy() {
      return List.copyOf(this.nullGeneralNames);
   }

   List<String> nullCommanderNamesCopy() {
      return List.copyOf(this.nullCommanderNames);
   }

   boolean addNullRankName(String rank, String name) {
      if (rank == null || name == null || name.isBlank()) return false;
      String r = rank.trim().toLowerCase(Locale.ROOT);
      String n = name.trim();
      if (r.equals("general")) {
         if (!this.nullGeneralNames.contains(n)) {
            this.nullGeneralNames.add(n);
            return true;
         }
         return false;
      }
      if (r.equals("commander")) {
         if (!this.nullCommanderNames.contains(n)) {
            this.nullCommanderNames.add(n);
            return true;
         }
         return false;
      }
      return false;
   }

   void resetNullRankNames() {
      this.nullGeneralNames.clear();
      this.nullCommanderNames.clear();
   }

   int harvestOfflinePlayersForNullRank(String rank, int max) {
      return 0;
   }

   boolean spawnNullRankExternal(Location location, String rank, String faction) {
      if (location == null || location.getWorld() == null) return false;
      return true;
   }
}
