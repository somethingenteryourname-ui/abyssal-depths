package dev.abyssaldepths.world;

import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.ModEntities;
import dev.abyssaldepths.entity.giant.KrakenEntity;
import dev.abyssaldepths.entity.giant.LeviathanEntity;
import dev.abyssaldepths.entity.giant.MegalodonEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;

import java.util.List;

/**
 * Keeps the sea alive around each player: sea life by depth zone, and every
 * now and then a giant in the deep. Vanilla mob caps are left alone; this
 * spawner keeps its own (per player) limits.
 *
 * Sunlight zone (y 30+): manta rays.
 * Twilight zone (-60..30): lanternfish, jellyfish, sharks.
 * Midnight zone (-250..-60): anglerfish, gulper eels, vampire squid, jellyfish, lanternfish, sharks.
 * Abyssal zone (-400..-250): dumbo octopus, giant isopods, snailfish, anglerfish, gulper eels.
 * Hadal zone (below -400): snailfish, isopods, dumbo octopus.
 * Giants: megalodon (open ocean below sea level), kraken (below -150), leviathan (below -330).
 */
public final class DeepSpawner {
    private DeepSpawner() {}

    private static final int SMALL_CAP = 22;
    private static final int MEDIUM_CAP = 9;

    private record Pick(EntityType<? extends AbyssCreature> type, int weight, int minGroup, int maxGroup) {}

    public static void init() {
        ServerTickEvents.END_WORLD_TICK.register(DeepSpawner::tick);
    }

    private static void tick(ServerWorld world) {
        if (world.getRegistryKey() != World.OVERWORLD) return;
        long t = world.getTime();
        if (t % 20 != 7) return;
        if (!world.getGameRules().getValue(net.minecraft.world.rule.GameRules.DO_MOB_SPAWNING)) return;
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (player.isSpectator()) continue;
            Random r = world.random;
            spawnLife(world, player, r, t);
            if (t % 1200 == 7 + (player.getId() % 3) * 20) spawnGiant(world, player, r);
        }
    }

    private static void spawnLife(ServerWorld world, ServerPlayerEntity player, Random r, long t) {
        List<AbyssCreature> near = world.getEntitiesByClass(AbyssCreature.class, player.getBoundingBox().expand(96.0), e -> e.isAlive());
        int small = 0, medium = 0;
        for (AbyssCreature c : near) {
            if (c.getWidth() < 0.8F) small++; else if (c.getWidth() < 3.0F) medium++;
        }
        boolean wantSmall = small < SMALL_CAP;
        boolean wantMedium = medium < MEDIUM_CAP && t % 40 == 7;
        if (!wantSmall && !wantMedium) return;
        BlockPos pos = randomWaterSpot(world, player, r, 20, 64);
        if (pos == null) return;
        List<Pick> table = zoneTable(world, pos, wantSmall, wantMedium);
        if (table.isEmpty()) return;
        Pick pick = choose(table, r);
        int n = pick.minGroup + r.nextInt(pick.maxGroup - pick.minGroup + 1);
        for (int i = 0; i < n; i++) {
            BlockPos p = pos.add(r.nextInt(5) - 2, r.nextInt(3) - 1, r.nextInt(5) - 2);
            spawn(world, pick.type, p, r);
        }
    }

    private static List<Pick> zoneTable(ServerWorld world, BlockPos pos, boolean small, boolean medium) {
        int y = pos.getY();
        boolean ocean = world.getBiome(pos).isIn(BiomeTags.IS_OCEAN);
        java.util.ArrayList<Pick> out = new java.util.ArrayList<>();
        if (!ocean && y > 0) return out;
        if (y >= 30) {
            if (medium && ocean) out.add(new Pick(ModEntities.MANTA_RAY, 4, 1, 2));
        } else if (y >= -60) {
            if (small) {
                out.add(new Pick(ModEntities.LANTERNFISH, 10, 5, 9));
                out.add(new Pick(ModEntities.JELLYFISH, 6, 2, 4));
            }
            if (medium) {
                out.add(new Pick(ModEntities.ABYSSAL_SHARK, 3, 1, 1));
                if (ocean) out.add(new Pick(ModEntities.MANTA_RAY, 2, 1, 1));
            }
        } else if (y >= -250) {
            if (small) {
                out.add(new Pick(ModEntities.LANTERNFISH, 8, 5, 9));
                out.add(new Pick(ModEntities.JELLYFISH, 6, 2, 4));
            }
            if (medium) {
                out.add(new Pick(ModEntities.ANGLERFISH, 6, 1, 2));
                out.add(new Pick(ModEntities.GULPER_EEL, 4, 1, 2));
                out.add(new Pick(ModEntities.VAMPIRE_SQUID, 4, 1, 2));
                out.add(new Pick(ModEntities.ABYSSAL_SHARK, 3, 1, 2));
            }
        } else if (y >= -400) {
            if (small) {
                out.add(new Pick(ModEntities.SNAILFISH, 5, 3, 6));
                out.add(new Pick(ModEntities.LANTERNFISH, 3, 4, 8));
            }
            if (medium) {
                out.add(new Pick(ModEntities.DUMBO_OCTOPUS, 6, 1, 2));
                out.add(new Pick(ModEntities.GIANT_ISOPOD, 5, 1, 3));
                out.add(new Pick(ModEntities.ANGLERFISH, 4, 1, 2));
                out.add(new Pick(ModEntities.GULPER_EEL, 3, 1, 1));
                out.add(new Pick(ModEntities.ABYSSAL_SHARK, 2, 1, 1));
            }
        } else {
            if (small) out.add(new Pick(ModEntities.SNAILFISH, 8, 3, 7));
            if (medium) {
                out.add(new Pick(ModEntities.GIANT_ISOPOD, 6, 1, 3));
                out.add(new Pick(ModEntities.DUMBO_OCTOPUS, 4, 1, 2));
            }
        }
        return out;
    }

    private static void spawnGiant(ServerWorld world, ServerPlayerEntity player, Random r) {
        if (world.getDifficulty() == Difficulty.PEACEFUL) return;
        if (!player.isSubmergedInWater() || player.getY() > 40) return;
        if (r.nextFloat() > 0.16F) return;
        boolean any = !world.getEntitiesByClass(AbyssCreature.class, player.getBoundingBox().expand(160.0),
                e -> e instanceof MegalodonEntity || e instanceof KrakenEntity || e instanceof LeviathanEntity).isEmpty();
        if (any) return;
        BlockPos pos = randomWaterSpot(world, player, r, 48, 90);
        if (pos == null) return;
        if (!roomy(world, pos, 4)) return;
        int y = pos.getY();
        EntityType<? extends AbyssCreature> type;
        if (y < -330 && r.nextFloat() < 0.6F) type = ModEntities.LEVIATHAN;
        else if (y < -150 && r.nextFloat() < 0.55F) type = ModEntities.KRAKEN;
        else if (world.getBiome(pos).isIn(BiomeTags.IS_OCEAN)) type = ModEntities.MEGALODON;
        else return;
        spawn(world, type, pos, r);
    }

    private static boolean roomy(ServerWorld world, BlockPos c, int r) {
        for (int dx = -r; dx <= r; dx += r) for (int dy = -r; dy <= r; dy += r) for (int dz = -r; dz <= r; dz += r) {
            if (!world.getFluidState(c.add(dx, dy, dz)).isIn(FluidTags.WATER)) return false;
        }
        return true;
    }

    private static BlockPos randomWaterSpot(ServerWorld world, ServerPlayerEntity player, Random r, double minDist, double maxDist) {
        Vec3d p = player.getEntityPos();
        for (int i = 0; i < 4; i++) {
            double yaw = r.nextDouble() * Math.PI * 2;
            double pitch = (r.nextDouble() - 0.5) * 1.2;
            double d = minDist + r.nextDouble() * (maxDist - minDist);
            double x = p.x + Math.cos(yaw) * Math.cos(pitch) * d;
            double y = p.y + Math.sin(pitch) * d;
            double z = p.z + Math.sin(yaw) * Math.cos(pitch) * d;
            BlockPos bp = BlockPos.ofFloored(x, MathHelper.clamp(y, world.getBottomY() + 4, world.getSeaLevel() - 2), z);
            if (!world.isChunkLoaded(bp.getX() >> 4, bp.getZ() >> 4)) continue;
            if (!world.getFluidState(bp).isIn(FluidTags.WATER) || !world.getFluidState(bp.up()).isIn(FluidTags.WATER)) continue;
            if (!world.getBlockState(bp).getCollisionShape(world, bp).isEmpty()) continue;
            return bp;
        }
        return null;
    }

    private static Pick choose(List<Pick> table, Random r) {
        int total = 0;
        for (Pick p : table) total += p.weight;
        int k = r.nextInt(total);
        for (Pick p : table) {
            k -= p.weight;
            if (k < 0) return p;
        }
        return table.get(0);
    }

    private static void spawn(ServerWorld world, EntityType<? extends AbyssCreature> type, BlockPos pos, Random r) {
        if (!world.getFluidState(pos).isIn(FluidTags.WATER)) return;
        AbyssCreature c = type.create(world, SpawnReason.NATURAL);
        if (c == null) return;
        c.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, r.nextFloat() * 360.0F, 0.0F);
        if (!world.isSpaceEmpty(c)) return;
        c.initialize(world, world.getLocalDifficulty(pos), SpawnReason.NATURAL, null);
        world.spawnEntity(c);
    }
}
