package dev.abyssaldepths;

/** The numbers the deep world is built on (they match the data pack). */
public final class DeepWorld {
    private DeepWorld() {}

    /** Bottom of the overworld before this mod (vanilla). */
    public static final int OLD_BOTTOM = -64;
    /** New bottom of the overworld. */
    public static final int NEW_BOTTOM = -512;
    /** Lava below this height only; vanilla is bottom + 10. */
    public static final int LAVA_LEVEL = NEW_BOTTOM + 10;

    /** True for a world whose noise goes below the vanilla bottom (our overworld). */
    public static boolean isDeep(int bottomY) {
        return bottomY < OLD_BOTTOM;
    }
}
