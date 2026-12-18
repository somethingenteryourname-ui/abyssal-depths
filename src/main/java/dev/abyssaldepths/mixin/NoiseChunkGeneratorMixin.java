package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import net.minecraft.block.Blocks;
import net.minecraft.world.gen.chunk.AquiferSampler;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla fills every open space below y -54 with lava (the "lava sea" just
 * above bedrock). With the world going down to -512 that would turn the deep
 * oceans into lava, so in the deep overworld the lava sea sits just above the
 * new bedrock instead (bottom + 10, the same rule vanilla uses).
 */
@Mixin(NoiseChunkGenerator.class)
public abstract class NoiseChunkGeneratorMixin {
    @Inject(method = "createFluidLevelSampler", at = @At("RETURN"), cancellable = true)
    private static void abyssaldepths$deepLavaSea(ChunkGeneratorSettings settings, CallbackInfoReturnable<AquiferSampler.FluidLevelSampler> cir) {
        int bottom = settings.generationShapeConfig().minimumY();
        if (!DeepWorld.isDeep(bottom)) {
            return;
        }
        int lavaLevel = bottom + 10;
        int seaLevel = settings.seaLevel();
        AquiferSampler.FluidLevel lava = new AquiferSampler.FluidLevel(lavaLevel, Blocks.LAVA.getDefaultState());
        AquiferSampler.FluidLevel sea = new AquiferSampler.FluidLevel(seaLevel, settings.defaultFluid());
        int cut = Math.min(lavaLevel, seaLevel);
        cir.setReturnValue((x, y, z) -> y < cut ? lava : sea);
    }
}
