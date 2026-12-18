package dev.abyssaldepths.entity;

/**
 * How a creature lives: which depths it likes, how it moves and whether it hunts.
 * Speeds are blocks per tick.
 */
public final class Profile {
    public enum Kind { SWIMMER, SCHOOL, DRIFTER, BENTHIC }
    public enum Hunt { NONE, PLAYERS, PLAYERS_AND_FISH }

    public int minY = -512, maxY = 62;
    public double cruise = 0.12, chase = 0.3;
    public double agility = 0.12;
    public float turnRate = 12.0F;
    public double drag = 0.9;
    public Kind kind = Kind.SWIMMER;
    public Hunt hunt = Hunt.NONE;
    public boolean shy = false;
    public double huntRange = 16.0;
    public double reach = 0.8;
    public int biteCooldown = 20;
    public double wanderXZ = 12.0, wanderY = 5.0;
    public double lookahead = 1.5;
    public int specialLength = 30;

    public static Profile of() { return new Profile(); }

    public Profile band(int min, int max) { this.minY = min; this.maxY = max; return this; }
    public Profile speed(double cruise, double chase) { this.cruise = cruise; this.chase = chase; return this; }
    public Profile agility(double agility, float turnRate) { this.agility = agility; this.turnRate = turnRate; return this; }
    public Profile drag(double drag) { this.drag = drag; return this; }
    public Profile kind(Kind kind) { this.kind = kind; return this; }
    public Profile hunts(Hunt hunt, double range) { this.hunt = hunt; this.huntRange = range; return this; }
    public Profile shy() { this.shy = true; return this; }
    public Profile bite(double reach, int cooldown) { this.reach = reach; this.biteCooldown = cooldown; return this; }
    public Profile wander(double xz, double y) { this.wanderXZ = xz; this.wanderY = y; return this; }
    public Profile lookahead(double lookahead) { this.lookahead = lookahead; return this; }
    public Profile special(int ticks) { this.specialLength = ticks; return this; }
}
