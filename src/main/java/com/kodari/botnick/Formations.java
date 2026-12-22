package com.kodari.botnick;

import java.util.Locale;

/**
 * Shared realistic formation math. Used by FormationLock (foot + mount targets),
 * MountForms (boat/ghast layout), and any future consumer. Offsets are returned in
 * local (along, across) space: along is negative = behind the leader; across is
 * positive = to the leader's right.
 */
final class Formations {
    record Offset(double along, double across) {}

    static final double BOT_WIDTH = 0.6;
    static final double MIN_GAP = 1.8;
    static final double BOAT_WIDTH = 1.4;
    static final double BOAT_MIN_GAP = 3.4;
    static final double GHAST_WIDTH = 4.0;
    static final double GHAST_MIN_GAP = 6.5;

    private Formations() {}

    static boolean isBoatStyle(String style) {
        if (style == null) return false;
        String s = style.toLowerCase(Locale.ROOT);
        return s.startsWith("boat") || s.equals("naval");
    }

    static boolean isGhastStyle(String style) {
        if (style == null) return false;
        String s = style.toLowerCase(Locale.ROOT);
        return s.startsWith("ghast") || s.equals("happyghast") || s.equals("happy-ghast");
    }

    static boolean isMountStyle(String style) {
        return isBoatStyle(style) || isGhastStyle(style);
    }

    /** Resolve a style string to offsets for `count` followers (leader NOT included). */
    static Offset[] forStyle(String style, int count, double spacing) {
        if (count <= 0) return new Offset[0];
        String s = style == null ? "wedge" : style.toLowerCase(Locale.ROOT);

        boolean mount = isMountStyle(s);
        double gap = mount
                ? Math.max(isGhastStyle(s) ? GHAST_MIN_GAP : BOAT_MIN_GAP, spacing)
                : Math.max(MIN_GAP, spacing);

        // Foot formations
        switch (s) {
            case "column": case "single-file": case "file": return column(count, gap);
            case "line": case "wall": return line(count, gap);
            case "wedge": case "v": return wedge(count, gap);
            case "box": case "square": return box(count, gap);
            case "phalanx": return phalanx(count, gap);
            case "diamond": return diamond(count, gap);
            case "arrow": return arrow(count, gap);
            case "circle": case "ring": return circle(count, gap);
            case "echelon": return echelon(count, gap);
            case "flank": return flank(count, gap);
            case "chevron": return chevron(count, gap);
        }

        // Boat formations
        switch (s) {
            case "boat": case "naval": case "boatform": return wedge(count, gap);
            case "boat-line": case "boat-wall": return line(count, gap);
            case "boat-column": case "boat-caravan": case "boat-convoy": return column(count, gap);
            case "boat-escort": case "boat-pickett": return boatEscort(count, gap);
            case "boat-chevron": return chevron(count, gap);
            case "boat-arc": return arc(count, gap, 0.8);
        }

        // Ghast formations
        switch (s) {
            case "ghast": case "ghastform": case "happyghast": case "happy-ghast": return wedge(count, gap);
            case "ghast-matrix": case "ghast-grid": return grid(count, gap);
            case "ghast-ring": case "ghast-circle": return circle(count, gap);
            case "ghast-halo": return circle(count, gap * 1.4);
            case "ghast-column": case "ghast-file": return column(count, gap);
            case "ghast-delta": case "ghast-triangle": return delta(count, gap);
            case "ghast-swarm": case "ghast-cloud": return swarm(count, gap);
            case "ghast-echelon": return echelon(count, gap);
        }

        // Unknown -> wedge
        return wedge(count, gap);
    }

    // ---- Foot formation shapes ----

    /** Realistic V: leader at apex, alternating arms, diagonal depth slightly compressed. */
    private static Offset[] wedge(int count, double gap) {
        Offset[] out = new Offset[count];
        for (int i = 0; i < count; i++) {
            int n = i + 1;                            // 1-indexed follower
            int side = (n % 2 == 1) ? -1 : 1;         // alternate left/right
            int rank = (n + 1) / 2;                   // 1, 1, 2, 2, 3, 3, ...
            double along = -rank * gap * 0.85;        // 45°-ish diagonal compression
            double across = side * rank * gap;
            out[i] = new Offset(along, across);
        }
        return out;
    }

    private static Offset[] line(int count, double gap) {
        Offset[] out = new Offset[count];
        double mid = (count - 1) / 2.0;
        for (int i = 0; i < count; i++) {
            out[i] = new Offset(-gap * 0.6, (i - mid) * gap);
        }
        return out;
    }

    private static Offset[] column(int count, double gap) {
        Offset[] out = new Offset[count];
        for (int i = 0; i < count; i++) {
            double lateral = (i % 2 == 1) ? gap * 0.12 : 0;     // subtle stagger
            out[i] = new Offset(-(i + 1) * gap, lateral);
        }
        return out;
    }

    /** Interleaved rows so followers don't align in rigid files. */
    private static Offset[] phalanx(int count, double gap) {
        Offset[] out = new Offset[count];
        int cols = Math.max(3, (int) Math.ceil(Math.sqrt(count * 1.5)));
        double midCol = (cols - 1) / 2.0;
        for (int i = 0; i < count; i++) {
            int row = i / cols;
            int col = i % cols;
            double stagger = (row % 2 == 0) ? 0 : gap * 0.5;
            out[i] = new Offset(
                    -(0.6 + row * 0.9) * gap,
                    (col - midCol) * gap + stagger);
        }
        return out;
    }

    private static Offset[] box(int count, double gap) {
        int side = Math.max(2, (int) Math.ceil(Math.sqrt(count)));
        Offset[] out = new Offset[count];
        int idx = 0;
        double mid = (side - 1) / 2.0;
        // Back row
        for (int c = 0; c < side && idx < count; c++, idx++) {
            out[idx] = new Offset(-(side * gap), (c - mid) * gap);
        }
        // Right column
        for (int r = 1; r < side - 1 && idx < count; r++, idx++) {
            out[idx] = new Offset(-(side - 1 - r) * gap, (side - 1 - mid) * gap);
        }
        // Front row
        for (int c = side - 1; c >= 0 && idx < count; c--, idx++) {
            out[idx] = new Offset(-gap, (c - mid) * gap);
        }
        // Left column
        for (int r = side - 2; r > 0 && idx < count; r--, idx++) {
            out[idx] = new Offset(-(side - 1 - r) * gap, -mid * gap);
        }
        // Fill if more followers than perimeter
        while (idx < count) {
            out[idx] = new Offset(-gap, 0);
            idx++;
        }
        return out;
    }

    private static Offset[] diamond(int count, double gap) {
        Offset[] out = new Offset[count];
        int idx = 0;
        int layers = 1;
        while (idx < count) {
            int perSide = layers * 2;   // positions per edge of diamond
            for (int p = 0; p < 4 && idx < count; p++) {
                for (int k = 0; k < layers && idx < count; k++, idx++) {
                    double along;
                    double across;
                    switch (p) {
                        case 0: along = -layers * gap - k * gap * 0.5; across = -layers * gap + k * gap; break;
                        case 1: along = -layers * gap - k * gap * 0.5; across = layers * gap - k * gap; break;
                        case 2: along = -(layers + 1) * gap - k * gap; across = layers * gap; break;
                        default: along = -(layers + 1) * gap - k * gap; across = -layers * gap; break;
                    }
                    out[idx] = new Offset(along, across);
                }
            }
            layers++;
        }
        return out;
    }

    private static Offset[] arrow(int count, double gap) {
        Offset[] out = new Offset[count];
        if (count == 0) return out;
        out[0] = new Offset(-gap * 0.6, 0);
        int idx = 1;
        int rank = 1;
        while (idx < count) {
            for (int side = -1; side <= 1 && idx < count; side += 2) {
                out[idx++] = new Offset(-(0.6 + rank * 0.9) * gap, side * rank * gap * 0.75);
            }
            rank++;
        }
        return out;
    }

    private static Offset[] circle(int count, double gap) {
        Offset[] out = new Offset[count];
        double radius = Math.max(2.5, (count * gap) / (2 * Math.PI));
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 * i) / count;
            out[i] = new Offset(-radius * 0.6 + Math.cos(angle) * radius, Math.sin(angle) * radius);
        }
        return out;
    }

    private static Offset[] echelon(int count, double gap) {
        Offset[] out = new Offset[count];
        for (int i = 0; i < count; i++) {
            out[i] = new Offset(-(i + 1) * gap * 0.85, (i + 1) * gap * 0.85);
        }
        return out;
    }

    private static Offset[] flank(int count, double gap) {
        Offset[] out = new Offset[count];
        for (int i = 0; i < count; i++) {
            int side = (i % 2 == 0) ? -1 : 1;
            int rank = (i / 2) + 1;
            out[i] = new Offset(-(rank) * gap * 0.9, side * (gap * 1.4) * (1 + rank * 0.2));
        }
        return out;
    }

    private static Offset[] chevron(int count, double gap) {
        Offset[] out = new Offset[count];
        for (int i = 0; i < count; i++) {
            int n = i + 1;
            int side = (n % 2 == 1) ? -1 : 1;
            int rank = (n + 1) / 2;
            out[i] = new Offset(-rank * gap * 0.85, side * rank * gap * 0.9);
        }
        return out;
    }

    private static Offset[] arc(int count, double gap, double curvature) {
        Offset[] out = new Offset[count];
        double arcSpan = Math.min(Math.PI, count * gap / 8.0);
        double radius = Math.max(3.0, (count * gap) / Math.max(0.1, arcSpan));
        for (int i = 0; i < count; i++) {
            double t = count == 1 ? 0 : (i / (double) (count - 1)) - 0.5;   // -0.5 .. 0.5
            double angle = t * arcSpan;
            out[i] = new Offset(
                    -(radius * 0.5 - Math.cos(angle) * radius),
                    Math.sin(angle) * radius);
        }
        return out;
    }

    // ---- Mount-oriented shapes ----

    /** Escort: leader-equivalent in center, followers surround at a ring. */
    private static Offset[] boatEscort(int count, double gap) {
        Offset[] out = new Offset[count];
        if (count == 0) return out;
        double radius = Math.max(gap * 1.4, 3.5);
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 * i) / count;
            out[i] = new Offset(-radius * 0.5 + Math.cos(angle) * radius, Math.sin(angle) * radius);
        }
        return out;
    }

    private static Offset[] grid(int count, double gap) {
        Offset[] out = new Offset[count];
        int cols = Math.max(2, (int) Math.ceil(Math.sqrt(count)));
        double midCol = (cols - 1) / 2.0;
        for (int i = 0; i < count; i++) {
            int row = i / cols;
            int col = i % cols;
            out[i] = new Offset(-(row + 1) * gap, (col - midCol) * gap);
        }
        return out;
    }

    private static Offset[] delta(int count, double gap) {
        Offset[] out = new Offset[count];
        int idx = 0;
        int row = 1;
        while (idx < count) {
            for (int c = 0; c < row && idx < count; c++, idx++) {
                double mid = (row - 1) / 2.0;
                out[idx] = new Offset(-row * gap * 0.9, (c - mid) * gap);
            }
            row++;
        }
        return out;
    }

    private static Offset[] swarm(int count, double gap) {
        Offset[] out = new Offset[count];
        long seed = 0x9E3779B97F4A7C15L;
        for (int i = 0; i < count; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double a = ((seed >>> 33) & 0x7FFFFFF) / (double) 0x7FFFFFF;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double b = ((seed >>> 33) & 0x7FFFFFF) / (double) 0x7FFFFFF;
            double angle = a * Math.PI * 2;
            double radius = (1.5 + b * 3.5) * gap;
            out[i] = new Offset(-radius * 0.6 + Math.cos(angle) * radius, Math.sin(angle) * radius);
        }
        return out;
    }
}