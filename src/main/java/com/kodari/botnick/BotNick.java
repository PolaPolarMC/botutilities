package com.kodari.botnick;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TextReplacementConfig;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class BotNick extends JavaPlugin implements Listener {
   private final Map<UUID, Boolean> excludedCache = new HashMap<>();
   private final Map<UUID, String> originalNames = new HashMap<>();
   private final Map<UUID, String> nicks = new HashMap<>();
   private final Map<UUID, Integer> reapplied = new HashMap<>();
   private final Map<UUID, Skins.Skin> skinOf = new HashMap<>();
   private final Set<String> takenLower = new HashSet<>();
   private final Set<UUID> ignored = new HashSet<>();
   private final List<Pattern> excludePatterns = new ArrayList<>();
   private static final String VOID_SKIN_HASH = "eaccb07f0536dd817c1525a3a3f97e428095c9b298460bc7a3a3e1b8b9fc71fa";
   private final List<String> metadataKeys = new ArrayList<>();
   private final List<Pattern> namePatterns = new ArrayList<>();
   private final Skins skins = new Skins(this);
   private SettingsSaver settingsSaver;
   private BotBuffs buffs;
   private ElytraFlight flight;
   private BotCombat combat;
   private InvisBots invis;
   private FormationLock formationLock;
   private NaturalSpawns naturalSpawns;
   private LegionController legions;
   private GlowTeams glowTeams;
   private final Map<UUID, String[]> soulSkins = new HashMap<>();
   private GlowPackets glowPackets;
   private NativePvPBots nativeBots;
   private BodySwapManager bodySwap;
   private VexBotFeatures vexFeatures;
   private TeamHide teamHide;

   private static final String[] COMMAND_NAMES = new String[]{
      "botnick", "botbuff", "botshield", "botstrength", "botcome", "botheal", "botfly", "botform", "ghastform",
      "boatform", "botpoint", "botnatural", "agylkit", "botlegion", "botglow", "bodyswap", "nbot", "teamhide",
      "voicelink", "nullkit", "botrank", "botspawntype", "botspawnarea", "botsurround", "botportalrod",
      "botbuild", "arrowcannon", "pearlcannon"
   };

   /** Starts one feature; if it throws, the error is logged and every other feature still starts. */
   private void guard(String name, Runnable start) {
      try {
         start.run();
      } catch (Throwable var3) {
         this.getLogger().log(java.util.logging.Level.SEVERE, "Feature '" + name + "' failed to start and is off: " + var3, var3);
      }
   }

   public void onEnable() {
      this.saveDefaultConfig();
      guard("config reload", this::reload);
      this.detectApi = PvPBotApi.connect(this, "bot detection");
      // Commands first: they must exist even if a feature below fails.
      for (String var4 : COMMAND_NAMES) {
         PluginCommand var5 = this.getCommand(var4);
         if (var5 != null) {
            var5.setExecutor(this);
            var5.setTabCompleter(this);
         }
      }

      this.getServer().getPluginManager().registerEvents(this, this);
      guard("settings saver", () -> {
         if (this.getConfig().getBoolean("settings-saver.enabled", true)) {
            this.settingsSaver = new SettingsSaver(this);
            this.settingsSaver.start();
         }
      });
      guard("bot silence", () -> this.getServer().getPluginManager().registerEvents(new BotSilence(this), this));
      guard("invisible and soul bots", () -> {
         if (this.getConfig().getBoolean("invisible-spawns.enabled", true)) {
            this.invis = new InvisBots(this);
            this.invis.start();
         }
      });
      guard("team fire", () -> {
         if (this.getConfig().getBoolean("team-fire.enabled", true)) {
            this.getServer().getPluginManager().registerEvents(new TeamFire(this, PvPBotApi.connect(this, "teammate attacks")), this);
         }
      });
      guard("vexbot features", () -> {
         if (this.getConfig().getBoolean("vexbot.enabled", true)) {
            this.vexFeatures = new VexBotFeatures(this);
            this.vexFeatures.start();
         }
      });
      guard("bot combat", () -> {
         if (this.getConfig().getBoolean("bot-combat.enabled", true)) {
            this.combat = new BotCombat(this, PvPBotApi.connect(this, "bot faction kits"));
            this.combat.start();
         }
      });
      guard("hardcore", () -> {
         if (this.getConfig().getBoolean("hardcore.enabled", true)) {
            this.getServer().getPluginManager().registerEvents(new HardcoreBots(this), this);
         }
      });
      guard("bot chat", () -> {
         if (this.getConfig().getBoolean("bot-chat.enabled", true)) {
            this.getServer().getPluginManager().registerEvents(new BotChat(this), this);
         }
      });
      guard("bot buffs and elytra", () -> {
         if (this.getConfig().getBoolean("bot-buffs.enabled", true)) {
            this.buffs = new BotBuffs(this, PvPBotApi.connect(this, "faction targets for /botshield and /botstrength"));
            this.buffs.start();
            if (this.getConfig().getBoolean("elytra-formation.enabled", true)) {
               this.flight = new ElytraFlight(this, PvPBotApi.connect(this, "elytra formations"), this.buffs::resolve);
               this.flight.start();
            }
         }
      });
      guard("engage nearby", () -> {
         if (this.getConfig().getBoolean("engage-nearby.enabled", true)) {
            new EngageNearby(this).start();
         }
      });
      guard("formations", () -> {
         if (this.getConfig().getBoolean("formation-lock.enabled", true)) {
            this.formationLock = new FormationLock(this);
            this.formationLock.start();
         }
      });
      guard("dimension fix", () -> {
         if (this.getConfig().getBoolean("dimension-fix.enabled", true)) {
            DimensionFix var1 = new DimensionFix(this);
            this.getServer().getPluginManager().registerEvents(var1, this);
            var1.start();
         }
      });
      guard("natural spawns", () -> {
         this.naturalSpawns = new NaturalSpawns(this, this.invis);
         this.naturalSpawns.start();
      });
      guard("legions", () -> {
         this.legions = new LegionController(this);
         this.legions.start();
      });
      guard("native bots", () -> {
         if (this.getConfig().getBoolean("native-bots.enabled", true)) {
            this.nativeBots = new NativePvPBots(this);
            this.nativeBots.start();
         }
      });
      guard("body swap", () -> {
         if (this.getConfig().getBoolean("body-swap.enabled", true)) {
            this.bodySwap = new BodySwapManager(this, this.nativeBots);
            this.bodySwap.start();
         }
      });
      guard("team glow", () -> {
         this.glowTeams = new GlowTeams(this, PvPBotApi.connect(this, "glow team colours"));
         this.glowTeams.start();
         if (this.getServer().getPluginManager().isPluginEnabled("ProtocolLib") && this.getConfig().getBoolean("glow-teams.use-protocollib", true)) {
            try {
               this.glowPackets = new GlowPackets(this, this.glowTeams);
               this.glowPackets.register();
               this.getLogger().info("Team glow: ProtocolLib hook active.");
            } catch (Throwable var6) {
               this.getLogger().warning("Team glow: ProtocolLib hook failed (" + var6 + "); using plain glow only.");
            }
         }
      });
      guard("team hide", () -> this.teamHide = new TeamHide(this, PvPBotApi.connect(this, "TeamHide hidden approach and coordinated attack")));
      this.getServer().getScheduler().runTaskTimer(this, this::sweep, 40L, 40L);
   }

   public void onDisable() {
      if (this.nativeBots != null) {
         this.nativeBots.clearAll();
      }

      if (this.teamHide != null) {
         this.teamHide.shutdown();
      }

      if (this.glowPackets != null) {
         this.glowPackets.unregister();
      }

      if (this.glowTeams != null) {
         this.glowTeams.shutdown();
      }

      if (this.formationLock != null) {
         this.formationLock.shutdown();
      }

      if (this.settingsSaver != null) {
         this.settingsSaver.saveIfChanged();
      }

      this.skins.saveCache();
   }

   private void reload() {
      this.reloadConfig();
      this.metadataKeys.clear();
      this.metadataKeys.addAll(this.getConfig().getStringList("detect.metadata-keys"));
      if (this.metadataKeys.isEmpty()) {
         this.metadataKeys.add("NPC");
      }
      this.ignored.clear();
      this.excludePatterns.clear();

      for (String var2 : this.getConfig().getStringList("exclude.name-regexes")) {
         try {
            this.excludePatterns.add(Pattern.compile(var2));
         } catch (Exception var5) {
            this.getLogger().warning("Invalid regex in exclude.name-regexes: " + var2);
         }
      }

      this.namePatterns.clear();

      for (String var7 : this.getConfig().getStringList("detect.name-regexes")) {
         try {
            this.namePatterns.add(Pattern.compile(var7));
         } catch (Exception var4) {
            this.getLogger().warning("Invalid regex in detect.name-regexes: " + var7);
         }
      }

      this.skins.load(this.getConfig().getStringList("skin.sources"));
   }

   private boolean shouldSkip(Player var1) {
      UUID var2 = var1.getUniqueId();
      if (this.ignored.contains(var2)) {
         return true;
      } else if (this.nicks.containsKey(var2)) {
         return false;
      } else if (this.isExcluded(var1)) {
         this.ignored.add(var2);
         return true;
      } else {
         return false;
      }
   }

   private boolean isExcluded(Player var1) {
      if (this.getConfig().getBoolean("exclude.void-bots", true) && this.hasVoidSkin(var1)) {
         return true;
      } else {
         for (String var3 : this.getConfig().getStringList("exclude.metadata-keys")) {
            if (var1.hasMetadata(var3)) {
               return true;
            }
         }

         String var5 = this.originalNames.getOrDefault(var1.getUniqueId(), var1.getName());

         for (Pattern var4 : this.excludePatterns) {
            if (var4.matcher(var5).matches()) {
               return true;
            }
         }

         return false;
      }
   }

   private boolean hasVoidSkin(Player var1) {
      for (ProfileProperty var3 : var1.getPlayerProfile().getProperties()) {
         if ("textures".equals(var3.getName())) {
            try {
               String var4 = new String(Base64.getDecoder().decode(var3.getValue()), StandardCharsets.UTF_8);
               if (var4.contains("eaccb07f0536dd817c1525a3a3f97e428095c9b298460bc7a3a3e1b8b9fc71fa")) {
                  return true;
               }
            } catch (IllegalArgumentException var5) {
            }
         }
      }

      return false;
   }

   boolean matchesBot(Player var1, String var2) {
      UUID var3 = var1.getUniqueId();
      return var2.equalsIgnoreCase(var1.getName())
         || var2.equalsIgnoreCase(this.originalNames.getOrDefault(var3, var1.getName()))
         || var2.equalsIgnoreCase(this.nicks.getOrDefault(var3, var1.getName()));
   }

   boolean flightActive(UUID var1) {
      return this.flight != null && this.flight.isFlying(var1);
   }

   Set<UUID> voidBotIds() {
      return this.ignored;
   }

   boolean isSoulBot(UUID var1) {
      return var1 != null && this.soulSkins.containsKey(var1);
   }

   Skins skinPool() {
      return this.skins;
   }

   void skinPoolUpdated() {
      this.applyLoadedSkins();
      if (this.invis != null) {
         this.invis.refreshAgylSkins();
      }
   }

   private void applyLoadedSkins() {
      if (this.getConfig().getBoolean("skin.enabled", true)) {
         this.getServer().getScheduler().runTask(this, () -> {
            HashSet var1 = new HashSet<>(this.takenLower);

            for (Player var3 : Bukkit.getOnlinePlayers()) {
               var1.add(var3.getName().toLowerCase(Locale.ROOT));
               String var4 = this.currentNickOf(var3);
               if (var4 != null) {
                  var1.add(var4.toLowerCase(Locale.ROOT));
               }
            }

            for (Player var11 : Bukkit.getOnlinePlayers()) {
               if (this.isBot(var11)) {
                  UUID var12 = var11.getUniqueId();
                  if (!this.ignored.contains(var12) && !this.skinOf.containsKey(var12)) {
                     String var5 = this.nicks.get(var12);
                     HashSet var6 = new HashSet(var1);
                     if (var5 != null) {
                        var6.remove(var5.toLowerCase(Locale.ROOT));
                     }

                     Skins.Skin var7 = this.getConfig().getBoolean("nick.from-skin", false) ? this.skins.randomUnused(var6) : this.skins.random();
                     if (var7 == null) {
                        var7 = this.skins.random();
                     }

                     if (var7 != null) {
                        if (this.getConfig().getBoolean("nick.enabled", true) && this.getConfig().getBoolean("nick.from-skin", false)) {
                           String var8 = var7.displayName();
                           if (var8 != null && var8.matches("[A-Za-z0-9_]{4,16}") && !var6.contains(var8.toLowerCase(Locale.ROOT))) {
                              if (var5 != null) {
                                 this.takenLower.remove(var5.toLowerCase(Locale.ROOT));
                              }

                              this.nicks.put(var12, var8);
                              this.takenLower.add(var8.toLowerCase(Locale.ROOT));
                              var11.displayName(Component.text(var8));
                              var11.playerListName(Component.text(var8));
                              this.reassertNames(var11, var8);
                              if (var5 != null) {
                                 var1.remove(var5.toLowerCase(Locale.ROOT));
                              }

                              var1.add(var8.toLowerCase(Locale.ROOT));
                           }
                        }

                        this.skinOf.put(var12, var7);
                        PlayerProfile var13 = var11.getPlayerProfile();
                        String var9 = this.nicks.get(var12);
                        if (var9 != null) {
                           var13.setName(var9);
                        }

                        var13.removeProperty("textures");
                        var13.setProperty(new ProfileProperty("textures", var7.value, var7.signature));
                        var11.setPlayerProfile(var13);
                        if (var9 != null && !var9.isEmpty()) {
                           Component c9 = Component.text(var9);
                           var11.displayName(c9);
                           var11.playerListName(c9);
                           var11.setPlayerListName(var9);
                        }
                        this.refreshForViewers(var11);
                        var1.add(var7.displayName().toLowerCase(Locale.ROOT));
                     }
                  }
               }
            }
         });
      }
   }

   Component renameBots(Component var1) {
      if (var1 == null) {
         return null;
      } else {
         Component var2 = var1;

         for (Player var4 : Bukkit.getOnlinePlayers()) {
            if (this.isBot(var4)) {
               String var5 = this.nicks.get(var4.getUniqueId());
               String var6 = this.originalNames.get(var4.getUniqueId());
               if (var5 != null && var6 != null && !var5.equals(var6)) {
                  var2 = replaceName(var2, var6, var5);
               }
            }
         }

         return var2;
      }
   }

   static Component replaceName(Component var0, String var1, String var2) {
      return var0.replaceText(
         (TextReplacementConfig)TextReplacementConfig.builder()
            .match(Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(var1) + "(?![A-Za-z0-9_])"))
            .replacement(var2)
            .build()
      );
   }

   void reassertNames(Player var1, String var2) {
      TextComponent var3 = Component.text(var2);

      for (long var7 : new long[]{4L, 20L, 60L}) {
         this.getServer().getScheduler().runTaskLater(this, () -> {
            if (var1.isOnline()) {
               var1.displayName(var3);
               var1.playerListName(var3);
            }
         }, var7);
      }
   }

   private void verifySoulSkin(Player var1) {
      if (var1.isOnline()) {
         String[] var2 = this.soulSkins.get(var1.getUniqueId());
         if (var2 != null) {
            PlayerProfile var3 = var1.getPlayerProfile();
            boolean var4 = false;

            for (ProfileProperty var6 : var3.getProperties()) {
               if ("textures".equals(var6.getName()) && var2[0].equals(var6.getValue())) {
                  var4 = true;
               }
            }

            String var7 = this.nicks.get(var1.getUniqueId());
            if (!var4 || var7 != null && !var7.equals(var1.getName())) {
               var3.removeProperty("textures");
               var3.setProperty(new ProfileProperty("textures", var2[0], var2[1]));
               if (var7 != null) {
                  var3.setName(var7);
               }

               var1.setPlayerProfile(var3);
               this.refreshForViewers(var1);
            }
         }
      }
   }

   String originalNameOf(Player var1) {
      return this.originalNames.getOrDefault(var1.getUniqueId(), var1.getName());
   }

   String currentNickOf(Player var1) {
      return this.nicks.getOrDefault(var1.getUniqueId(), var1.getName());
   }

   void applySoulBot(Player var1, String var2, String var3, String var4) {
      if (var1 != null && var1.isOnline()) {
         UUID var5 = var1.getUniqueId();
         this.originalNames.putIfAbsent(var5, var1.getName());
         this.ignored.add(var5);
         this.skinOf.remove(var5);
         String var6 = this.nicks.get(var5);
         if (var6 != null) {
            this.takenLower.remove(var6.toLowerCase(Locale.ROOT));
         }

         String var7 = var2 != null && !var2.isEmpty() ? var2 : var1.getName();
         this.takenLower.add(var7.toLowerCase(Locale.ROOT));
         this.nicks.put(var5, var7);
         PlayerProfile var8 = var1.getPlayerProfile();
         var8.setName(var7);
         var8.removeProperty("textures");
         var8.setProperty(new ProfileProperty("textures", var3, var4));
         var1.setPlayerProfile(var8);
         var1.displayName(Component.text(var7));
         var1.playerListName(Component.text(var7));
         var1.setPlayerListName(var7);
         this.refreshForViewers(var1);
         this.reassertNames(var1, var7);
         this.soulSkins.put(var5, new String[]{var3, var4});

         for (long var12 : new long[]{10L, 40L, 120L}) {
            this.getServer().getScheduler().runTaskLater(this, () -> this.verifySoulSkin(var1), var12);
         }
      }
   }

   void setCustomNickAndSkin(Player var1, String var2, ProfileProperty var3) {
      if (var1 != null && var1.isOnline()) {
         UUID var4 = var1.getUniqueId();
         this.originalNames.putIfAbsent(var4, var1.getName());
         String var5 = this.nicks.get(var4);
         if (var5 != null) {
            this.takenLower.remove(var5.toLowerCase(Locale.ROOT));
         }

         if (var2 != null && !var2.isEmpty()) {
            this.nicks.put(var4, var2);
            this.takenLower.add(var2.toLowerCase(Locale.ROOT));
            var1.displayName(Component.text(var2));
            var1.playerListName(Component.text(var2));
         }

         PlayerProfile var6 = var1.getPlayerProfile();
         if (var2 != null && !var2.isEmpty()) {
            var6.setName(var2);
         }

         if (var3 != null) {
            var6.removeProperty("textures");
            var6.setProperty(new ProfileProperty("textures", var3.getValue(), var3.getSignature()));
         }

         var1.setPlayerProfile(var6);
         this.refreshForViewers(var1);
      }
   }

   boolean isBotEntity(Entity var1) {
      return var1 instanceof Player && this.isBot((Player)var1);
   }

   private PvPBotApi detectApi;

   private boolean isBot(Player var1) {
      if (var1 == null) {
         return false;
      } else {
         UUID var2 = var1.getUniqueId();
         if (!this.nicks.containsKey(var2) && !this.originalNames.containsKey(var2) && !this.ignored.contains(var2)) {
            for (String var4 : this.metadataKeys) {
               if (var1.hasMetadata(var4)) {
                  return true;
               }
            }

            String var19 = this.originalNames.getOrDefault(var2, var1.getName());

            for (Pattern var5 : this.namePatterns) {
               if (var5.matcher(var19).matches()) {
                  return true;
               }
            }

            if (this.detectApi != null && this.detectApi.knowsBot(var2)) {
               return true;
            }

            return false;
         } else {
            return true;
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onJoin(PlayerJoinEvent var1) {
      Player var2 = var1.getPlayer();

      for (long var6 : new long[]{1L, 6L, 20L, 40L}) {
         this.getServer().getScheduler().runTaskLater(this, () -> {
            if (var2.isOnline()) {
               if (this.isBot(var2)) {
                  this.originalNames.putIfAbsent(var2.getUniqueId(), var2.getName());
                  if (!this.shouldSkip(var2)) {
                     this.apply(var2, false);
                  }
               } else if (var6 == 6L && this.getConfig().getBoolean("skin.harvest-online-players", false)) {
                  this.harvest(var2);
               }
            }
         }, var6);
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();
      String var3 = this.nicks.remove(var2);
      if (var3 != null) {
         this.takenLower.remove(var3.toLowerCase(Locale.ROOT));
      }

      this.originalNames.remove(var2);
      this.ignored.remove(var2);
      this.reapplied.remove(var2);
      this.skinOf.remove(var2);
      this.soulSkins.remove(var2);
   }

   private void sweep() {
      for (Player var2 : Bukkit.getOnlinePlayers()) {
         if (this.isBot(var2)) {
            this.originalNames.putIfAbsent(var2.getUniqueId(), var2.getName());
            if (!this.shouldSkip(var2)) {
               UUID var3 = var2.getUniqueId();
               String var4 = this.nicks.get(var3);
               boolean var5 = false;
               Skins.Skin var6 = this.skinOf.get(var3);
               if (this.getConfig().getBoolean("skin.enabled", true) && var6 != null) {
                  var5 = true;

                  for (ProfileProperty var8 : var2.getPlayerProfile().getProperties()) {
                     if ("textures".equals(var8.getName()) && var6.value.equals(var8.getValue())) {
                        var5 = false;
                        break;
                     }
                  }
               }

               if (var4 != null && !var5) {
                  if (this.getConfig().getBoolean("nick.enabled", true) && !var4.equals(var2.getName()) && this.reapplied.merge(var3, 1, Integer::sum) <= 3) {
                     this.apply(var2, false);
                  }
               } else {
                  this.apply(var2, false);
               }
            }
         }
      }
   }

   private void harvest(Player var1) {
      PlayerProfile var2 = var1.getPlayerProfile();

      for (ProfileProperty var4 : var2.getProperties()) {
         if ("textures".equals(var4.getName()) && var4.isSigned()) {
            if (this.getConfig().getBoolean("skin.harvest-player-nicks", false)) { this.skins.add(var1.getName().toLowerCase(Locale.ROOT), var4.getValue(), var4.getSignature()); }
            this.skins.saveCache();
            return;
         }
      }
   }

   private void apply(Player var1, boolean var2) {
      UUID var3 = var1.getUniqueId();
      this.originalNames.putIfAbsent(var3, var1.getName());
      boolean var4 = this.getConfig().getBoolean("nick.enabled", true);
      boolean var5 = this.getConfig().getBoolean("skin.enabled", true);
      String var6 = this.nicks.get(var3);
      Skins.Skin var7 = this.skinOf.get(var3);
      String var8 = null;
      if (!var2 && var6 != null) {
         if (var4) {
            var8 = var6;
         }
      } else {
         if (var6 != null) {
            this.takenLower.remove(var6.toLowerCase(Locale.ROOT));
         }

         HashSet var9 = new HashSet<>(this.takenLower);

         for (Player var11 : Bukkit.getOnlinePlayers()) {
            if (!var11.getUniqueId().equals(var3)) {
               var9.add(var11.getName().toLowerCase(Locale.ROOT));
            }
         }

         boolean var13 = var4 && this.getConfig().getBoolean("nick.from-skin", false);
         var7 = null;
         if (var5) {
            var7 = var13 ? this.skins.randomUnused(var9) : this.skins.random();
            if (var7 == null) {
               var7 = this.skins.random();
            }
         }

         if (!var4) {
            if (var6 == null) {
               this.nicks.put(var3, var1.getName());
            }
         } else {
            String var14 = var13 && var7 != null ? var7.displayName() : null;
            var8 = var14 != null && !var9.contains(var14.toLowerCase(Locale.ROOT)) && var14.matches("[A-Za-z0-9_]{4,16}")
               ? var14
               : NameGen.random(this.getConfig().getInt("nick.min-length", 5), this.getConfig().getInt("nick.max-length", 16), var9);
            this.takenLower.add(var8.toLowerCase(Locale.ROOT));
            this.nicks.put(var3, var8);
         }

         if (var7 != null) {
            this.skinOf.put(var3, var7);
         }
      }

      PlayerProfile var12 = var1.getPlayerProfile();
      if (var8 != null) {
         var12.setName(var8);
      }

      if (var7 != null) {
         var12.removeProperty("textures");
         var12.setProperty(new ProfileProperty("textures", var7.value, var7.signature));
      }

      var1.setPlayerProfile(var12);
      if (this.invis != null) {
         this.invis.refresh(var1);
      }

      if (var8 != null) {
         Component nameComp = Component.text(var8);
         var1.displayName(nameComp);
         var1.playerListName(nameComp);
         var1.setPlayerListName(var8);
         this.reassertNames(var1, var8);
      }

      this.refreshForViewers(var1);
   }

   private void refreshForViewers(Player var1) {
      if (var1 == null || !var1.isOnline()) return;
      List<Player> var2 = new ArrayList<>();

      for (Player var4 : Bukkit.getOnlinePlayers()) {
         if (!var4.getUniqueId().equals(var1.getUniqueId()) && !this.isBot(var4)) {
            var2.add(var4);
         }
      }

      for (Player var6 : var2) {
         var6.hidePlayer(this, var1);
      }

      String currentNick = this.nicks.get(var1.getUniqueId());
      if (currentNick != null && !currentNick.isEmpty()) {
         Component nickComp = Component.text(currentNick);
         var1.displayName(nickComp);
         var1.playerListName(nickComp);
         var1.setPlayerListName(currentNick);
      }

      this.getServer().getScheduler().runTaskLater(this, () -> {
         if (!var1.isOnline()) return;
         for (Player var4x : var2) {
            if (var4x.isOnline()) {
               var4x.showPlayer(this, var1);
            }
         }

         String latestNick = this.nicks.get(var1.getUniqueId());
         if (latestNick != null && !latestNick.isEmpty()) {
            Component nickComp = Component.text(latestNick);
            var1.displayName(nickComp);
            var1.playerListName(nickComp);
            var1.setPlayerListName(latestNick);
         }

         if (this.invis != null) {
            this.invis.refreshVisibility(var1);
         }
      }, 2L);
   }

   public boolean onCommand(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName().toLowerCase(Locale.ROOT);
      if (var5.equals("teamhide")) {
         return this.teamHide == null ? true : this.teamHide.command(var1, var4);
      } else if (var5.equals("ghastform") || var5.equals("boatform")) {
         String var17 = var5.equals("ghastform") ? "ghast" : "boat";
         String[] var22 = var4;
         if (var4.length > 0 && var4[0].equalsIgnoreCase("off")) {
            var17 = "default";
            var22 = Arrays.copyOfRange(var4, 1, var4.length);
         }

         String[] var27 = new String[var22.length + 1];
         var27[0] = var17;
         System.arraycopy(var22, 0, var27, 1, var22.length);
         return this.onCommand(var1, this.getCommand("botform"), "botform", var27);
      } else if (var5.equals("agylkit")) {
         if (this.invis == null) {
            this.msg(var1, "&cSoulkeepers / invisible spawns are turned off in config.yml (invisible-spawns.enabled).");
            return true;
         } else {
            return this.invis.agylCommand(var1, var4);
         }
      } else if (var5.equals("bodyswap")) {
         if (this.bodySwap == null) {
            this.msg(var1, "&cBody swap is turned off in config.yml (body-swap.enabled).");
            return true;
         } else {
            return this.bodySwap.command(var1, var4);
         }
      } else if (var5.equals("nbot")) {
         if (this.nativeBots == null) {
            this.msg(var1, "&cNative bots are turned off in config.yml (native-bots.enabled).");
            return true;
         } else {
            return this.nativeBots.command(var1, var4);
         }
      } else if (var5.equals("botglow")) {
         if (this.glowTeams == null) {
            this.msg(var1, "&cGlow team colours failed to initialize.");
            return true;
         } else {
            return this.glowTeams.command(var1, var4);
         }
      } else if (var5.equals("botlegion")) {
         if (this.legions == null) {
            this.msg(var1, "&cLegions failed to initialize.");
            return true;
         } else {
            return this.legions.command(var1, var4);
         }
      } else if (!var5.equals("botnatural") && !var5.equals("naturalspawns") && !var5.equals("natural-spawns")) {
         if (var5.equals("botpoint")) {
            if (this.formationLock == null) {
               this.msg(var1, "&cFormation lock is turned off in config.yml (formation-lock.enabled).");
               return true;
            } else if (var4.length == 0) {
               this.msg(var1, "&eUsage: /botpoint <owner|leader|forward|north|south|east|west|<player>|<yaw>|reset> [all|faction]");
               return true;
            } else {
               String var16 = var4[0].toLowerCase(Locale.ROOT);
               boolean var21 = var16.equals("owner")
                  || var16.equals("leader")
                  || var16.equals("forward")
                  || var16.equals("north")
                  || var16.equals("south")
                  || var16.equals("east")
                  || var16.equals("west")
                  || var16.equals("reset")
                  || var16.equals("default");
               if (!var21) {
                  try {
                     Float.parseFloat(var16);
                     var21 = true;
                  } catch (NumberFormatException var13) {
                  }
               }

               if (!var21) {
                  this.msg(var1, "&eUsage: /botpoint <owner|leader|forward|north|south|east|west|<player>|<yaw>|reset> [all|faction]");
                  return true;
               } else {
                  String var26 = var4.length > 1 ? var4[1] : "all";
                  String var30 = this.formationLock.setPointDirection(var16, var26);
                  this.msg(var1, "&aFormation point direction for &f" + var26 + "&a set to &f" + var30 + "&a.");
                  return true;
               }
            }
         } else if (var5.equals("botform")) {
            if (this.formationLock == null) {
               this.msg(var1, "&cFormation lock is turned off in config.yml (formation-lock.enabled).");
               return true;
            } else if (var4.length == 0) {
               this.msg(var1, "&eUsage: /botform <default|column|line|wedge|box|flank|diamond|phalanx|arrow|circle|echelon|boat|ghast|reset> [all|faction]");
               return true;
            } else {
               String var15 = var4[0].toLowerCase(Locale.ROOT);
               if (!FormationLock.STYLES.contains(var15)) {
                  this.msg(var1, "&eUsage: /botform <default|column|line|wedge|box|flank|diamond|phalanx|arrow|circle|echelon|boat|ghast|reset> [all|faction]");
                  return true;
               } else {
                  String var20 = var4.length > 1 ? var4[1] : "all";
                  String var25 = this.formationLock.setFormationStyle(var15, var20);
                  this.msg(var1, "&aFormation style for &f" + var20 + "&a set to &f" + var25 + "&a.");
                  return true;
               }
            }
         } else if (var5.equals("botfly")) {
            if (this.flight == null) {
               this.msg(var1, "&cElytra formations are turned off in config.yml (elytra-formation.enabled).");
               return true;
            } else {
               return this.flight.command(var1, var4);
            }
         } else if (var5.equals("botbuff")) {
            if (this.buffs == null) {
               this.msg(var1, "&cBot buffs are turned off in config.yml (bot-buffs.enabled).");
               return true;
            } else if (var4.length == 0) {
               this.msg(var1, "&eUsage: /botbuff <heal|strength|shield|passive|come> [on|off|target]");
               return true;
            } else {
               String[] var14 = Arrays.copyOfRange(var4, 1, var4.length);
               String var19 = var4[0].toLowerCase(Locale.ROOT);
               switch (var19) {
                  case "heal":
                     return this.buffs.heal(var1, var14);
                  case "strength":
                     return this.buffs.strength(var1, var14);
                  case "shield":
                     return this.buffs.shield(var1, var14);
                  case "passive":
                     String[] var29 = new String[var14.length + 1];
                     var29[0] = "passive";
                     System.arraycopy(var14, 0, var29, 1, var14.length);
                     return this.buffs.shield(var1, var29);
                  case "come":
                     return this.buffs.come(var1, var14);
                  default:
                     this.msg(var1, "&eUsage: /botbuff <heal|strength|shield|passive|come> [on|off|target]");
                     return true;
               }
            }
         } else if (!var5.equals("botshield") && !var5.equals("botstrength") && !var5.equals("botcome") && !var5.equals("botheal")) {
            if (var4.length == 0) {
               this.msg(var1, "&eUsage: /botnick <reroll [bot]|list|reload|debug>");
               this.msg(var1, "&7Other cmds: /botrank, /botspawntype, /pearlcannon, /botbuild, /botnatural, /agylkit, /teamhide");
               return true;
            } else {
               String var6 = var4[0].toLowerCase(Locale.ROOT);
               switch (var6) {
                  case "reload":
                     this.reload();
                     if (this.combat != null) {
                        this.combat.loadKits();
                     }

                     if (this.naturalSpawns != null) {
                        this.naturalSpawns.reload();
                     }

                     if (this.glowTeams != null) {
                        this.glowTeams.reload();
                     }

                     this.msg(var1, "&aReloaded. Skin pool: &f" + this.skins.size() + "&a (more may still be downloading).");
                     return true;
                  case "list":
                     int var23 = 0;

                     for (Player var31 : Bukkit.getOnlinePlayers()) {
                        if (this.isBot(var31)) {
                           var23++;
                           this.msg(
                              var1,
                              "&7"
                                 + this.originalNames.getOrDefault(var31.getUniqueId(), var31.getName())
                                 + " &8-> &f"
                                 + (
                                    this.ignored.contains(var31.getUniqueId())
                                       ? "(void/null bot, left alone)"
                                       : this.nicks.getOrDefault(var31.getUniqueId(), var31.getName())
                                 )
                           );
                        }
                     }

                     this.msg(var1, "&e" + var23 + " bots. Skin pool: &f" + this.skins.size());
                     return true;
                  case "reroll":
                     int var8 = 0;

                     for (Player var10 : Bukkit.getOnlinePlayers()) {
                        if (this.isBot(var10) && !this.ignored.contains(var10.getUniqueId())) {
                           if (var4.length > 1) {
                              String var11 = this.originalNames.getOrDefault(var10.getUniqueId(), var10.getName());
                              String var12 = this.nicks.getOrDefault(var10.getUniqueId(), var10.getName());
                              if (!var4[1].equalsIgnoreCase(var11) && !var4[1].equalsIgnoreCase(var12)) {
                                 continue;
                              }
                           }

                           this.apply(var10, true);
                           var8++;
                        }
                     }

                     this.msg(var1, "&aRerolled &f" + var8 + "&a bot(s).");
                     return true;
                  case "debug":
                     this.msg(var1, "&aBotNick v" + this.getDescription().getVersion()
                        + " &7| skins=" + this.skins.size()
                        + " invis=" + (this.invis != null)
                        + " buffs=" + (this.buffs != null)
                        + " legions=" + (this.legions != null)
                        + " native=" + (this.nativeBots != null));
                     return true;
                  default:
                     this.msg(var1, "&eUsage: /botnick <reroll [bot]|list|reload|debug>");
                     return true;
               }
            }
         } else if (this.buffs == null) {
            this.msg(var1, "&cBot buffs are turned off in config.yml (bot-buffs.enabled).");
            return true;
         } else {
            switch (var5) {
               case "botshield":
                  return this.buffs.shield(var1, var4);
               case "botstrength":
                  return this.buffs.strength(var1, var4);
               case "botcome":
                  return this.buffs.come(var1, var4);
               default:
                  return this.buffs.heal(var1, var4);
            }
         }
      } else if (this.naturalSpawns == null) {
         this.msg(var1, "&cNatural spawns failed to initialize.");
         return true;
      } else {
         return this.naturalSpawns.command(var1, var4);
      }
   }

   public List<String> onTabComplete(CommandSender var1, Command var2, String var3, String[] var4) {
      String var5 = var2.getName().toLowerCase(Locale.ROOT);
      if (var5.equals("teamhide")) {
         ArrayList var15 = new ArrayList();
         if (var4.length == 1) {
            for (String var39 : new String[]{"attack", "reveal", "cancel", "stop", "status"}) {
               if (var39.startsWith(var4[0].toLowerCase(Locale.ROOT))) {
                  var15.add(var39);
               }
            }

            for (Player var30 : Bukkit.getOnlinePlayers()) {
               if (var30.getName().toLowerCase(Locale.ROOT).startsWith(var4[0].toLowerCase(Locale.ROOT))) {
                  var15.add(var30.getName());
               }
            }
         } else if (var4.length == 2 && (var4[0].equalsIgnoreCase("attack") || var4[0].equalsIgnoreCase("reveal"))) {
            for (Player var31 : Bukkit.getOnlinePlayers()) {
               if (var31.getName().toLowerCase(Locale.ROOT).startsWith(var4[1].toLowerCase(Locale.ROOT))) {
                  var15.add(var31.getName());
               }
            }
         }

         return var15;
      } else if (var5.equals("agylkit")) {
         return (List<String>)(this.invis == null ? new ArrayList<>() : this.invis.completeAgyl(var4));
      } else if (var5.equals("botbuff")) {
         if (var4.length == 1) {
            ArrayList var14 = new ArrayList();

            for (String var38 : new String[]{"heal", "strength", "shield", "passive", "come"}) {
               if (var38.startsWith(var4[0].toLowerCase(Locale.ROOT))) {
                  var14.add(var38);
               }
            }

            return var14;
         } else {
            if (this.buffs != null && var4.length > 1) {
               String var13 = var4[0].toLowerCase(Locale.ROOT);

               String var19 = switch (var13) {
                  case "heal" -> "botheal";
                  case "strength" -> "botstrength";
                  case "shield", "passive" -> "botshield";
                  case "come" -> "botcome";
                  default -> "";
               };
               if (!var19.isEmpty()) {
                  String[] var27 = Arrays.copyOfRange(var4, 1, var4.length);
                  if (var13.equals("passive")) {
                     String[] var34 = new String[var27.length + 1];
                     var34[0] = "passive";
                     System.arraycopy(var27, 0, var34, 1, var27.length);
                     var27 = var34;
                  }

                  return this.buffs.complete(var19, var27);
               }
            }

            return new ArrayList<>();
         }
      } else if (var5.equals("botglow")) {
         return (List<String>)(this.glowTeams == null ? new ArrayList<>() : this.glowTeams.complete(var4));
      } else if (var5.equals("botlegion")) {
         return (List<String>)(this.legions == null ? new ArrayList<>() : this.legions.complete(var4));
      } else if (!var5.equals("botnatural") && !var5.equals("naturalspawns") && !var5.equals("natural-spawns")) {
         if (var5.equals("botform")) {
            if (var4.length == 1) {
               ArrayList var12 = new ArrayList();

               for (String var26 : FormationLock.STYLES) {
                  if (var26.startsWith(var4[0].toLowerCase(Locale.ROOT))) {
                     var12.add(var26);
                  }
               }

               return var12;
            } else if (var4.length == 2) {
               return (List<String>)(this.formationLock != null
                  ? this.formationLock.completeTargets(var4[1])
                  : (this.buffs != null ? this.buffs.complete("botcome", new String[]{var4[1]}) : new ArrayList<>()));
            } else {
               return new ArrayList<>();
            }
         } else if (var5.equals("botpoint")) {
            if (var4.length == 1) {
               ArrayList var11 = new ArrayList();

               for (String var37 : new String[]{"owner", "leader", "forward", "north", "south", "east", "west", "reset"}) {
                  if (var37.startsWith(var4[0].toLowerCase(Locale.ROOT))) {
                     var11.add(var37);
                  }
               }

               return var11;
            } else if (var4.length == 2) {
               return (List<String>)(this.formationLock != null
                  ? this.formationLock.completeTargets(var4[1])
                  : (this.buffs != null ? this.buffs.complete("botcome", new String[]{var4[1]}) : new ArrayList<>()));
            } else {
               return new ArrayList<>();
            }
         } else if (var5.equals("botfly") && this.buffs != null) {
            return this.buffs.complete(var5, var4);
         } else if ((var5.equals("botshield") || var5.equals("botstrength") || var5.equals("botcome") || var5.equals("botheal")) && this.buffs != null) {
            return this.buffs.complete(var5, var4);
         } else {
            ArrayList var6 = new ArrayList();
            if (var4.length == 1) {
               for (String var10 : new String[]{"reroll", "list", "reload"}) {
                  if (var10.startsWith(var4[0].toLowerCase(Locale.ROOT))) {
                     var6.add(var10);
                  }
               }
            } else if (var4.length == 2 && var4[0].equalsIgnoreCase("reroll")) {
               for (Player var24 : Bukkit.getOnlinePlayers()) {
                  if (this.isBot(var24) && var24.getName().toLowerCase(Locale.ROOT).startsWith(var4[1].toLowerCase(Locale.ROOT))) {
                     var6.add(var24.getName());
                  }
               }
            }

            return var6;
         }
      } else {
         return (List<String>)(this.naturalSpawns == null ? new ArrayList<>() : this.naturalSpawns.complete(var4));
      }
   }

   private void msg(CommandSender var1, String var2) {
      var1.sendMessage(ChatColor.translateAlternateColorCodes('&', var2));
   }

   private final Set<UUID> swappedPlayers = new HashSet<>();
   private final Set<UUID> inventoryLocked = new HashSet<>();
   private final Map<org.bukkit.Chunk, Integer> chunkTicketRefs = new HashMap<>();

   InvisBots invisBots() {
      return this.invis;
   }

   boolean isInventoryActionLocked(Player player) {
      return player != null && this.inventoryLocked.contains(player.getUniqueId());
   }

   void runWhenInventoryUnlocked(Player player, Runnable action) {
      if (action == null) return;
      if (player == null || !this.isInventoryActionLocked(player)) {
         action.run();
         return;
      }
      this.getServer().getScheduler().runTaskLater(this, () -> this.runWhenInventoryUnlocked(player, action), 1L);
   }

   boolean isSwapped(UUID id) {
      return id != null && this.swappedPlayers.contains(id);
   }

   void markSwapped(UUID id, boolean swapped) {
      if (id == null) return;
      if (swapped) this.swappedPlayers.add(id);
      else this.swappedPlayers.remove(id);
   }

   void clearSwappedIdentity(UUID id) {
      if (id != null) this.swappedPlayers.remove(id);
   }

   boolean retainPluginChunkTicket(org.bukkit.Chunk chunk) {
      if (chunk == null) return false;
      int refs = this.chunkTicketRefs.getOrDefault(chunk, 0);
      if (refs == 0) {
         chunk.addPluginChunkTicket(this);
      }
      this.chunkTicketRefs.put(chunk, refs + 1);
      return true;
   }

   void releasePluginChunkTicket(org.bukkit.Chunk chunk) {
      if (chunk == null) return;
      int refs = this.chunkTicketRefs.getOrDefault(chunk, 0);
      if (refs <= 1) {
         this.chunkTicketRefs.remove(chunk);
         chunk.removePluginChunkTicket(this);
      } else {
         this.chunkTicketRefs.put(chunk, refs - 1);
      }
   }

   boolean isTeamHidden(UUID id) {
      return this.teamHide != null && id != null && this.teamHide.isHidden(id);
   }

   void applyNickAndSkinForInvis(Player bot) {
      if (bot != null) {
         this.apply(bot, false);
      }
   }

   void assignNullRankExternal(Player bot, String rank) {
      if (this.invis != null && bot != null) {
         this.invis.assignNullRank(bot, rank);
      }
   }
}
