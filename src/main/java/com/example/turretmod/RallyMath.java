package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;

/** The arithmetic behind the rally map and the unit audio. No Minecraft types, so it can be tested on its own. */
public final class RallyMath {
    /** Blocks shown along each side of the map: six chunks. */
    public static final int SPAN = 96;
    public static final int HALF = SPAN / 2;

    private RallyMath() {}

    /** Map pixel to block offset from the west or north edge. */
    public static int toBlock(double pixel, int size) {
        return Math.max(0, Math.min(SPAN - 1, (int) Math.floor(pixel * SPAN / size)));
    }

    /** The middle of a block, in map pixels. */
    public static int toPixel(int block, int size) {
        return Math.max(0, Math.min(size - 1, (int) Math.floor((block + 0.5) * size / SPAN)));
    }

    /** A patrol point must be on the map and outside the 3 by 3 barracks. */
    public static boolean allowed(int dx, int dz) {
        boolean onMap = dx >= -HALF && dx < HALF && dz >= -HALF && dz < HALF;
        boolean inside = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
        return onMap && !inside;
    }

    /** A random number from 0 to count - 1 that is never the previous one. roll is any non-negative number. */
    public static int pickLine(int count, int previous, int roll) {
        if (previous < 0 || previous >= count || count < 2) return roll % count;
        int next = roll % (count - 1);
        return next >= previous ? next + 1 : next;
    }

    /** Stops a whole squad from stacking the same sound into one loud smear. */
    public static final class Limiter {
        private final int voices, spacing;
        private final List<Long> ends = new ArrayList<>();
        private long last = Long.MIN_VALUE / 2;

        public Limiter(int voices, int spacing) {
            this.voices = voices;
            this.spacing = spacing;
        }

        /** True if a sound of this length may start now. */
        public boolean claim(long now, int length) {
            if (now < last) { // a different world, its clock starts over
                ends.clear();
                last = Long.MIN_VALUE / 2;
            }
            ends.removeIf(end -> end <= now);
            if (ends.size() >= voices || now - last < spacing) return false;
            ends.add(now + length);
            last = now;
            return true;
        }
    }
}
