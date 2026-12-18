package dev.abyssaldepths.world;

import dev.abyssaldepths.AbyssalDepths;
import dev.abyssaldepths.DeepWorld;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSupplier;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.ReadableContainer;
import net.minecraft.world.chunk.WrapperProtoChunk;

/**
 * Gives chunks that were generated before the mod (bottom at -64) a solid
 * foundation down to the new bedrock at -512, so there is never a hole under
 * an explored area and you can dig down from your old base. The old bedrock
 * floor is turned into rock. Only runs once per chunk: after the fill the chunk
 * has blocks in its bottom section, and is saved that way.
 *
 * Runs while the chunk is read from disk (on the server thread), so it is kept
 * cheap: every solid layer is a copy of one prepared deepslate section instead
 * of 4096 single block changes.
 */
public final class RetroFill {
    private RetroFill() {}

    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.getDefaultState();
    private static final BlockState TUFF = Blocks.TUFF.getDefaultState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.getDefaultState();
    private static final BlockState[] ORES = {
            Blocks.DEEPSLATE_IRON_ORE.getDefaultState(), Blocks.DEEPSLATE_IRON_ORE.getDefaultState(),
            Blocks.DEEPSLATE_REDSTONE_ORE.getDefaultState(), Blocks.DEEPSLATE_REDSTONE_ORE.getDefaultState(),
            Blocks.DEEPSLATE_GOLD_ORE.getDefaultState(), Blocks.DEEPSLATE_LAPIS_ORE.getDefaultState(),
            Blocks.DEEPSLATE_DIAMOND_ORE.getDefaultState(), Blocks.DEEPSLATE_COPPER_ORE.getDefaultState(),
            Blocks.TUFF.getDefaultState(), Blocks.TUFF.getDefaultState(), Blocks.SMOOTH_BASALT.getDefaultState()};

    private static ChunkSection solidTemplate;
    private static int filled;

    public static int count() {
        return filled;
    }

    public static void resetCount() {
        filled = 0;
    }

    public static void afterLoad(ServerWorld world, ProtoChunk proto) {
        if (proto == null || !DeepWorld.isDeep(world.getBottomY())) return;
        if (world.getRegistryKey() != net.minecraft.world.World.OVERWORLD) return;
        if (!proto.getStatus().isAtLeast(ChunkStatus.NOISE)) return;
        Chunk chunk = proto instanceof WrapperProtoChunk w ? w.getWrappedChunk() : proto;
        int oldIndex = chunk.sectionCoordToIndex(DeepWorld.OLD_BOTTOM >> 4);
        if (oldIndex <= 0) return;
        ChunkSection[] sections = chunk.getSectionArray();
        if (oldIndex >= sections.length || sections[oldIndex].isEmpty()) return;
        for (int i = 0; i < oldIndex; i++) {
            if (!sections[i].isEmpty()) return;     // already deep (generated with the mod)
        }
        fill(chunk, sections, oldIndex);
        proto.setLightOn(false);                    // relight it with the new rock under it
        chunk.setLightOn(false);
        chunk.markNeedsSaving();
        filled++;
        if (filled == 1) {
            AbyssalDepths.LOGGER.info("Abyssal Depths: giving chunks from before the mod a deep foundation (first one: {}). This happens once per old chunk.", chunk.getPos());
        } else if (filled % 2000 == 0) {
            AbyssalDepths.LOGGER.info("Abyssal Depths: {} old chunks have their deep foundation now", filled);
        }
    }

    private static synchronized ChunkSection template(ChunkSection empty) {
        if (solidTemplate == null) {
            ChunkSection t = empty.copy();
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        t.setBlockState(x, y, z, DEEPSLATE, false);
                    }
                }
            }
            solidTemplate = t;
        }
        return solidTemplate;
    }

    private static void fill(Chunk chunk, ChunkSection[] sections, int oldIndex) {
        ChunkPos cp = chunk.getPos();
        Random random = Random.create(cp.toLong() * 341873128712L + 132897987541L);
        ChunkSection solid = template(sections[0]);

        // the new layers continue the biome the old bottom had (instead of plains)
        ReadableContainer<RegistryEntry<Biome>> oldBiomes = sections[oldIndex].getBiomeContainer();
        BiomeSupplier below = (qx, qy, qz, noise) -> oldBiomes.get(qx & 3, 0, qz & 3);
        int quartX = cp.x << 2, quartZ = cp.z << 2;
        int bottomSection = chunk.getBottomSectionCoord();

        for (int i = 0; i < oldIndex; i++) {
            ChunkSection s = solid.copy();
            s.populateBiomes(below, null, quartX, (bottomSection + i) << 2, quartZ);
            sections[i] = s;
        }
        // bedrock floor at the new bottom, same pattern as vanilla's
        ChunkSection floor = sections[0];
        for (int y = 0; y < 5; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (y == 0 || random.nextInt(5) >= y) floor.setBlockState(x, y, z, BEDROCK, false);
                }
            }
        }
        // the old bedrock floor (y -64 .. -60) becomes rock, so you can dig down from old areas
        ChunkSection old = sections[oldIndex];
        for (int y = 0; y < 5; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (old.getBlockState(x, y, z).isOf(Blocks.BEDROCK)) {
                        old.setBlockState(x, y, z, random.nextInt(4) == 0 ? TUFF : DEEPSLATE, false);
                    }
                }
            }
        }
        // a few ore pockets so the foundation is worth mining
        int pockets = 10 + random.nextInt(8);
        int height = oldIndex * 16;
        for (int k = 0; k < pockets; k++) {
            BlockState ore = ORES[random.nextInt(ORES.length)];
            int x = random.nextInt(16), z = random.nextInt(16);
            int y = 6 + random.nextInt(height - 8);
            int size = ore.isOf(Blocks.DEEPSLATE_DIAMOND_ORE) ? 2 + random.nextInt(4) : 3 + random.nextInt(7);
            for (int n = 0; n < size; n++) {
                int si = y >> 4;
                if (si >= 0 && si < oldIndex) sections[si].setBlockState(x & 15, y & 15, z & 15, ore, false);
                x = Math.max(0, Math.min(15, x + random.nextInt(3) - 1));
                y = Math.max(6, Math.min(height - 2, y + random.nextInt(3) - 1));
                z = Math.max(0, Math.min(15, z + random.nextInt(3) - 1));
            }
        }
    }
}
