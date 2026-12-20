package dev.abyssaldepths.world;

import dev.abyssaldepths.DeepWorld;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.structure.Structure;

/**
 * Underground structures (strongholds, trial chambers) were made for vanilla
 * oceans, which are at most ~40 blocks deep. Here the sea floor can be at
 * -440, so a structure at its usual depth would stick out into open water.
 * This moves the whole structure down until it is inside the rock under the
 * lowest ground or sea floor over its footprint.
 */
public final class SeaFloorSink {
    private SeaFloorSink() {}

    public static void apply(StructurePiecesCollector collector, Structure.Context context, int rockAbove) {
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
        int roof = lowest - rockAbove;
        if (box.getMaxY() <= roof) return;
        int down = roof - box.getMaxY();
        int limit = world.getBottomY() + 12 - box.getMinY();
        collector.shift(Math.max(down, limit));
    }
}
