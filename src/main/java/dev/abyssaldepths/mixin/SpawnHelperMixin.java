package dev.abyssaldepths.mixin;

import dev.abyssaldepths.DeepWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;
import net.minecraft.world.SpawnHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla picks a random height between the world bottom and the surface for
 * each spawn attempt, and throws it away if no player is within 128 blocks.
 * With a 832 block tall world most attempts would land far below a player on
 * the surface, so mobs would spawn much less. Aim the attempts at heights
 * within 128 blocks of the nearest player instead, which keeps vanilla rates.
 */
@Mixin(SpawnHelper.class)
public abstract class SpawnHelperMixin {
    @Inject(method = "getRandomPosInChunkSection", at = @At("HEAD"), cancellable = true)
    private static void abyssaldepths$nearPlayerHeight(World world, WorldChunk chunk, CallbackInfoReturnable<BlockPos> cir) {
        if (!DeepWorld.isDeep(world.getBottomY())) return;
        ChunkPos cp = chunk.getPos();
        int x = cp.getStartX() + world.random.nextInt(16);
        int z = cp.getStartZ() + world.random.nextInt(16);
        int top = chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x, z) + 1;
        PlayerEntity player = world.getClosestPlayer(x + 0.5, 64.0, z + 0.5, 160.0, false);
        int lo = world.getBottomY();
        int hi = top;
        if (player != null) {
            lo = Math.max(lo, MathHelper.floor(player.getY()) - 128);
            hi = Math.min(hi, MathHelper.floor(player.getY()) + 128);
        }
        if (hi < lo) {
            hi = top;
            lo = Math.min(lo, top);
        }
        int y = MathHelper.nextBetween(world.random, lo, hi);
        cir.setReturnValue(new BlockPos(x, y, z));
    }
}
