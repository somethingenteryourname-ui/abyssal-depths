package dev.abyssaldepths.mixin;

import net.minecraft.util.collection.PaletteStorage;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumSet;

/**
 * Chunks saved before the world got deeper store their height maps for the old
 * height. Vanilla already rebuilds them when they don't fit, but logs a warning
 * four times per chunk; this does the same rebuild without flooding the log.
 */
@Mixin(Heightmap.class)
public abstract class HeightmapMixin {
    @Shadow @Final private PaletteStorage storage;

    @Inject(method = "setTo", at = @At("HEAD"), cancellable = true)
    private void abyssaldepths$rebuildQuietly(Chunk chunk, Heightmap.Type type, long[] values, CallbackInfo ci) {
        if (values.length != this.storage.getData().length) {
            Heightmap.populateHeightmaps(chunk, EnumSet.of(type));
            ci.cancel();
        }
    }
}
