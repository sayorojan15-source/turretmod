package com.example.turretmod;

/** The soldiers a barracks can deploy. */
public enum UnitType {
    //     barracks level needed, price in emeralds, base health, range
    SCOUT(1, 4, 20, 13),
    TROOPER(2, 16, 30, 18),
    RIOTER(3, 14, 80, 12),
    RAIL(4, 24, 32, 22),
    FLAME(4, 20, 44, 6),
    JET(4, 32, 40, 20);

    public final int level, cost, health, range;

    UnitType(int level, int cost, int health, int range) {
        this.level = level;
        this.cost = cost;
        this.health = health;
        this.range = range;
    }

    public static UnitType byId(int id) {
        return values()[Math.floorMod(id, values().length)];
    }
}
