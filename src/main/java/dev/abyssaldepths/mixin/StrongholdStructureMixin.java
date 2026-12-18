package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.structure.StrongholdStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep strongholds (and the End portal) in the vanilla depth range instead of anywhere down to -512. */
@Mixin(StrongholdStructure.class)
public abstract class StrongholdStructureMixin {
    @Redirect(method = "addPieces", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/chunk/ChunkGenerator;getMinimumY()I"))
    private static int abyssaldepths$vanillaDepth(ChunkGenerator generator) {
        return Math.max(generator.getMinimumY(), DeepWorld.OLD_BOTTOM);
    }
}
