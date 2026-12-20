package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import dev.abyssaldepths.world.SeaFloorSink;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.JigsawStructure;
import net.minecraft.world.gen.structure.Structure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Structures placed at a fixed height instead of on the ground (trial chambers,
 * ancient cities) would stick out into the now very deep oceans. Once such a
 * structure is laid out, move it down into the rock if any part of it would
 * be above the sea floor. Structures that sit on the ground or sea floor
 * (villages, the mod's own ruins) are not affected.
 */
@Mixin(JigsawStructure.class)
public abstract class JigsawStructureMixin {
    @Shadow
    @Final
    private Optional<Heightmap.Type> projectStartToHeightmap;

    @Inject(method = "getStructurePosition", at = @At("RETURN"), cancellable = true)
    private void abyssaldepths$underTheSeaFloor(Structure.Context context, CallbackInfoReturnable<Optional<Structure.StructurePosition>> cir) {
        if (this.projectStartToHeightmap.isPresent()) return;
        if (!DeepWorld.isDeep(context.world().getBottomY())) return;
        Optional<Structure.StructurePosition> result = cir.getReturnValue();
        if (result == null || result.isEmpty()) return;
        Structure.StructurePosition position = result.get();
        Optional<Consumer<StructurePiecesCollector>> pieces = position.generator().left();
        if (pieces.isEmpty()) return;
        Consumer<StructurePiecesCollector> layOut = pieces.get();
        Consumer<StructurePiecesCollector> layOutThenSink = collector -> {
            layOut.accept(collector);
            SeaFloorSink.apply(collector, context, 6);
        };
        cir.setReturnValue(Optional.of(new Structure.StructurePosition(position.position(), layOutThenSink)));
    }
}
