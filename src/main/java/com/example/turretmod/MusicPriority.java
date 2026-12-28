package com.example.turretmod;

/**
 * Which boss's music plays. War Machine X always wins while it is about; Alpha Predator's theme plays when it is
 * not. Distances are in blocks from the listener to the nearest of each, or infinity. No Minecraft types.
 */
public final class MusicPriority {
    public static final int NONE = 0, WAR = 1, ALPHA = 2;
    /** Close enough to claim the music; a little more is allowed to whoever has it, so it does not flicker. */
    public static final double WAR_NEAR = 64, WAR_FAR = 80, ALPHA_NEAR = 80, SLACK = 8;

    private MusicPriority() {}

    public static int choose(double war, double alpha, int current) {
        if (war <= WAR_NEAR + (current == WAR ? SLACK : 0)) return WAR;
        if (alpha <= ALPHA_NEAR + (current == ALPHA ? SLACK : 0)) return ALPHA;
        // Far off with nothing else to hear, War Machine's theme carries on, faintly.
        return war <= WAR_FAR + (current == WAR ? SLACK : 0) ? WAR : NONE;
    }
}
