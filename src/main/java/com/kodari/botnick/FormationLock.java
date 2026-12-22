package com.kodari.botnick;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

final class FormationLock {
   private final BotNick plugin;
   private final Map<String, FormationLock.State> states = new HashMap<>();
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
      "default",
      "pvpbot",
      "column",
      "single-file",
      "line",
      "wall",
      "wedge",
      "v",
      "box",
      "square",
      "flank",
      "diamond",
      "phalanx",
      "arrow",
      "circle",
      "ring",
      "echelon",
      "boat",
      "naval",
      "boatform",
      "ghast",
      "happyghast",
      "happy-ghast",
      "ghastform",
      "ghast-form",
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
      if ("all".startsWith(p)) {
         out.add("all");
      }

      if (this.api != null) {
         try {
            for (String faction : this.api.factionNames()) {
               if (faction.toLowerCase(Locale.ROOT).startsWith(p)) {
                  out.add(faction);
               }
            }
         } catch (Exception ignored) {
         }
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
      if (byFaction != null) {
         return byFaction;
      } else {
         return this.globalStyleOverride != null
            ? this.globalStyleOverride
            : this.plugin.getConfig().getString("formation-lock.formation-style", "default").trim().toLowerCase(Locale.ROOT);
      }
   }

   private String effectivePointDir(String faction) {
      String byFaction = this.factionPointOverride.get(faction.toLowerCase(Locale.ROOT));
      if (byFaction != null) {
         return byFaction;
      } else {
         return this.globalPointOverride != null
            ? this.globalPointOverride
            : this.plugin.getConfig().getString("formation-lock.point-direction", "owner").trim().toLowerCase(Locale.ROOT);
      }
   }

   private Player resolveOwnerTarget(Player leader, String dirSpec) {
      if (!"owner".equals(dirSpec) && !"leader".equals(dirSpec)) {
         Player specific = Bukkit.getPlayerExact(dirSpec);
         return specific != null && specific.isOnline() && !specific.isDead() && specific.getWorld() == leader.getWorld() ? specific : null;
      } else {
         String configuredOwner = this.plugin.getConfig().getString("formation-lock.owner-name", "").trim();
         if (!configuredOwner.isEmpty()) {
            Player named = Bukkit.getPlayerExact(configuredOwner);
            if (named == null) {
               named = Bukkit.getPlayer(configuredOwner);
            }

            if (named != null && named.isOnline() && !named.isDead() && named.getWorld() == leader.getWorld()) {
               return named;
            }
         }

         return leader;
      }
   }

   private Location resolveLookAtLocation(Player bot, Player leader, FormationLock.State state, String dirSpec) {
      Player owner = this.resolveOwnerTarget(leader, dirSpec);
      return owner != null ? owner.getEyeLocation() : null;
   }

   private float resolvePointYaw(Player bot, Player leader, FormationLock.State state, String dirSpec) {
      Location lookAt = this.resolveLookAtLocation(bot, leader, state, dirSpec);
      if (lookAt != null) {
         return Mover.yawTo(bot.getEyeLocation(), lookAt);
      } else {
         Location now = leader.getLocation();
         switch (dirSpec) {
            case "north":
               return 180.0F;
            case "south":
               return 0.0F;
            case "east":
               return -90.0F;
            case "west":
               return 90.0F;
            case "forward":
               if (state.lastLeaderPos != null && state.lastLeaderPos.getWorld() == now.getWorld()) {
                  double dx = now.getX() - state.lastLeaderPos.getX();
                  double dz = now.getZ() - state.lastLeaderPos.getZ();
                  if (dx * dx + dz * dz > 0.0025) {
                     return (float) Math.toDegrees(Math.atan2(-dx, dz));
                  }
               }

               return now.getYaw();
            default:
               try {
                  return Float.parseFloat(dirSpec);
               } catch (NumberFormatException ignored) {
                  return now.getYaw();
               }
         }
      }
   }

   private float resolvePointPitch(Player bot, Player leader, FormationLock.State state, String dirSpec) {
      Location lookAt = this.resolveLookAtLocation(bot, leader, state, dirSpec);
      return lookAt != null ? Mover.pitchTo(bot.getEyeLocation(), lookAt) : 0.0F;
   }

   private static boolean isBoatStyle(String style) {
      return "boat".equals(style) || "naval".equals(style) || "boatform".equals(style);
   }

   private static boolean isGhastStyle(String style) {
      return "ghast".equals(style)
         || "happyghast".equals(style)
         || "happy-ghast".equals(style)
         || "ghastform".equals(style)
         || "ghast-form".equals(style);
   }

   private double findWaterSurface(Location location) {
      if (location != null && location.getWorld() != null) {
         int bx = location.getBlockX();
         int bz = location.getBlockZ();
         if (!location.getWorld().isChunkLoaded(Math.floorDiv(bx, 16), Math.floorDiv(bz, 16))) {
            return Double.NaN;
         } else {
            int startY = Math.min(location.getWorld().getMaxHeight() - 2, location.getBlockY() + 2);
            int minY = Math.max(location.getWorld().getMinHeight(), location.getBlockY() - 8);

            for (int y = startY; y >= minY; y--) {
               Block water = location.getWorld().getBlockAt(bx, y, bz);
               if (water.isLiquid() && !location.getWorld().getBlockAt(bx, y + 1, bz).isLiquid()) {
                  return y + 1.0;
               }
            }

            return Double.NaN;
         }
      } else {
         return Double.NaN;
      }
   }

   private Location computeMarchSlot(
      Player leader,
      String faction,
      Location baseSlot,
      int index,
      int totalMembers,
      double spacing,
      float formationYaw,
      float pointYaw,
      float pointPitch
   ) {
      String style = this.effectiveStyle(faction);
      if (!style.equals("default") && !style.equals("pvpbot")) {
         double step = Math.max(1.2, spacing > 0.1 ? spacing : this.plugin.getConfig().getDouble("formation-lock.marching-spacing", 2.2));
         double rad = Math.toRadians(formationYaw);
         double fx = -Math.sin(rad);
         double fz = Math.cos(rad);
         double rx = Math.cos(rad);
         double rz = Math.sin(rad);
         int n = Math.max(0, index);
         double along;
         double across;
         switch (style) {
            case "column":
            case "single-file": {
               along = -(n + 1) * step;
               across = 0.0;
               break;
            }
            case "line":
            case "wall": {
               int side = n % 2 == 0 ? 1 : -1;
               int rank = n / 2 + 1;
               along = -step;
               across = side * rank * step;
               break;
            }
            case "wedge":
            case "v": {
               int side = n % 2 == 0 ? 1 : -1;
               int row = n / 2 + 1;
               along = -row * step;
               across = side * row * step * 0.85;
               break;
            }
            case "box":
            case "square": {
               int cols = Math.max(2, this.plugin.getConfig().getInt("formation-lock.box-width", 3));
               int row = n / cols;
               int col = n % cols;
               double centerOffset = (cols - 1) / 2.0;
               along = -(row + 1) * step;
               across = (col - centerOffset) * step;
               break;
            }
            case "flank": {
               int side = n % 2 == 0 ? 1 : -1;
               int pair = n / 2;
               along = -(pair + 0.5) * step;
               across = side * (step * 1.5);
               break;
            }
            case "diamond": {
               int ring = n / 4;
               int pos = n % 4;
               double radius = Math.max(2.0, step * (1.0 + ring * 0.9));
               switch (pos) {
                  case 0:
                     along = -radius;
                     across = 0.0;
                     break;
                  case 1:
                     along = -(radius * 1.8);
                     across = -radius;
                     break;
                  case 2:
                     along = -(radius * 1.8);
                     across = radius;
                     break;
                  default:
                     along = -(radius * 2.6);
                     across = 0.0;
               }
               break;
            }
            case "phalanx": {
               int cols = Math.max(3, this.plugin.getConfig().getInt("formation-lock.box-width", 4));
               int r = n / cols;
               int c = n % cols;
               double mid = (cols - 1) / 2.0;
               along = -(1.0 + r * 0.72) * (step * 0.85);
               across = (c - mid) * (step * 0.85);
               break;
            }
            case "arrow": {
               if (n == 0) {
                  along = -step * 0.75;
                  across = 0.0;
               } else {
                  int side = n % 2 == 1 ? -1 : 1;
                  int rank = (n + 1) / 2;
                  along = -(0.75 + rank * 0.85) * step;
                  across = side * rank * (step * 0.72);
               }
               break;
            }
            case "circle":
            case "ring": {
               int total = Math.max(1, totalMembers);
               double angle = (Math.PI * 2.0 * n) / total;
               double radius = Math.max(2.5, step * 1.35);
               along = -(radius * 1.6) + Math.cos(angle) * radius;
               across = Math.sin(angle) * radius;
               break;
            }
            case "echelon": {
               int row = n + 1;
               along = -row * step * 0.9;
               across = row * step * 0.75;
               break;
            }
            case "boat":
            case "naval":
            case "boatform": {
               int[] widths = new int[]{1, 3, 5, 5, 3, 1};
               int boatIndex = n / 18;
               int remaining = n % 18;
               int row = 0;

               while (row < widths.length - 1 && remaining >= widths[row]) {
                  remaining -= widths[row++];
               }

               along = -(boatIndex * 7 + row + 1) * step;
               across = (remaining - (widths[row] - 1) / 2.0) * step;
               break;
            }
            case "ghast":
            case "happyghast":
            case "happy-ghast":
            case "ghastform":
            case "ghast-form": {
               int position = n % 9;
               along = -(position / 3 + 1) * step;
               across = (position % 3 - 1) * step;
               break;
            }
            default: {
               Location out = baseSlot.clone();
               out.setYaw(pointYaw);
               out.setPitch(pointPitch);
               return out;
            }
         }

         Location origin = leader.getLocation();
         double x = origin.getX() + fx * along + rx * across;
         double z = origin.getZ() + fz * along + rz * across;
         double y = baseSlot.getY();
         if (isGhastStyle(style)) {
            y = origin.getY() + Math.max(3.0, this.plugin.getConfig().getDouble("mount-forms.ghast-height", 6.0)) + (n / 9) * step;
         }

         return new Location(origin.getWorld(), x, y, z, pointYaw, pointPitch);
      } else {
         Location out = baseSlot.clone();
         if (this.plugin.getConfig().getBoolean("formation-lock.face-point-direction", true)) {
            out.setYaw(pointYaw);
            out.setPitch(pointPitch);
         }

         return out;
      }
   }

   private void tick() {
      if (this.api != null) {
         boolean snap = this.plugin.getConfig().getBoolean("formation-lock.snap-on-form", true);
         boolean keep = this.plugin.getConfig().getBoolean("formation-lock.keep-in-place", true);
         double maxDrift = Math.max(0.0, this.plugin.getConfig().getDouble("formation-lock.max-drift", 0.0));
         boolean pauseOnThreat = this.plugin.getConfig().getBoolean("formation-lock.pause-on-threat", true);
         boolean walk = !"lock".equalsIgnoreCase(this.plugin.getConfig().getString("formation-lock.style", "walk"));
         boolean uuWalk = this.plugin.getConfig().getBoolean("uu-march.enabled", true) && walk;
         double maxSpeed = Math.max(0.08, this.plugin.getConfig().getDouble("formation-lock.max-speed", 0.34));
         double snapDistance = Math.max(2.0, this.plugin.getConfig().getDouble("formation-lock.snap-distance", 14.0));
         if (snap || keep) {
            HashSet<UUID> activeBots = new HashSet<>();

            try {
               Set<String> seenFactions = new HashSet<>(this.api.factionNames());
               Set<String> normalizedFactions = new HashSet<>();

               for (String faction : seenFactions) {
                  normalizedFactions.add(faction.toLowerCase(Locale.ROOT));

                  try {
                     Object order = this.api.formation(faction);
                     if (order == null) {
                        this.states.remove(faction);
                        this.mountForms.release(faction);
                     } else {
                        UUID leaderId = this.api.leader(faction);
                        Player leader = leaderId == null ? null : Bukkit.getPlayer(leaderId);
                        if (leader != null && leader.isOnline() && !leader.isDead()) {
                           String dirSpec = this.effectivePointDir(faction);
                           String styleSpec = this.effectiveStyle(faction);
                           String key = leaderId + "|" + this.api.orderKey(order) + "|" + dirSpec + "|" + styleSpec;
                           FormationLock.State state = this.states.computeIfAbsent(faction, f -> new FormationLock.State());
                           if (!key.equals(state.key)) {
                              state.key = key;
                              state.placed.clear();
                           }

                           Player formationPoint = this.resolveOwnerTarget(leader, dirSpec);
                           float formationYaw = formationPoint == leader
                              ? leader.getLocation().getYaw()
                              : this.resolvePointYaw(leader, leader, state, dirSpec);
                           double spacing = this.api.orderSpacing(order);
                           List<Object> factionBots = this.api.bots(faction);
                           if (isBoatStyle(styleSpec) || isGhastStyle(styleSpec)) {
                              List<Player> riders = new ArrayList<>();

                              for (Object candidate : factionBots) {
                                 UUID candidateId = this.api.uuid(candidate);
                                 if (candidateId != null && !candidateId.equals(leaderId) && this.api.alive(candidate) && !this.plugin.flightActive(candidateId)) {
                                    Player candidatePlayer = this.api.player(candidate);
                                    if (candidatePlayer != null && candidatePlayer.isOnline() && candidatePlayer.getWorld() == leader.getWorld()) {
                                       riders.add(candidatePlayer);
                                    }
                                 }
                              }

                              boolean mountActive = isGhastStyle(styleSpec);
                              if (isBoatStyle(styleSpec)) {
                                 mountActive = !Double.isNaN(this.findWaterSurface(leader.getLocation()));
                                 if (!mountActive) {
                                    for (Player rider : riders) {
                                       if (!Double.isNaN(this.findWaterSurface(rider.getLocation()))) {
                                          mountActive = true;
                                          break;
                                       }
                                    }
                                 }
                              }

                              if (mountActive && !riders.isEmpty() && this.mountForms.tick(faction, styleSpec, leader, riders, spacing)) {
                                 for (Player rider : riders) {
                                    activeBots.add(rider.getUniqueId());
                                    if (this.plugin.getConfig().getBoolean("effects.mirror-sneak", true)) {
                                       rider.setSneaking(leader.isSneaking());
                                    }
                                 }

                                 state.lastLeaderPos = leader.getLocation().clone();
                                 if (this.air != null) {
                                    this.air.record(leader);
                                 }
                                 continue;
                              }

                              this.mountForms.release(faction);
                           } else {
                              this.mountForms.release(faction);
                           }

                           int totalMembers = 0;

                           for (Object candidate : factionBots) {
                              UUID candidateId = this.api.uuid(candidate);
                              if (candidateId != null && !candidateId.equals(leaderId) && this.api.alive(candidate) && !this.plugin.flightActive(candidateId)) {
                                 Player candidatePlayer = this.api.player(candidate);
                                 if (candidatePlayer != null && candidatePlayer.isOnline() && candidatePlayer.getWorld() == leader.getWorld()) {
                                    Object candidateSlot = this.api.slot(faction, leader, candidateId);
                                    Location candidateLoc = candidateSlot == null ? null : this.api.slotLocation(candidateSlot);
                                    if (candidateLoc != null && candidateLoc.getWorld() == candidatePlayer.getWorld()) {
                                       totalMembers++;
                                    }
                                 }
                              }
                           }

                           int botIndex = -1;

                           for (Object bot : factionBots) {
                              UUID id = this.api.uuid(bot);
                              if (id != null && !id.equals(leaderId) && this.api.alive(bot) && !this.plugin.flightActive(id)) {
                                 Player player = this.api.player(bot);
                                 if (player != null && player.isOnline() && player.getWorld() == leader.getWorld()) {
                                    Object slot = this.api.slot(faction, leader, id);
                                    if (slot != null) {
                                       Location baseTarget = this.api.slotLocation(slot);
                                       if (baseTarget != null && baseTarget.getWorld() == player.getWorld()) {
                                          activeBots.add(id);
                                          botIndex++;
                                          if (this.api.forcedTarget(bot) != null || pauseOnThreat && this.api.slotThreat(slot)) {
                                             state.placed.add(id);
                                             Mover.State moveState = this.moveStates.get(id);
                                             if (moveState != null) {
                                                moveState.vx = 0.0;
                                                moveState.vz = 0.0;
                                             }
                                          } else {
                                             float pointYaw = this.resolvePointYaw(player, leader, state, dirSpec);
                                             float pointPitch = this.resolvePointPitch(player, leader, state, dirSpec);
                                             Location lookAtLoc = this.resolveLookAtLocation(player, leader, state, dirSpec);
                                             Location target = this.computeMarchSlot(
                                                leader, faction, baseTarget, botIndex, totalMembers, spacing, formationYaw, pointYaw, pointPitch
                                             );
                                             boolean ghastForm = isGhastStyle(styleSpec);
                                             double waterSurface = isBoatStyle(styleSpec) ? this.findWaterSurface(leader.getLocation()) : Double.NaN;
                                             if (isBoatStyle(styleSpec) && Double.isNaN(waterSurface)) {
                                                waterSurface = this.findWaterSurface(player.getLocation());
                                             }

                                             boolean boatInWater = isBoatStyle(styleSpec) && !Double.isNaN(waterSurface);
                                             if (boatInWater) {
                                                target.setY(waterSurface + 0.05);
                                             }

                                             double useSpeed = maxSpeed;
                                             if (ghastForm) {
                                                useSpeed = Math.max(maxSpeed, 0.3);
                                             }

                                             if (boatInWater) {
                                                useSpeed = Math.max(useSpeed, 0.28);
                                             }

                                             double useSnap = snapDistance;
                                             double useVertical = 0.8;
                                             if (this.air != null && !ghastForm && !boatInWater) {
                                                AirFollow.Result adjusted = this.air.adjust(leader, player, botIndex, target, spacing);
                                                if (adjusted != null) {
                                                   target = adjusted.target;
                                                   useSpeed = adjusted.maxSpeed;
                                                   useSnap = adjusted.snapDistance;
                                                   useVertical = adjusted.verticalSpeed;
                                                }
                                             }

                                             boolean firstTime = state.placed.add(id);
                                             boolean walkedThisTick = false;
                                             if (firstTime && snap && !uuWalk) {
                                                if (Collide.chunkLoaded(target)) {
                                                   this.api.teleport(bot, target);
                                                   this.effect(target);
                                                }
                                             } else if (firstTime && uuWalk) {
                                                this.effect(target);
                                                this.walkToward(bot, player, id, target, useSpeed, useSnap, useVertical, lookAtLoc, ghastForm || boatInWater);
                                                walkedThisTick = true;
                                             } else if (!keep) {
                                                if (Collide.chunkLoaded(target) && player.getLocation().distance(target) > snapDistance) {
                                                   this.api.teleport(bot, target);
                                                   this.effect(target);
                                                }
                                                continue;
                                             } else if (this.api.forcedTarget(bot) != null) {
                                                continue;
                                             } else if (pauseOnThreat && this.api.slotThreat(slot)) {
                                                continue;
                                             } else if (!walk && !ghastForm && !isBoatStyle(styleSpec)) {
                                                if (maxDrift > 0.0 && Collide.chunkLoaded(target) && player.getLocation().distance(target) > maxDrift) {
                                                   this.api.teleport(bot, target);
                                                }
                                             } else {
                                                this.walkToward(bot, player, id, target, useSpeed, useSnap, useVertical, lookAtLoc, ghastForm || boatInWater);
                                                walkedThisTick = true;
                                             }

                                             if (!walkedThisTick && lookAtLoc != null && this.plugin.getConfig().getBoolean("formation-lock.face-point-direction", true)) {
                                                Location cur = player.getLocation().clone();
                                                float yaw = Mover.yawTo(player.getEyeLocation(), lookAtLoc);
                                                float pitch = Mover.pitchTo(player.getEyeLocation(), lookAtLoc);
                                                if (Collide.chunkLoaded(cur)
                                                   && (Math.abs((yaw - cur.getYaw() + 540.0F) % 360.0F - 180.0F) > 5.0F
                                                      || Math.abs(pitch - cur.getPitch()) > 5.0F)) {
                                                   cur.setYaw(yaw);
                                                   cur.setPitch(pitch);
                                                   this.api.teleport(bot, cur);
                                                }
                                             }

                                             if (this.plugin.getConfig().getBoolean("effects.mirror-sneak", true)) {
                                                player.setSneaking(leader.isSneaking());
                                             }
                                          }
                                       }
                                    }
                                 }
                              }
                           }

                           state.lastLeaderPos = leader.getLocation().clone();
                           if (this.air != null) {
                              this.air.record(leader);
                           }
                        } else {
                           this.mountForms.release(faction);
                        }
                     }
                  } catch (Exception ignored) {
                  }
               }

               this.states.keySet().retainAll(seenFactions);
               this.factionPointOverride.keySet().retainAll(normalizedFactions);
               this.factionStyleOverride.keySet().retainAll(normalizedFactions);
               this.moveStates.keySet().retainAll(activeBots);
            } catch (Throwable t) {
               long now = System.currentTimeMillis();
               if (now - this.lastFailureLogMillis >= 10000L) {
                  this.lastFailureLogMillis = now;
                  this.plugin.getLogger().warning("Formation lock tick failed; will retry: " + t);
               }
            }
         }
      }
   }

   private void walkToward(
      Object bot,
      Player player,
      UUID id,
      Location target,
      double maxSpeed,
      double snapDistance,
      double verticalSpeed,
      Location lookAtTarget,
      boolean freeMovement
   ) throws Exception {
      Location now = player.getLocation();
      double dx = target.getX() - now.getX();
      double dz = target.getZ() - now.getZ();
      double dy = target.getY() - now.getY();
      double dist = Math.sqrt(dx * dx + dz * dz);
      boolean uuWalk = this.plugin.getConfig().getBoolean("uu-march.enabled", true);
      double effectiveSnap = uuWalk
         ? Math.max(snapDistance, this.plugin.getConfig().getDouble("uu-march.max-walk-distance", 28.0))
         : snapDistance;
      if (!freeMovement && now.getWorld() != null) {
         double groundY = Collide.standingY(now.getWorld(), target.getX(), target.getZ(), Math.max(now.getY(), target.getY()));
         if (!Double.isNaN(groundY) && target.getY() > groundY) {
            target = target.clone();
            target.setY(groundY);
            dy = target.getY() - now.getY();
         }
      }

      if (dist > effectiveSnap || Math.abs(dy) > 24.0) {
         Location safeTarget = target;
         if (!freeMovement && now.getWorld() != null) {
            double gY = Collide.standingY(now.getWorld(), target.getX(), target.getZ(), target.getY());
            if (!Double.isNaN(gY)) {
               safeTarget = target.clone();
               safeTarget.setY(gY);
            }
         }

         if (Collide.chunkLoaded(safeTarget)) {
            this.api.teleport(bot, safeTarget);
            player.setFallDistance(0.0F);
         }
      } else {
         Location next;
         if (!freeMovement && this.plugin.getConfig().getBoolean("smart-walking.enabled", true)) {
            Mover.State moveState = this.moveStates.computeIfAbsent(id, k -> new Mover.State());
            next = this.mover.step(player, now, target, maxSpeed, verticalSpeed, false, moveState, lookAtTarget);
            if (next == null) {
               if (uuWalk) {
                  Mover.State resetState = this.moveStates.get(id);
                  if (resetState != null) {
                     resetState.vx = 0.0;
                     resetState.vz = 0.0;
                  }

                  player.setFallDistance(0.0F);
                  return;
               }

               if (Collide.chunkLoaded(target)) {
                  this.api.teleport(bot, target);
                  this.effect(target);
                  player.setFallDistance(0.0F);
               }
               return;
            }
         } else {
            next = this.simpleStep(now, target, maxSpeed, verticalSpeed);
         }

         if (!freeMovement && next.getY() < target.getY() && now.getWorld() != null) {
            double floorY = Collide.standingY(now.getWorld(), next.getX(), next.getZ(), now.getY());
            if (!Double.isNaN(floorY) && next.getY() < floorY) {
               next.setY(floorY);
            }
         }

         double moved = next.distance(now);
         if (Collide.chunkLoaded(next)
            && (next.distanceSquared(now) >= 4.0E-4
               || Math.abs((next.getYaw() - now.getYaw() + 540.0F) % 360.0F - 180.0F) > 3.0F
               || Math.abs(next.getPitch() - now.getPitch()) > 3.0F)) {
            this.api.teleport(bot, next);
            player.setFallDistance(0.0F);
         }

         if (this.plugin.getConfig().getBoolean("effects.sprint-animation", true)) {
            double sprintThreshold = uuWalk ? Math.max(0.24, maxSpeed * 0.72) : 0.22;
            player.setSprinting(moved > sprintThreshold);
         }
      }
   }

   private Location simpleStep(Location now, Location target, double maxSpeed, double verticalSpeed) {
      double dx = target.getX() - now.getX();
      double dz = target.getZ() - now.getZ();
      double dy = target.getY() - now.getY();
      double dist = Math.sqrt(dx * dx + dz * dz);
      float yaw = now.getYaw();
      float pitch = now.getPitch();
      double nx = now.getX();
      double nz = now.getZ();
      if (dist > 0.05) {
         double step = dist < 0.8 ? dist * 0.5 : Math.min(dist, maxSpeed);
         step = Math.min(step, dist);
         nx += (dx / dist) * step;
         nz += (dz / dist) * step;
         float moveYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
         if (Math.abs((moveYaw - yaw + 540.0F) % 360.0F - 180.0F) > 2.5F) {
            yaw = Mover.approach(yaw, moveYaw, 30.0F);
         }
      }

      double maxV = Math.max(0.15, verticalSpeed);
      double ny = now.getY() + Math.max(-maxV, Math.min(maxV, dy));
      return new Location(now.getWorld(), nx, ny, nz, yaw, pitch);
   }

   private void effect(Location at) {
      if (this.plugin.getConfig().getBoolean("effects.enabled", true) && at != null && at.getWorld() != null) {
         at.getWorld().spawnParticle(Particle.CLOUD, at.getX(), at.getY() + 1.0, at.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
         at.getWorld().playSound(at, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.5F, 1.2F);
      }
   }

   private static final class State {
      String key = "";
      final Set<UUID> placed = new HashSet<>();
      Location lastLeaderPos;
   }
}