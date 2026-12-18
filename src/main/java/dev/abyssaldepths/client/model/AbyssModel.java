package dev.abyssaldepths.client.model;

import dev.abyssaldepths.client.render.AbyssRenderState;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.util.Identifier;

import java.util.function.Function;

/** Base for the generated creature models: reset to the rest pose, then animate. */
public abstract class AbyssModel extends EntityModel<AbyssRenderState> {
    protected AbyssModel(ModelPart root, Function<Identifier, RenderLayer> layerFactory) {
        super(root, layerFactory);
    }

    @Override
    public void setAngles(AbyssRenderState state) {
        super.setAngles(state);
        this.animate(state);
    }

    protected abstract void animate(AbyssRenderState state);
}
