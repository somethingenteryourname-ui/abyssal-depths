package dev.abyssaldepths.client.render;

import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class AbyssRenderState extends LivingEntityRenderState {
    /** 0..1 how hard it is swimming. */
    public float swim;
    /** 0..1 progress of a bite. */
    public float bite;
    /** 0 -> 1 -> 0 during a special move (ink, roar, slam, throw). */
    public float special;
    /** 1 while a boss is asleep. */
    public float dormant;
    public float swimPitch;
    public int variant;
    public Identifier texture;
    @Nullable public Identifier glow;

    /** Leviathan body pieces, relative to the head. */
    public final List<Segment> segments = new ArrayList<>();

    public static class Segment extends AbyssRenderState {
        public double dx, dy, dz;
        public float segYaw, segPitch;
        public boolean tail;
    }
}
