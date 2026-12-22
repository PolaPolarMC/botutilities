package com.kodari.botnick;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

final class Mover {

    static final class State {
        int stuck;
        double vx;
        double vz;
        int strideTicks;
    }

    private final BotNick plugin;

    Mover(BotNick plugin) {
        this.plugin = plugin;
    }

    static float approach(float current, float target, float maxStep) {
        float diff = ((target - current + 540.0f) % 360.0f) - 180.0f;
        if (Math.abs(diff) <= maxStep) return target;
        return current + Math.signum(diff) * maxStep;
    }

    static float yawTo(Location from, Location to) {
        if (from == null || to == null) return from != null ? from.getYaw() : 0.0f;
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1.0e-6) return from.getYaw();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    static float pitchTo(Location from, Location to) {
        if (from == null || to == null) return from != null ? from.getPitch() : 0.0f;
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double horiz = Math.max(1.0e-5, Math.sqrt(dx * dx + dz * dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        return Math.max(-90.0f, Math.min(90.0f, pitch));
    }

    Location step(Player bot, Location now, Location target, double maxSpeed, double vSpeed, boolean hover, State st) {
        return step(bot, now, target, maxSpeed, vSpeed, hover, st, null);
    }

    Location step(Player bot, Location now, Location target, double maxSpeed, double vSpeed, boolean hover, State st, Location lookAtTarget) {
        if (now == null || target == null || now.getWorld() == null) return now;
        if (st == null) st = new State();
        World world = now.getWorld();
        double dx = target.getX() - now.getX();
        double dz = target.getZ() - now.getZ();
        double dy = target.getY() - now.getY();
        double dist = Math.sqrt(dx * dx + dz * dz);
        boolean wantsMove = dist > 0.05;
        double desiredSpeed = dist < 0.9 ? dist * 0.42 : Math.min(dist, maxSpeed);
        desiredSpeed = Math.min(desiredSpeed, dist);
        double ux = wantsMove ? dx / dist : 0.0;
        double uz = wantsMove ? dz / dist : 0.0;

        double targetVx = ux * desiredSpeed;
        double targetVz = uz * desiredSpeed;
        double accel = plugin.getConfig().getDouble("uu-march.acceleration", 0.35);
        accel = Math.max(0.05, Math.min(1.0, accel));
        st.vx += (targetVx - st.vx) * accel;
        st.vz += (targetVz - st.vz) * accel;
        if (!wantsMove) {
            st.vx *= 0.35;
            st.vz *= 0.35;
            if (Math.abs(st.vx) < 1.0e-4) st.vx = 0.0;
            if (Math.abs(st.vz) < 1.0e-4) st.vz = 0.0;
        }
        double stepLen = Math.hypot(st.vx, st.vz);
        if (stepLen > dist && dist > 0.001) {
            double scale = dist / stepLen;
            st.vx *= scale;
            st.vz *= scale;
        }
        double tx = now.getX() + st.vx;
        double tz = now.getZ() + st.vz;
        double[][] tries = wantsMove
                ? new double[][]{{tx, tz}, {tx, now.getZ()}, {now.getX(), tz}}
                : new double[][]{{now.getX(), now.getZ()}};
        double nx = now.getX();
        double ny = now.getY();
        double nz = now.getZ();

        for (double[] t : tries) {
            double y = Collide.standingY(world, t[0], t[1], now.getY());
            if (Double.isNaN(y)) {
                if (hover) {
                    nx = t[0];
                    nz = t[1];
                    ny = now.getY() + Math.max(-vSpeed, Math.min(vSpeed, dy));
                    break;
                }
                if (dy < -3.0 && !Collide.hits(world, t[0], now.getY() - 0.5, t[1])) {
                    nx = t[0];
                    nz = t[1];
                    ny = now.getY() - Math.min(0.75, -dy);
                    break;
                }
                continue;
            }
            double rise = y - now.getY();
            if (rise > Collide.STEP) {
                double hopY = now.getY() + Math.min(rise, 0.48);
                if (Collide.hits(world, now.getX(), hopY, now.getZ())) continue;
                ny = hopY;
                if (!Collide.hits(world, t[0], hopY, t[1])) {
                    nx = t[0];
                    nz = t[1];
                }
            } else {
                nx = t[0];
                nz = t[1];
                ny = rise < 0 ? Math.max(y, now.getY() - 0.75) : y;
            }
            break;
        }

        double horizontal = Math.hypot(nx - now.getX(), nz - now.getZ());
        if (wantsMove && dist > 0.6 && horizontal < 0.012) {
            st.stuck++;
            st.strideTicks = 0;
            if (plugin.getConfig().getBoolean("smart-walking.bridge-when-stuck", true)
                    && st.stuck >= plugin.getConfig().getInt("smart-walking.stuck-ticks-before-bridge", 6)) {
                tryBridge(bot, now, ux, uz);
            }
            if (st.stuck >= plugin.getConfig().getInt("smart-walking.give-up-ticks", 40)) {
                st.stuck = 0;
                return null;
            }
        } else if (horizontal >= 0.012) {
            st.stuck = 0;
            st.strideTicks++;
        } else {
            st.strideTicks = 0;
        }

        float turnRate = (float) Math.max(6.0, Math.min(60.0, plugin.getConfig().getDouble("uu-march.turn-speed", 22.0)));
        float yaw = now.getYaw();
        float pitch = now.getPitch();

        Location botEye = new Location(world, nx, ny + bot.getEyeHeight(), nz);
        if (lookAtTarget != null && lookAtTarget.getWorld() == world) {
            float desiredYaw = yawTo(botEye, lookAtTarget);
            float desiredPitch = pitchTo(botEye, lookAtTarget);
            float yawDiff = Math.abs(((desiredYaw - yaw + 540.0f) % 360.0f) - 180.0f);
            if (yawDiff > 2.0f) {
                yaw = approach(yaw, desiredYaw, turnRate);
            }
            if (Math.abs(desiredPitch - pitch) > 3.0f) {
                pitch = approach(pitch, desiredPitch, turnRate * 0.75f);
            }
        } else if (horizontal > 0.03) {
            float moveYaw = (float) Math.toDegrees(Math.atan2(-(nx - now.getX()), nz - now.getZ()));
            float yawDiff = Math.abs(((moveYaw - yaw + 540.0f) % 360.0f) - 180.0f);
            if (yawDiff > 2.0f) {
                yaw = approach(yaw, moveYaw, turnRate);
            }
            if (Math.abs(0.0f - pitch) > 3.0f) {
                pitch = approach(pitch, 0.0f, turnRate * 0.5f);
            }
        } else {
            float targetYaw = target.getYaw();
            float yawDiff = Math.abs(((targetYaw - yaw + 540.0f) % 360.0f) - 180.0f);
            if (yawDiff > 3.0f) {
                yaw = approach(yaw, targetYaw, turnRate * 0.65f);
            }
            if (Math.abs(0.0f - pitch) > 3.0f) {
                pitch = approach(pitch, 0.0f, turnRate * 0.5f);
            }
        }

        return new Location(world, nx, ny, nz, yaw, pitch);
    }

    private void tryBridge(Player bot, Location now, double ux, double uz) {
        World world = now.getWorld();
        if (world == null) return;
        double aheadX = now.getX() + ux * 0.9;
        double aheadZ = now.getZ() + uz * 0.9;
        int by = (int) Math.floor(now.getY() - 1.0E-4);
        Block floor = world.getBlockAt((int) Math.floor(aheadX), by, (int) Math.floor(aheadZ));
        if (floor.isPassable() || floor.isReplaceable()) BlockPlacer.place(bot, floor);
    }
}
