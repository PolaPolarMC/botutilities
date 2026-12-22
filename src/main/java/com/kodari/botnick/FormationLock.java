package com.kodari.botnick;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

final class FormationLock {
   private final BotNick plugin;
   private final Map<String, State> states = new HashMap<>();
   private final Map<String, String> factionPointOverride = new HashMap<>();
   private String globalPointOverride;
   private final Map<String, String> factionStyleOverride = new HashMap<>();
   private String globalStyleOverride;
   private long lastFailureLogMillis;
   private AirFollow air;
   private Mover mover;
   private final Map<UUID, Mover.State> moveStates = new HashMap<>();
   private PvPBotApi api;
   private final MountForms mountForms;

   static final List<String> STYLES = List.of(
      "default", "pvpbot", "column", "single-file", "line", "wall", "wedge", "v",
      "box", "square", "flank", "diamond", "phalanx", "arrow", "circle", "ring",
      "echelon", "chevron",
      "boat", "naval", "boatform", "boat-line", "boat-wall", "boat-column",
      "boat-caravan", "boat-convoy", "boat-escort", "boat-pickett", "boat-chevron", "boat-arc",
      "ghast", "happyghast", "happy-ghast", "ghastform", "ghast-form",
      "ghast-matrix", "ghast-grid", "ghast-ring", "ghast-circle", "ghast-halo",
      "ghast-column", "ghast-file", "ghast-delta", "ghast-triangle",
      "ghast-swarm", "ghast-cloud", "ghast-echelon",
      "reset"
   );

   FormationLock(BotNick plugin) {
      this.plugin = plugin;
      this.mountForms = new MountForms(plugin);
   }

   void start() {
      this.api = PvPBotApi.connect(this.plugin, "formation lock");
      if (this.api != null) {
         if (this.plugin.getConfig().getBoolean("leader-follow.enabled", true)) {
            this.air = new AirFollow(this.plugin);
            this.plugin.getServer().getPluginManager().registerEvents(this.air, this.plugin);
         }
         this.mover = new Mover(this.plugin);
         long interval = Math.max(1L, this.plugin.getConfig().getLong("formation-lock.interval-ticks", 1L));
         this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::tick, 20L, interval);
         this.plugin.getLogger().info("Formation lock active.");
      }
   }

   List<String> completeTargets(String prefix) {
      List<String> out = new ArrayList<>();
      String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
      if ("all".startsWith(p)) out.add("all");
      if (this.api != null) {
         try {
            for (String faction : this.api.factionNames()) {
               if (faction.toLowerCase(Locale.ROOT).startsWith(p)) out.add(faction);
            }
         } catch (Exception ignored) {}
      }
      return out;
   }

   String setPointDirection(String direction, String target) {
      String clean = direction.trim().toLowerCase(Locale.ROOT);
      if (!clean.equals("reset") && !clean.equals("default")) {
         if (target != null && !target.equalsIgnoreCase("all")) {
            this.factionPointOverride.put(target.toLowerCase(Locale.ROOT), clean);
         } else {
            this.globalPointOverride = clean;
         }
         return clean;
      } else if (target != null && !target.equalsIgnoreCase("all")) {
         this.factionPointOverride.remove(target.toLowerCase(Locale.ROOT));
         return "reset for " + target;
      } else {
         this.globalPointOverride = null;
         this.factionPointOverride.clear();
         return "reset to config (" + this.plugin.getConfig().getString("formation-lock.point-direction", "owner") + ")";
      }
   }

   void shutdown() {
      this.mountForms.releaseAll();
      this.states.clear();
      this.moveStates.clear();
   }

   String setFormationStyle(String style, String target) {
      String clean = style.trim().toLowerCase(Locale.ROOT);
      if (!clean.equals("reset") && !clean.equals("default") && !clean.equals("pvpbot")) {
         if (target != null && !target.equalsIgnoreCase("all")) {
            this.factionStyleOverride.put(target.toLowerCase(Locale.ROOT), clean);
         } else {
            this.globalStyleOverride = clean;
         }
         return clean;
      } else if (target != null && !target.equalsIgnoreCase("all")) {
         this.factionStyleOverride.remove(target.toLowerCase(Locale.ROOT));
         return "reset for " + target;
      } else {
         this.globalStyleOverride = null;
         this.factionStyleOverride.clear();
         return "reset to config (" + this.plugin.getConfig().getString("formation-lock.formation-style", "default") + ")";
      }
   }

   private String effectiveStyle(String faction) {
      String byFaction = this.factionStyleOverride.get(faction.toLowerCase(Locale.ROOT));
      if (byFaction != null) return byFaction;
      return this.globalStyleOverride != null
              ? this.globalStyleOverride
              : this.plugin.getConfig().getString("formation-lock.formation-style", "default").trim().toLowerCase(Locale.ROOT);
   }

   private String effectivePointDir(String faction) {
      String byFaction = this.factionPointOverride.get(faction.toLowerCase(Locale.ROOT));
      if (byFaction != null) return byFaction;
      return this.globalPointOverride != null
              ? this.globalPointOverride
              : this.plugin.getConfig().getString("formation-lock.point-direction", "owner").trim().toLowerCase(Locale.ROOT);
   }

   private Player resolveOwnerTarget(Player leader, String dirSpec) {
      if (!"owner".equals(dirSpec) && !"leader".equals(dirSpec)) {
         Player specific = Bukkit.getPlayerExact(dirSpec);
         return specific != null && specific.isOnline() && !specific.isDead()
                 && specific.getWorld() == leader.getWorld() ? specific : null;
      }
      String configuredOwner = this.plugin.getConfig().getString("formation-lock.owner-name", "").trim();
      if (!configuredOwner.isEmpty()) {
         Player named = Bukkit.getPlayerExact(configuredOwner);
         if (named == null) named = Bukkit.getPlayer(configuredOwner);
         if (named != null && named.isOnline() && !named.isDead()
                 && named.getWorld() == leader.getWorld()) return named;
      }
      return leader;
   }

   private Location resolveLookAtLocation(Player bot, Player leader, State state, String dirSpec) {
      Player owner = this.resolveOwnerTarget(leader, dirSpec);
      return owner != null ? owner.getEyeLocation() : null;
   }

   private float resolvePointYaw(Player bot, Player leader, State state, String dirSpec) {
      Location lookAt = this.resolveLookAtLocation(bot, leader, state, dirSpec);
      if (lookAt != null) return Mover.yawTo(bot.getEyeLocation(), lookAt);
      Location now = leader.getLocation();
      switch (dirSpec) {
         case "north": return 180.0F;
         case "south": return 0.0F;
         case "east": return -90.0F;
         case "west": return 90.0F;
         case "forward":
            if (state.lastLeaderPos != null && state.lastLeaderPos.getWorld() == now.getWorld()) {
               double dx = now.getX() - state.lastLeaderPos.getX();
               double dz = now.getZ() - state.lastLeaderPos.getZ();
               if (dx * dx + dz * dz > 0.0025) return (float) Math.toDegrees(Math.atan2(-dx, dz));
            }
            return now.getYaw();
         default:
            try { return Float.parseFloat(dirSpec); }
            catch (Exception ignored) { return now.getYaw(); }
      }
   }

   private void tick() {
      if (this.api == null) return;
      List<String> factions;
      try {
         factions = this.api.factionNames();
      } catch (Exception e) {
         logFailure("factionNames", e);
         return;
      }
      if (factions == null || factions.isEmpty()) return;

      long nowMs = System.currentTimeMillis();
      int maxMovesPerTick = Math.max(1, this.plugin.getConfig().getInt("formation-lock.max-moves-per-tick", 32));
      double speed = Math.max(0.1, Math.min(0.8, this.plugin.getConfig().getDouble("formation-lock.move-speed", 0.35)));
      double spacing = Math.max(0.5, this.plugin.getConfig().getDouble("formation-lock.spacing", 2.5));
      int movesDone = 0;

      for (String faction : factions) {
         if (faction == null) continue;
         List<Object> bots;
         try {
            bots = this.api.bots(faction);
         } catch (Exception e) {
            logFailure("bots:" + faction, e);
            continue;
         }
         if (bots == null || bots.isEmpty()) continue;

         Player leader = resolveLeader(faction);
         if (leader == null || !leader.isOnline() || leader.isDead()) continue;

         String style = effectiveStyle(faction);
         String dirSpec = effectivePointDir(faction);
         State state = this.states.computeIfAbsent(faction.toLowerCase(Locale.ROOT), k -> new State());

         List<Player> liveBots = new ArrayList<>(bots.size());
         for (Object raw : bots) {
            Player p = resolveBotPlayer(raw);
            if (p == null || !p.isOnline() || p.isDead() || p.getWorld() != leader.getWorld()) continue;
            if (RallyPoints.isBotInMarch(p.getUniqueId())) continue;
            liveBots.add(p);
         }
         if (liveBots.isEmpty()) continue;

         Formations.Offset[] offsets = Formations.forStyle(style, liveBots.size(), spacing);
         Location anchor = leader.getLocation();
         double rad = Math.toRadians(anchor.getYaw());
         double fx = -Math.sin(rad), fz = Math.cos(rad);
         double rx = Math.cos(rad), rz = Math.sin(rad);

         for (int i = 0; i < liveBots.size(); i++) {
            if (movesDone >= maxMovesPerTick) break;
            Player bot = liveBots.get(i);
            Formations.Offset off = i < offsets.length
                    ? offsets[i]
                    : (offsets.length > 0 ? offsets[offsets.length - 1] : new Formations.Offset(0, 0));

            Location dest = new Location(
                    anchor.getWorld(),
                    anchor.getX() + fx * off.along() + rx * off.across(),
                    anchor.getY(),
                    anchor.getZ() + fz * off.along() + rz * off.across(),
                    resolvePointYaw(bot, leader, state, dirSpec),
                    bot.getLocation().getPitch()
            );

            Mover.State ms = this.moveStates.computeIfAbsent(bot.getUniqueId(), k -> new Mover.State());
            if (this.mover != null) {
               Location next = this.mover.step(bot, bot.getLocation(), dest, speed, 0.6, false, ms);
               if (next != null && Collide.chunkLoaded(next)) bot.teleport(next);
            } else if (Collide.chunkLoaded(dest)) {
               bot.teleport(dest);
            }
            movesDone++;
         }

         state.lastLeaderPos = anchor.clone();
         state.tickCounter++;
      }

      pruneOfflineStates(nowMs);
   }

   private Player resolveLeader(String faction) {
      String configured = this.plugin.getConfig().getString("formation-lock.owner-name", "").trim();
      if (!configured.isEmpty()) {
         Player p = Bukkit.getPlayerExact(configured);
         if (p == null) p = Bukkit.getPlayer(configured);
         if (p != null && p.isOnline() && !p.isDead()) return p;
      }
      for (Player p : Bukkit.getOnlinePlayers()) {
         if (p.hasPermission("botnick.leader." + faction.toLowerCase(Locale.ROOT))) return p;
      }
      return Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
   }

   private Player resolveBotPlayer(Object raw) {
      if (raw instanceof Player p) return p;
      if (raw instanceof UUID id) return Bukkit.getPlayer(id);
      if (raw != null) return Bukkit.getPlayerExact(raw.toString());
      return null;
   }

   private void pruneOfflineStates(long nowMs) {
      this.moveStates.entrySet().removeIf(e -> {
         Player p = Bukkit.getPlayer(e.getKey());
         return p == null || !p.isOnline();
      });
   }

   private void logFailure(String tag, Exception e) {
      long now = System.currentTimeMillis();
      if (now - this.lastFailureLogMillis > 10_000L) {
         this.lastFailureLogMillis = now;
         this.plugin.getLogger().warning("FormationLock [" + tag + "]: " + e.getMessage());
      }
   }

   static final class State {
      Location lastLeaderPos;
      int tickCounter;
   }
}