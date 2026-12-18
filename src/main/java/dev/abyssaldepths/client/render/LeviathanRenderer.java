package dev.abyssaldepths.client.render;

import dev.abyssaldepths.AbyssalDepths;
import dev.abyssaldepths.client.model.AbyssModel;
import dev.abyssaldepths.entity.giant.LeviathanEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Draws the leviathan's head like any creature, then one body piece at each
 * point along the path its head swam, ending in the tail fluke.
 */
public class LeviathanRenderer extends AbyssRenderer<LeviathanEntity> {
    private final AbyssModel segmentModel;
    private final AbyssModel tailModel;
    private final Identifier segTex, segGlow, tailTex, tailGlow;
    private final float segScale;

    public LeviathanRenderer(EntityRendererFactory.Context ctx, AbyssModel head, AbyssModel segment, AbyssModel tail, float scale, String prefix) {
        super(ctx, head, scale, scale * 0.9F, true, true, prefix);
        this.segmentModel = segment;
        this.tailModel = tail;
        this.segScale = scale;
        this.segTex = AbyssalDepths.id("textures/entity/" + prefix + "_segment.png");
        this.segGlow = AbyssalDepths.id("textures/entity/" + prefix + "_segment_glow.png");
        this.tailTex = AbyssalDepths.id("textures/entity/" + prefix + "_tail.png");
        this.tailGlow = AbyssalDepths.id("textures/entity/" + prefix + "_tail_glow.png");
    }

    @Override
    public void updateRenderState(LeviathanEntity entity, AbyssRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        Vec3d head = entity.getLerpedPos(tickDelta);
        List<double[]> segs = entity.segments(head);
        while (state.segments.size() < segs.size()) state.segments.add(new AbyssRenderState.Segment());
        while (state.segments.size() > segs.size()) state.segments.remove(state.segments.size() - 1);
        for (int i = 0; i < segs.size(); i++) {
            double[] d = segs.get(i);
            AbyssRenderState.Segment g = state.segments.get(i);
            g.dx = d[0] - head.x;
            g.dy = d[1] - head.y;
            g.dz = d[2] - head.z;
            g.segYaw = (float) d[3];
            g.segPitch = (float) d[4];
            g.tail = i == segs.size() - 1;
            g.age = state.age + i * 3.0F;
            g.swim = state.swim;
            g.dormant = state.dormant;
            g.light = state.light;
            g.hurt = state.hurt;
            g.deathTime = state.deathTime;
            g.outlineColor = state.outlineColor;
            g.invisible = state.invisible;
            g.height = state.height;
            g.width = state.width;
            g.texture = g.tail ? this.tailTex : this.segTex;
            g.glow = g.tail ? this.tailGlow : this.segGlow;
        }
    }

    @Override
    public void render(AbyssRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
        super.render(state, matrices, queue, camera);
        if (state.invisible) return;
        int overlay = LivingEntityRenderer.getOverlay(state, 0.0F);
        float h = state.height * 0.5F;
        for (AbyssRenderState.Segment g : state.segments) {
            AbyssModel model = g.tail ? this.tailModel : this.segmentModel;
            matrices.push();
            matrices.translate(g.dx, g.dy, g.dz);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F - g.segYaw));
            matrices.translate(0.0F, h, 0.0F);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-g.segPitch));
            matrices.translate(0.0F, -h, 0.0F);
            matrices.scale(-1.0F, -1.0F, 1.0F);
            matrices.scale(this.segScale, this.segScale, this.segScale);
            matrices.translate(0.0F, -1.501F, 0.0F);
            queue.submitModel(model, g, matrices, model.getLayer(g.texture), state.light, overlay, -1, null, state.outlineColor, null);
            queue.getBatchingQueue(1).submitModel(model, g, matrices, RenderLayers.eyes(g.glow), state.light, OverlayTexture.DEFAULT_UV, -1, null, state.outlineColor, null);
            matrices.pop();
        }
    }
}
