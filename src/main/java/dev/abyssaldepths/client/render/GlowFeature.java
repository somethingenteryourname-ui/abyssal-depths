package dev.abyssaldepths.client.render;

import dev.abyssaldepths.client.model.AbyssModel;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.util.math.MatrixStack;

/** Bioluminescence: the _glow texture drawn full-bright, like spider eyes. */
public class GlowFeature extends FeatureRenderer<AbyssRenderState, AbyssModel> {
    public GlowFeature(FeatureRendererContext<AbyssRenderState, AbyssModel> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, AbyssRenderState state, float limbAngle, float limbDistance) {
        if (state.glow == null || state.invisible) return;
        queue.getBatchingQueue(1).submitModel(this.getContextModel(), state, matrices, RenderLayers.eyes(state.glow), light,
                OverlayTexture.DEFAULT_UV, -1, null, state.outlineColor, null);
    }
}
