package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import dev.abyssaldepths.world.SeaFloorSink;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.structure.StrongholdStructure;
import net.minecraft.world.gen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Strongholds (and the End portal) keep their vanilla depth range instead of
 * landing anywhere down to -512. Under a deep ocean that range is open water,
 * so there the whole stronghold moves down into the rock under the sea floor.
 */
@Mixin(StrongholdStructure.class)
public abstract class StrongholdStructureMixin {
    @Redirect(method = "addPieces", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/chunk/ChunkGenerator;getMinimumY()I"))
    private static int abyssaldepths$vanillaDepth(ChunkGenerator generator) {
        return Math.max(generator.getMinimumY(), DeepWorld.OLD_BOTTOM);
    }

    @Inject(method = "addPieces", at = @At("TAIL"))
    private static void abyssaldepths$underTheSeaFloor(StructurePiecesCollector collector, Structure.Context context, CallbackInfo ci) {
        SeaFloorSink.apply(collector, context, 8);
    }
}
