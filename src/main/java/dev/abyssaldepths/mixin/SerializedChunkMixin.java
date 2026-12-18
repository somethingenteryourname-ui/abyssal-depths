package dev.abyssaldepths.mixin;

import dev.abyssaldepths.world.RetroFill;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.SerializedChunk;
import net.minecraft.world.poi.PointOfInterestStorage;
import net.minecraft.world.storage.StorageKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chunks saved before the mod was added only go down to -64. When one loads,
 * give it a solid deepslate foundation down to the new bedrock (with a few ores)
 * so explored areas never have a hole under them. Places you have not been to
 * yet generate with the full deep world.
 */
@Mixin(SerializedChunk.class)
public abstract class SerializedChunkMixin {
    @Inject(method = "convert", at = @At("RETURN"))
    private void abyssaldepths$foundation(ServerWorld world, PointOfInterestStorage poiStorage, StorageKey key, ChunkPos expectedPos,
                                          CallbackInfoReturnable<ProtoChunk> cir) {
        RetroFill.afterLoad(world, cir.getReturnValue());
    }
}
