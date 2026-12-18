package dev.abyssaldepths.client.render;

import dev.abyssaldepths.AbyssalDepths;
import dev.abyssaldepths.client.model.AbyssModel;
import dev.abyssaldepths.entity.AbyssCreature;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.jetbrains.annotations.Nullable;

/** One renderer for every creature: picks the texture variant, scales and tilts with the swim. */
public class AbyssRenderer<T extends AbyssCreature> extends MobEntityRenderer<T, AbyssRenderState, AbyssModel> {
    private final Identifier[] textures;
    @Nullable private final Identifier[] glows;
    private final float scale;
    private final boolean tilt;

    public AbyssRenderer(EntityRendererFactory.Context ctx, AbyssModel model, float scale, float shadow, boolean tilt, boolean glow, String... textureNames) {
        super(ctx, model, shadow);
        this.scale = scale;
        this.tilt = tilt;
        this.textures = new Identifier[textureNames.length];
        this.glows = glow ? new Identifier[textureNames.length] : null;
        for (int i = 0; i < textureNames.length; i++) {
            this.textures[i] = AbyssalDepths.id("textures/entity/" + textureNames[i] + ".png");
            if (this.glows != null) this.glows[i] = AbyssalDepths.id("textures/entity/" + textureNames[i] + "_glow.png");
        }
        if (glow) this.addFeature(new GlowFeature(this));
    }

    @Override
    public AbyssRenderState createRenderState() {
        return new AbyssRenderState();
    }

    @Override
    public Identifier getTexture(AbyssRenderState state) {
        return state.texture;
    }

    @Override
    public void updateRenderState(T entity, AbyssRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        int v = MathHelper.clamp(entity.getVariant(), 0, this.textures.length - 1);
        state.variant = v;
        state.texture = this.textures[v];
        state.glow = this.glows == null ? null : this.glows[v];
        state.swim = entity.getSwimAmount(tickDelta);
        state.bite = entity.getBiteProgress(tickDelta);
        state.special = entity.getSpecialAmount(tickDelta);
        state.dormant = entity.getSleepAmount(tickDelta);
        state.swimPitch = entity.getLerpedPitch(tickDelta);
    }

    @Override
    protected void setupTransforms(AbyssRenderState state, MatrixStack matrices, float bodyYaw, float baseHeight) {
        super.setupTransforms(state, matrices, bodyYaw, baseHeight);
        if (this.tilt && state.deathTime <= 0.0F) {
            float h = state.height * 0.5F;
            matrices.translate(0.0F, h, 0.0F);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-state.swimPitch));
            matrices.translate(0.0F, -h, 0.0F);
        }
    }

    @Override
    protected void scale(AbyssRenderState state, MatrixStack matrices) {
        matrices.scale(this.scale, this.scale, this.scale);
    }

    @Override
    protected Box getBoundingBox(T entity) {
        return entity.getBoundingBox().expand(entity.visualRadius());
    }
}
