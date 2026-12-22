package com.kodari.botnick;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;

import java.util.TreeSet;

final class Collide {
    static final double HALF_WIDTH = 0.3;
    static final double HEIGHT = 1.8;
    static final double STEP = 0.6;
    static final double JUMP = 1.25;

    private Collide() {
    }

    static boolean chunkLoaded(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        return loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
    }

    static boolean hits(World world, double x, double y, double z) {
        BoundingBox body = new BoundingBox(
                x - HALF_WIDTH, y, z - HALF_WIDTH,
                x + HALF_WIDTH, y + HEIGHT, z + HALF_WIDTH);
        int x0 = (int) Math.floor(body.getMinX());
        int x1 = (int) Math.floor(body.getMaxX());
        int y0 = (int) Math.floor(body.getMinY());
        int y1 = (int) Math.floor(body.getMaxY());
        int z0 = (int) Math.floor(body.getMinZ());
        int z1 = (int) Math.floor(body.getMaxZ());
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) return false;
                for (int by = y0; by <= y1; by++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (block.isPassable()) continue;
                    VoxelShape shape = block.getCollisionShape();
                    for (BoundingBox part : shape.getBoundingBoxes()) {
                        // Avoid cloning: test overlap manually against the shifted AABB.
                        double minX = part.getMinX() + bx;
                        double minY = part.getMinY() + by;
                        double minZ = part.getMinZ() + bz;
                        double maxX = part.getMaxX() + bx;
                        double maxY = part.getMaxY() + by;
                        double maxZ = part.getMaxZ() + bz;
                        if (minX < body.getMaxX() && maxX > body.getMinX()
                                && minY < body.getMaxY() && maxY > body.getMinY()
                                && minZ < body.getMaxZ() && maxZ > body.getMinZ()) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    static double standingY(World world, double x, double z, double fromY) {
        TreeSet<Double> candidates = new TreeSet<>();
        int top = (int) Math.floor(fromY + JUMP) + 1;
        int bottom = (int) Math.floor(fromY - 3.0) - 1;
        int x0 = (int) Math.floor(x - HALF_WIDTH);
        int x1 = (int) Math.floor(x + HALF_WIDTH);
        int z0 = (int) Math.floor(z - HALF_WIDTH);
        int z1 = (int) Math.floor(z + HALF_WIDTH);
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) return Double.NaN;
                for (int by = bottom; by <= top; by++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (block.isPassable()) continue;
                    for (BoundingBox part : block.getCollisionShape().getBoundingBoxes()) {
                        double surface = by + part.getMaxY();
                        if (surface >= fromY - 3.0 && surface <= fromY + JUMP) {
                            candidates.add(surface);
                        }
                    }
                }
            }
        }
        // Iterate DESCENDING so we return the highest valid surface a bot can stand on.
        for (double y : candidates.descendingSet()) {
            if (!hits(world, x, y, z) && hits(world, x, y - 0.02, z)) return y;
        }
        return Double.NaN;
    }
}