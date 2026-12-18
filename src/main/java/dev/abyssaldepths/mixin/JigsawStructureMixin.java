package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.structure.JigsawStructure;
import net.minecraft.world.gen.structure.Structure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Structures placed at a fixed height (trial chambers, ancient cities) would
 * otherwise end up floating in the middle of the now very deep oceans. Skip a
 * start that lands in open water; structures that sit on the ground or sea
 * floor (villages, the mod's own ruins) are not affected.
 */
@Mixin(JigsawStructure.class)
public abstract class JigsawStructureMixin {
    @Shadow
    @Final
    private Optional<Heightmap.Type> projectStartToHeightmap;

    @Inject(method = "getStructurePosition", at = @At("RETURN"), cancellable = true)
    private void abyssaldepths$notInOpenWater(Structure.Context context, CallbackInfoReturnable<Optional<Structure.StructurePosition>> cir) {
        if (this.projectStartToHeightmap.isPresent()) return;
        if (!DeepWorld.isDeep(context.world().getBottomY())) return;
        Optional<Structure.StructurePosition> result = cir.getReturnValue();
        if (result == null || result.isEmpty()) return;
        BlockPos p = result.get().position();
        VerticalBlockSample column = context.chunkGenerator().getColumnSample(p.getX(), p.getZ(), context.world(), context.noiseConfig());
        if (column.getState(p.getY()).getFluidState().isIn(FluidTags.WATER)
                || column.getState(p.getY() + 16).getFluidState().isIn(FluidTags.WATER)) {
            cir.setReturnValue(Optional.empty());
        }
    }
}
