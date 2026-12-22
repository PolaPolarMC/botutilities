package com.kodari.botnick;

import io.papermc.paper.entity.TeleportFlag;
import io.papermc.paper.entity.TeleportFlag.EntityState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

final class MountForms {
   private static final double HARD_SNAP_DIST = 18.0;
   private static final double BOAT_MAX_SPEED = 0.42;
   private static final double GHAST_MAX_SPEED = 0.34;

   private final BotNick plugin;
   private final NamespacedKey tag;
   private final Map<String, Map<Integer, Entity>> mounts = new HashMap<>();
   private final Map<String, String> mountStyles = new HashMap<>();

   MountForms(BotNick plugin) {
      this.plugin = plugin;
      this.tag = new NamespacedKey(plugin, "form_mount");
   }

   private static boolean isBoat(String style) {
      return style.equals("boat") || style.equals("naval") || style.equals("boatform");
   }

   private static boolean isGhast(String style) {
      return style.equals("ghast")
         || style.equals("happyghast")
         || style.equals("happy-ghast")
         || style.equals("ghastform")
         || style.equals("ghast-form");
   }

   static boolean isMountStyle(String style) {
      return isBoat(style) || isGhast(style);
   }

   boolean tick(String faction, String style, Player leader, List<Player> riders, double spacing) {
      if (leader == null || !leader.isOnline() || riders == null) {
         return false;
      }

      String normalized = isGhast(style) ? "ghast" : "boat";
      String prev = this.mountStyles.get(faction);
      if (prev != null && !prev.equals(normalized)) {
         this.release(faction);
      }

      this.mountStyles.put(faction, normalized);
      boolean ghast = isGhast(style);
      int perMount = ghast ? Math.max(1, Math.min(4, this.plugin.getConfig().getInt("mount-forms.ghast-riders", 4))) : 1;
      int needed = (riders.size() + perMount - 1) / perMount;
      Map<Integer, Entity> group = this.mounts.computeIfAbsent(faction, k -> new HashMap<>());
      List<Integer> remove = new ArrayList<>();

      for (Entry<Integer, Entity> entry : group.entrySet()) {
         if (entry.getKey() >= needed || !entry.getValue().isValid() || entry.getValue().getWorld() != leader.getWorld()) {
            remove.add(entry.getKey());
         }
      }

      for (int idx : remove) {
         this.discard(group.remove(idx));
      }

      Location leaderLoc = leader.getLocation();
      double rad = Math.toRadians(leaderLoc.getYaw());
      double fx = -Math.sin(rad);
      double fz = Math.cos(rad);
      double rx = Math.cos(rad);
      double rz = Math.sin(rad);
      double step = ghast ? Math.max(6.0, spacing * 2.6) : Math.max(3.2, spacing * 1.7);
      double height = ghast ? this.plugin.getConfig().getDouble("mount-forms.ghast-height", 7.0) : 0.0;

      for (int i = 0; i < needed; i++) {
         int side = i % 2 == 0 ? 1 : -1;
         int rank = i / 2 + 1;
         double along = -rank * step;
         double across = side * rank * step * 0.85;
         double tx = leaderLoc.getX() + fx * along + rx * across;
         double tz = leaderLoc.getZ() + fz * along + rz * across;
         double ty = leaderLoc.getY() + height;

         if (!ghast) {
            double waterY = this.findWaterSurface(leaderLoc.getWorld(), tx, tz, leaderLoc.getBlockY());
            if (Double.isNaN(waterY)) {
               waterY = this.findWaterSurface(leaderLoc.getWorld(), leaderLoc.getBlockX(), leaderLoc.getBlockZ(), leaderLoc.getBlockY());
            }
            if (!Double.isNaN(waterY)) {
               ty = waterY - 0.1;
            }
         }

         Location target = new Location(leaderLoc.getWorld(), tx, ty, tz, leaderLoc.getYaw(), 0.0F);
         Entity mount = group.get(i);
         if (mount == null) {
            mount = this.spawn(target, ghast);
            if (mount == null) {
               return false;
            }
            group.put(i, mount);
         }

         this.driveMount(mount, target, ghast);

         for (int seat = 0; seat < perMount; seat++) {
            int riderIdx = i * perMount + seat;
            if (riderIdx >= riders.size()) {
               break;
            }

            Player rider = riders.get(riderIdx);
            if (rider.getVehicle() != mount) {
               if (rider.isInsideVehicle()) {
                  rider.leaveVehicle();
               }
               if (!mount.addPassenger(rider)) {
                  return false;
               }
            }
            rider.setFallDistance(0.0F);
         }
      }

      return true;
   }

   private void driveMount(Entity mount, Location target, boolean ghast) {
      Location now = mount.getLocation();
      double dx = target.getX() - now.getX();
      double dy = target.getY() - now.getY();
      double dz = target.getZ() - now.getZ();
      double horizDist = Math.sqrt(dx * dx + dz * dz);

      if (now.getWorld() != target.getWorld() || horizDist > HARD_SNAP_DIST || Math.abs(dy) > 16.0) {
         mount.teleport(target, new TeleportFlag[]{EntityState.RETAIN_PASSENGERS});
         mount.setVelocity(new Vector(0.0, 0.0, 0.0));
         return;
      }

      // Smoothly steer yaw toward movement direction (or leader yaw when nearly parked).
      float desiredYaw = horizDist > 0.35
         ? (float) Math.toDegrees(Math.atan2(-dx, dz))
         : target.getYaw();
      float newYaw = approachYaw(now.getYaw(), desiredYaw, ghast ? 10.0F : 16.0F);
      mount.setRotation(newYaw, 0.0F);

      Vector curVel = mount.getVelocity();
      if (ghast) {
         double maxSpeed = GHAST_MAX_SPEED;
         double vx = horizDist > 0.15 ? (dx / horizDist) * Math.min(maxSpeed, horizDist * 0.22) : 0.0;
         double vz = horizDist > 0.15 ? (dz / horizDist) * Math.min(maxSpeed, horizDist * 0.22) : 0.0;
         double vy = Math.max(-0.22, Math.min(0.22, dy * 0.20));
         mount.setVelocity(new Vector(
            curVel.getX() * 0.45 + vx * 0.55,
            curVel.getY() * 0.45 + vy * 0.55,
            curVel.getZ() * 0.45 + vz * 0.55
         ));
      } else {
         // Boats use real gravity & water buoyancy; only push horizontally so they bob & wake naturally.
         double maxSpeed = BOAT_MAX_SPEED;
         double vx = horizDist > 0.20 ? (dx / horizDist) * Math.min(maxSpeed, horizDist * 0.24) : 0.0;
         double vz = horizDist > 0.20 ? (dz / horizDist) * Math.min(maxSpeed, horizDist * 0.24) : 0.0;
         double vy = curVel.getY();
         if (dy > 0.45 && mount.isInWater()) {
            vy = Math.min(0.18, dy * 0.18);
         }
         mount.setVelocity(new Vector(
            curVel.getX() * 0.35 + vx * 0.65,
            vy,
            curVel.getZ() * 0.35 + vz * 0.65
         ));
      }
   }

   private static float approachYaw(float current, float target, float maxStep) {
      float diff = (target - current + 540.0F) % 360.0F - 180.0F;
      if (Math.abs(diff) <= maxStep) {
         return target;
      }
      return current + Math.signum(diff) * maxStep;
   }

   private double findWaterSurface(World world, double x, double z, int startY) {
      if (world == null) {
         return Double.NaN;
      }
      int bx = (int) Math.floor(x);
      int bz = (int) Math.floor(z);
      int minY = Math.max(world.getMinHeight(), startY - 32);
      int maxY = Math.min(world.getMaxHeight() - 1, startY + 4);

      for (int y = maxY; y >= minY; y--) {
         Block block = world.getBlockAt(bx, y, bz);
         if (block.isLiquid() && !world.getBlockAt(bx, y + 1, bz).isLiquid()) {
            return y + 1.0;
         }
      }

      return Double.NaN;
   }

   private Entity spawn(Location loc, boolean ghast) {
      World world = loc.getWorld();

      EntityType type;
      try {
         type = ghast ? EntityType.valueOf("HAPPY_GHAST") : EntityType.valueOf("OAK_BOAT");
      } catch (IllegalArgumentException ex) {
         this.plugin.getLogger().warning((ghast ? "Happy ghast" : "Boat") + " formations need a newer server version.");
         return null;
      }

      Entity entity = world.spawnEntity(loc, type);
      entity.setPersistent(false);
      // Keep gravity ON for boats so they sit & bob in water naturally.
      entity.setGravity(!ghast);
      entity.setInvulnerable(true);
      entity.getPersistentDataContainer().set(this.tag, PersistentDataType.BYTE, (byte) 1);
      if (entity instanceof LivingEntity living) {
         living.setAI(false);
         if (ghast) {
            try {
               Material harness = Material.valueOf(this.plugin.getConfig().getString("mount-forms.ghast-harness", "WHITE_HARNESS"));
               EquipmentSlot body = EquipmentSlot.valueOf("BODY");
               if (living.getEquipment() == null) {
                  throw new IllegalStateException("Happy Ghast has no equipment API");
               }
               ItemStack item = new ItemStack(harness);
               living.getEquipment().setItem(body, item);
               ItemStack equipped = living.getEquipment().getItem(body);
               if (equipped == null || equipped.getType() != harness) {
                  throw new IllegalStateException("Happy Ghast rejected harness in BODY slot");
               }
            } catch (NoSuchMethodError | RuntimeException ex) {
               this.plugin.getLogger().warning("Happy Ghast harness unavailable. Use Paper 1.21.6+ and valid mount-forms.ghast-harness.");
               entity.remove();
               return null;
            }
         }
      }

      return entity;
   }

   private void discard(Entity entity) {
      if (entity != null) {
         entity.eject();
         entity.remove();
      }
   }

   void release(String faction) {
      this.mountStyles.remove(faction);
      Map<Integer, Entity> group = this.mounts.remove(faction);
      if (group != null) {
         for (Entity mount : group.values()) {
            this.discard(mount);
         }
      }
   }

   void releaseAll() {
      for (String faction : new ArrayList<>(this.mounts.keySet())) {
         this.release(faction);
      }
   }

   boolean isMount(UUID id) {
      for (Map<Integer, Entity> group : this.mounts.values()) {
         for (Entity mount : group.values()) {
            if (mount.getUniqueId().equals(id)) {
               return true;
            }
         }
      }
      return false;
   }
}