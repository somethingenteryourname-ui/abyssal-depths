package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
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
 * so there the whole stronghold moves down until it is in the rock under the
 * sea floor.
 */
@Mixin(StrongholdStructure.class)
public abstract class StrongholdStructureMixin {
    @Redirect(method = "addPieces", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/chunk/ChunkGenerator;getMinimumY()I"))
    private static int abyssaldepths$vanillaDepth(ChunkGenerator generator) {
        return Math.max(generator.getMinimumY(), DeepWorld.OLD_BOTTOM);
    }

    @Inject(method = "addPieces", at = @At("TAIL"))
    private static void abyssaldepths$underTheSeaFloor(StructurePiecesCollector collector, Structure.Context context, CallbackInfo ci) {
        HeightLimitView world = context.world();
        if (!DeepWorld.isDeep(world.getBottomY()) || collector.isEmpty()) return;
        BlockBox box = collector.getBoundingBox();
        ChunkGenerator generator = context.chunkGenerator();
        int lowest = Integer.MAX_VALUE;
        for (int i = 0; i <= 4; i++) {
            for (int j = 0; j <= 4; j++) {
                int x = box.getMinX() + (box.getBlockCountX() - 1) * i / 4;
                int z = box.getMinZ() + (box.getBlockCountZ() - 1) * j / 4;
                lowest = Math.min(lowest, generator.getHeightInGround(x, z, Heightmap.Type.OCEAN_FLOOR_WG, world, context.noiseConfig()));
            }
        }
        int roof = lowest - 8;   // keep some rock over it
        if (box.getMaxY() <= roof) return;
        int down = roof - box.getMaxY();
        int limit = world.getBottomY() + 12 - box.getMinY();
        collector.shift(Math.max(down, limit));
    }
}
