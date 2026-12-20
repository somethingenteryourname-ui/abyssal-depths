package dev.abyssaldepths.test;

import com.mojang.datafixers.util.Pair;
import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.ModEntities;
import dev.abyssaldepths.entity.boss.AbyssBoss;
import dev.abyssaldepths.entity.giant.LeviathanEntity;
import dev.abyssaldepths.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.noise.DoublePerlinNoiseSampler;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.chunk.BlockColumn;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureKeys;
import net.minecraft.world.rule.GameRules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs in CI: makes a normal seeded world with the mod, measures it (ocean
 * depths, caves, ores, structures, bosses) and takes screenshots. Every line it
 * prints starts with ABYSSTEST; checks print CHECK PASS / CHECK FAIL.
 */
public class AbyssalDepthsClientTest implements FabricClientGameTest {
    private static final String SEED = "abyss";
    private static final List<String> RESULTS = new ArrayList<>();

    /** Deepest surveyed floor (a narrow trench) and an open abyssal plain with water all around. */
    private static volatile BlockPos deepSpot;
    private static volatile BlockPos arena;
    private static volatile BlockPos spawn;
    /** Roomy cave spots found by the cave survey. */
    private static final List<BlockPos> CAVES = new ArrayList<>();
    /** Entities this test spawned; cleanup removes these and wild mobs, never a structure's sleeping boss. */
    private static final Set<Integer> SPAWNED = new HashSet<>();

    // ------------------------------------------------------------------ helpers

    private static void log(String s) {
        System.out.println("ABYSSTEST " + s);
    }

    private static void check(String name, boolean ok, String details) {
        String line = (ok ? "CHECK PASS " : "CHECK FAIL ") + name + " :: " + details;
        RESULTS.add(line);
        log(line);
    }

    private interface Step {
        void run() throws Throwable;
    }

    /** One part of the test; if it breaks, log it and go on with the next part. */
    private static void section(String name, Step step) {
        long t = System.nanoTime();
        log("---- " + name);
        try {
            step.run();
        } catch (Throwable e) {
            log("SECTION ERROR in " + name + ": " + e);
            e.printStackTrace(System.out);
            RESULTS.add("CHECK FAIL section " + name + " threw " + e);
        }
        log("---- " + name + " took " + (System.nanoTime() - t) / 1_000_000_000L + " s");
    }

    private static ServerPlayerEntity player(MinecraftServer server) {
        return server.getPlayerManager().getPlayerList().get(0);
    }

    private static String id(BlockState s) {
        return Registries.BLOCK.getId(s.getBlock()).getPath();
    }

    private static String biome(ServerWorld w, BlockPos pos) {
        return w.getBiome(pos).getKey().map(k -> k.getValue().toString()).orElse("?");
    }

    private static void tp(TestSingleplayerContext sp, double x, double y, double z, float yaw, float pitch) {
        sp.getServer().runOnServer(server -> {
            ServerPlayerEntity p = player(server);
            p.teleport(server.getOverworld(), x, y, z, Set.of(), yaw, pitch, false);
            p.setVelocity(Vec3d.ZERO);
            if (p.isCreative()) {
                p.getAbilities().flying = true;
                p.sendAbilitiesUpdate();
            }
        });
    }

    /** yaw/pitch that look from a to b, in Minecraft's angle convention. */
    private static float[] look(Vec3d a, Vec3d b) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new float[]{yaw, pitch};
    }

    private static Vec3d ahead(Vec3d from, float yaw, double forward, double right, double up) {
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r), fz = Math.cos(r);
        double rx = -Math.cos(r), rz = -Math.sin(r);
        return new Vec3d(from.x + fx * forward + rx * right, from.y + up, from.z + fz * forward + rz * right);
    }

    /** Wait for the client to draw the chunks around the player; far jumps take much longer on CI. */
    private static void settle(ClientGameTestContext ctx, TestSingleplayerContext sp, int ticks, boolean far) {
        ctx.waitTicks(ticks);
        try {
            sp.getClientWorld().waitForChunksRender(far ? 900 : 200);
        } catch (Throwable e) {
            log("chunks still rendering after the wait, going on");
        }
        ctx.waitTicks(5);
    }

    /** The game server can run behind the client; wait until it has really done n ticks. */
    private static void waitServerTicks(ClientGameTestContext ctx, TestSingleplayerContext sp, int n) {
        int start = sp.getServer().computeOnServer(MinecraftServer::getTicks);
        for (int i = 0; i < 300; i++) {
            ctx.waitTicks(20);
            if (sp.getServer().computeOnServer(MinecraftServer::getTicks) - start >= n) return;
        }
    }

    private static void shot(ClientGameTestContext ctx, String name) {
        try {
            ctx.takeScreenshot(name);
        } catch (Throwable e) {
            log("screenshot " + name + " failed: " + e);
        }
    }

    private static void hud(ClientGameTestContext ctx, boolean visible) {
        ctx.runOnClient(mc -> mc.options.hudHidden = !visible);
    }

    private static void nightVision(TestSingleplayerContext sp, boolean on) {
        sp.getServer().runOnServer(server -> {
            ServerPlayerEntity p = player(server);
            if (on) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, StatusEffectInstance.INFINITE, 0, false, false));
            } else {
                p.removeStatusEffect(StatusEffects.NIGHT_VISION);
            }
        });
    }

    private static <T extends AbyssCreature> T spawn(ServerWorld w, EntityType<T> type, Vec3d pos, float yaw, boolean frozen) {
        T e = type.create(w, SpawnReason.COMMAND);
        if (e == null) throw new IllegalStateException("could not create " + type);
        e.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, 0.0F);
        e.setHeadYaw(yaw);
        e.setBodyYaw(yaw);
        e.initialize(w, w.getLocalDifficulty(BlockPos.ofFloored(pos)), SpawnReason.COMMAND, null);
        if (frozen) {
            e.setAiDisabled(true);
            e.setNoGravity(true);
        }
        w.spawnEntity(e);
        SPAWNED.add(e.getId());
        return e;
    }

    private static void clearMobs(TestSingleplayerContext sp, double radius) {
        sp.getServer().runOnServer(server -> {
            ServerPlayerEntity p = player(server);
            ServerWorld w = server.getOverworld();
            Box box = p.getBoundingBox().expand(radius);
            for (Entity e : w.getEntitiesByClass(Entity.class, box, e -> e instanceof AbyssCreature || e instanceof ItemEntity
                    || e instanceof DrownedEntity || e instanceof TridentEntity)) {
                boolean structureBoss = e instanceof AbyssBoss && !SPAWNED.contains(e.getId());
                if (!structureBoss) e.discard();
            }
        });
    }

    private static int floorAt(ServerWorld w, int x, int z) {
        ChunkGenerator gen = w.getChunkManager().getChunkGenerator();
        NoiseConfig nc = w.getChunkManager().getNoiseConfig();
        return gen.getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, w, nc);
    }

    private static boolean solid(ServerWorld w, BlockPos p) {
        BlockState s = w.getBlockState(p);
        return !s.isAir() && s.getFluidState().isEmpty();
    }

    /** Moves a camera spot toward its subject until it is out of the rock. */
    private static Vec3d freeCamera(ServerWorld w, Vec3d cam, Vec3d target) {
        Vec3d c = cam;
        Vec3d step = target.subtract(cam).normalize();
        for (int i = 0; i < 40; i++) {
            BlockPos b = BlockPos.ofFloored(c);
            if (!solid(w, b) && !solid(w, b.up()) && !solid(w, b.down())) return c;
            c = c.add(step);
        }
        return c;
    }

    /** The structure's real outline (the start's own box is padded by 12 blocks for terrain blending). */
    private static BlockBox realBox(StructureStart start) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (StructurePiece p : start.getChildren()) {
            BlockBox b = p.getBoundingBox();
            x0 = Math.min(x0, b.getMinX()); y0 = Math.min(y0, b.getMinY()); z0 = Math.min(z0, b.getMinZ());
            x1 = Math.max(x1, b.getMaxX()); y1 = Math.max(y1, b.getMaxY()); z1 = Math.max(z1, b.getMaxZ());
        }
        return new BlockBox(x0, y0, z0, x1, y1, z1);
    }

    private static void loadChunks(ServerWorld w, BlockBox box) {
        for (int x = box.getMinX() >> 4; x <= box.getMaxX() >> 4; x++) {
            for (int z = box.getMinZ() >> 4; z <= box.getMaxZ() >> 4; z++) {
                w.getChunk(x, z);
            }
        }
    }

    // --------------------------------------------------------------------- test

    @Override
    public void runTest(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
            mc.options.getViewDistance().setValue(5);
            mc.options.getSimulationDistance().setValue(7);
            mc.options.getMaxFps().setValue(15);   // CI renders on the CPU: leave it for world generation
        });
        long t0 = System.nanoTime();
        // if the world is still loading after 55 s, show what every thread is doing
        Thread watch = new Thread(() -> {
            try {
                Thread.sleep(55_000);
            } catch (InterruptedException e) {
                return;
            }
            StringBuilder sb = new StringBuilder("ABYSSTEST THREAD DUMP: world still loading after 55 s\n");
            for (Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
                sb.append("--- ").append(e.getKey().getName()).append(' ').append(e.getKey().getState()).append('\n');
                int n = 0;
                for (StackTraceElement el : e.getValue()) {
                    sb.append("      at ").append(el).append('\n');
                    if (++n >= 30) break;
                }
            }
            System.out.println(sb);
        }, "abyss-load-watch");
        watch.setDaemon(true);
        watch.start();
        try (TestSingleplayerContext sp = ctx.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(creator -> creator.setSeed(SEED))
                .create()) {
            watch.interrupt();
            log("world created and loaded in " + (System.nanoTime() - t0) / 1_000_000_000L + " s");
            ctx.runOnClient(mc -> mc.options.getMaxFps().setValue(60));
            sp.getServer().runOnServer(server -> {
                GameRules rules = server.getOverworld().getGameRules();
                rules.setValue(GameRules.ADVANCE_TIME, false, server);
                rules.setValue(GameRules.ADVANCE_WEATHER, false, server);
                rules.setValue(GameRules.DO_IMMEDIATE_RESPAWN, true, server);
            });
            sp.getServer().runCommand("time set noon");
            sp.getServer().runCommand("weather clear");
            sp.getServer().runCommand("gamemode creative @a");
            settle(ctx, sp, 20, false);

            section("world and spawn column", () -> spawnColumn(ctx, sp));
            section("cave survey", () -> caveSurvey(ctx, sp));
            section("deep ocean survey and dive", () -> deepOcean(ctx, sp));
            section("natural deep sea spawning", () -> naturalSpawns(ctx, sp));
            section("creature line-up", () -> lineup(ctx, sp));
            section("giants", () -> giants(ctx, sp));
            section("bosses awake", () -> bossPortraits(ctx, sp));
            section("boss fights", () -> fights(ctx, sp));
            section("sleeping boss wakes up and resets", () -> dormancy(ctx, sp));
            section("structures", () -> structures(ctx, sp));
            section("vanilla structures", () -> vanillaStructures(ctx, sp));
            section("deep caves", () -> caves(ctx, sp));
            section("items", () -> items(ctx, sp));

            log("==== SUMMARY (" + RESULTS.size() + " checks)");
            int fails = 0;
            for (String r : RESULTS) {
                log(r);
                if (r.startsWith("CHECK FAIL")) fails++;
            }
            log("==== " + (RESULTS.size() - fails) + " passed, " + fails + " failed");
        }
    }

    // ------------------------------------------------------------- the sections

    private static void spawnColumn(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ServerPlayerEntity p = player(server);
            spawn = p.getBlockPos();
            log("world bottom=" + w.getBottomY() + " top=" + w.getTopYInclusive() + " height=" + w.getHeight() + " sea=" + w.getSeaLevel());
            check("world bottom is -512", w.getBottomY() == -512, "bottom=" + w.getBottomY());
            log("spawn at " + spawn + " biome=" + biome(w, spawn));

            StringBuilder col = new StringBuilder();
            for (int y : new int[]{-512, -511, -509, -507, -505, -503, -500, -480, -440, -400, -350, -300, -250, -200, -150, -100, -64, -60, -30, 0, 30}) {
                col.append(y).append('=').append(id(w.getBlockState(new BlockPos(spawn.getX(), y, spawn.getZ())))).append(' ');
            }
            log("spawn column " + col);

            // what the ground under spawn is made of, by depth (5x5 chunks)
            int[] edges = {-512, -480, -400, -320, -240, -160, -100, -64, 0, 64};
            int bands = edges.length - 1;
            long[] total = new long[bands], air = new long[bands], lava = new long[bands], ores = new long[bands],
                    diamond = new long[bands], bedrock = new long[bands];
            ChunkPos c0 = new ChunkPos(spawn);
            BlockPos.Mutable m = new BlockPos.Mutable();
            for (int cx = c0.x - 2; cx <= c0.x + 2; cx++) {
                for (int cz = c0.z - 2; cz <= c0.z + 2; cz++) {
                    WorldChunk chunk = w.getChunk(cx, cz);
                    for (int b = 0; b < bands; b++) {
                        for (int y = edges[b]; y < edges[b + 1]; y++) {
                            for (int x = 0; x < 16; x++) {
                                for (int z = 0; z < 16; z++) {
                                    BlockState s = chunk.getBlockState(m.set(cx * 16 + x, y, cz * 16 + z));
                                    total[b]++;
                                    if (s.isAir()) air[b]++;
                                    else if (s.getFluidState().isIn(FluidTags.LAVA)) lava[b]++;
                                    else {
                                        String id = id(s);
                                        if (id.endsWith("_ore")) ores[b]++;
                                        if (id.contains("diamond_ore")) diamond[b]++;
                                        if (id.equals("bedrock")) bedrock[b]++;
                                    }
                                }
                            }
                        }
                    }
                }
            }
            for (int b = 0; b < bands; b++) {
                log(String.format("spawn band y %d..%d: air %.1f%% lava %.2f%% ores per 1000 %.2f diamonds %d bedrock %d",
                        edges[b], edges[b + 1], 100.0 * air[b] / total[b], 100.0 * lava[b] / total[b],
                        1000.0 * ores[b] / total[b], diamond[b], bedrock[b]));
            }
            check("bedrock only at the new bottom", bedrock[0] > 0 && bedrock[7] == 0, "bottom band " + bedrock[0] + ", -64..0 band " + bedrock[7]);
            long deepOres = 0;
            for (int b = 1; b <= 6; b++) deepOres += ores[b];
            check("ores below -64", deepOres > 200, deepOres + " ore blocks between -480 and -64 in 5x5 chunks");
            check("lava sea near the bottom", lava[0] > 0, lava[0] + " lava blocks in y -512..-480");
        });
        hud(ctx, false);
        tp(sp, spawn.getX() + 0.5, spawn.getY() + 30, spawn.getZ() + 0.5, 30, 25);
        settle(ctx, sp, 40, false);
        shot(ctx, "00_spawn_overview");
    }

    /**
     * How much of the underground is cave, by depth, over a wide area (caves
     * this big need a wide sample). Reads the generator's own noise columns,
     * so it measures the terrain shape, before carvers and features.
     */
    private static void caveSurvey(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ChunkGenerator gen = w.getChunkManager().getChunkGenerator();
            NoiseConfig nc = w.getChunkManager().getNoiseConfig();
            int[] edges = {-504, -440, -360, -280, -200, -120, -64, 0};
            int bands = edges.length - 1;
            long[] cave = new long[bands], all = new long[bands], wet = new long[bands];
            List<long[]> candidates = new ArrayList<>();
            long t = System.nanoTime();
            int columns = 0;
            for (int gx = -16; gx < 16; gx++) {
                for (int gz = -16; gz < 16; gz++) {
                    int x = spawn.getX() + gx * 28, z = spawn.getZ() + gz * 28;
                    int surface = floorAt(w, x, z);
                    BlockColumn col = gen.getColumnSample(x, z, w, nc);
                    columns++;
                    int run = 0;
                    for (int y = edges[0]; y < Math.min(edges[bands], surface - 10); y++) {
                        int b = 0;
                        while (b < bands - 1 && y >= edges[b + 1]) b++;
                        BlockState s = col.getState(y);
                        all[b]++;
                        boolean open = s.isAir() || !s.getFluidState().isEmpty();
                        if (open) {
                            cave[b]++;
                            if (!s.isAir()) wet[b]++;
                            run++;
                            if (run == 14 && y > -440 && y < -110 && s.isAir()) candidates.add(new long[]{x, y - 7, z});
                        } else {
                            run = 0;
                        }
                    }
                }
            }
            log("cave survey: " + columns + " noise columns over 900x900 blocks in " + (System.nanoTime() - t) / 1_000_000L + " ms");
            for (int b = 0; b < bands; b++) {
                double f = all[b] == 0 ? 0 : 100.0 * cave[b] / all[b];
                log(String.format("cave band y %d..%d: %.1f%% open (%.1f%% of it water/lava)", edges[b], edges[b + 1], f,
                        cave[b] == 0 ? 0 : 100.0 * wet[b] / cave[b]));
            }
            long deepCave = 0, deepAll = 0;
            for (int b = 1; b <= 4; b++) {
                deepCave += cave[b];
                deepAll += all[b];
            }
            check("lots of cave space deep down", deepAll > 0 && deepCave * 100 >= deepAll * 6,
                    String.format("%.1f%% open between -440 and -120", deepAll == 0 ? 0 : 100.0 * deepCave / deepAll));

            // the giant caverns on their own: bias + noise below zero
            DoublePerlinNoiseSampler caverns = nc.getOrCreateSampler(RegistryKey.of(RegistryKeys.NOISE_PARAMETERS, Identifier.of("abyssaldepths", "abyss_caverns")));
            long in = 0, n = 0;
            for (int gx = 0; gx < 60; gx++) {
                for (int gz = 0; gz < 60; gz++) {
                    for (int y = -410; y <= -220; y += 10) {
                        double x = spawn.getX() + gx * 40, z = spawn.getZ() + gz * 40;
                        double bias = Math.max(MathHelper.clampedMap(y, -210, -96, 0.22, 1.6), MathHelper.clampedMap(y, -490, -420, 1.6, 0.22));
                        if (bias + caverns.sample(x * 0.85, y * 0.55, z * 0.85) < 0) in++;
                        n++;
                    }
                }
            }
            log(String.format("abyss cavern noise opens %.1f%% of y -410..-220 (2400x2400 blocks)", 100.0 * in / n));
            candidates.sort((a, b) -> Long.compare(Math.abs(a[0] - spawn.getX()) + Math.abs(a[2] - spawn.getZ()), Math.abs(b[0] - spawn.getX()) + Math.abs(b[2] - spawn.getZ())));
            for (long[] c : candidates.subList(0, Math.min(3, candidates.size()))) CAVES.add(new BlockPos((int) c[0], (int) c[1], (int) c[2]));
            log("tall open cave spots near spawn: " + CAVES + " (of " + candidates.size() + ")");
        });
    }

    private static void deepOcean(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        BlockPos found = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            long t = System.nanoTime();
            Pair<BlockPos, RegistryEntry<net.minecraft.world.biome.Biome>> pair = w.locateBiome(
                    e -> e.isIn(BiomeTags.IS_DEEP_OCEAN), new BlockPos(spawn.getX(), 60, spawn.getZ()), 6400, 64, 4096);
            log("locate deep ocean took " + (System.nanoTime() - t) / 1_000_000L + " ms: " + (pair == null ? "none" : pair.getFirst() + " " + pair.getSecond().getIdAsString()));
            return pair == null ? null : pair.getFirst();
        });
        check("deep ocean near spawn", found != null, String.valueOf(found));
        if (found == null) return;

        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            // profile from spawn out to the deep ocean (and past it)
            StringBuilder prof = new StringBuilder();
            double dx = found.getX() - spawn.getX(), dz = found.getZ() - spawn.getZ();
            double len = Math.max(1, Math.sqrt(dx * dx + dz * dz));
            for (int i = 0; i <= 32; i++) {
                double d = len * 1.6 * i / 32.0;
                int x = (int) (spawn.getX() + dx / len * d), z = (int) (spawn.getZ() + dz / len * d);
                prof.append((int) d).append(':').append(floorAt(w, x, z)).append(' ');
            }
            log("floor profile from spawn (distance:floorY) " + prof);

            // grid around the deep ocean: how deep it really is
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            long sum = 0;
            int n = 0;
            int[] hist = new int[12];
            BlockPos deepest = found;
            List<BlockPos> plains = new ArrayList<>();
            for (int gx = -10; gx <= 10; gx++) {
                for (int gz = -10; gz <= 10; gz++) {
                    int x = found.getX() + gx * 64, z = found.getZ() + gz * 64;
                    if (!w.getBiome(new BlockPos(x, 60, z)).isIn(BiomeTags.IS_OCEAN)) continue;
                    int h = floorAt(w, x, z);
                    n++;
                    sum += h;
                    if (h < min) {
                        min = h;
                        deepest = new BlockPos(x, h, z);
                    }
                    max = Math.max(max, h);
                    hist[Math.max(0, Math.min(11, (h + 500) / 50))]++;
                    if (h >= -340 && h <= -150) plains.add(new BlockPos(x, h, z));
                }
            }
            log("ocean grid: " + n + " ocean samples, floor min=" + min + " avg=" + (n == 0 ? 0 : sum / n) + " max=" + max);
            StringBuilder hs = new StringBuilder();
            for (int i = 0; i < 12; i++) hs.append(-500 + i * 50).append("..").append(-450 + i * 50).append(':').append(hist[i]).append(' ');
            log("ocean floor histogram " + hs);
            check("ocean much deeper than vanilla", n > 0 && sum / n < -100, "average ocean floor " + (n == 0 ? 0 : sum / n) + " (vanilla is about 30-45)");
            check("deep trenches exist", min < -300, "deepest sample " + min);
            deepSpot = deepest;
            log("deepest spot " + deepest + " biome=" + biome(w, deepest.withY(60)));

            // an open abyssal plain for the creature tests: flat floor over a wide area
            plains.sort((a, b) -> Integer.compare(a.getManhattanDistance(found), b.getManhattanDistance(found)));
            int bestSpread = Integer.MAX_VALUE;
            for (BlockPos c : plains.subList(0, Math.min(14, plains.size()))) {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int ix = -2; ix <= 2; ix++) {
                    for (int iz = -2; iz <= 2; iz++) {
                        int f = floorAt(w, c.getX() + ix * 14, c.getZ() + iz * 14);
                        lo = Math.min(lo, f);
                        hi = Math.max(hi, f);
                    }
                }
                if (hi - lo < bestSpread) {
                    bestSpread = hi - lo;
                    arena = new BlockPos(c.getX(), hi + 30, c.getZ());
                    log("abyssal plain candidate " + arena + " (floor " + lo + ".." + hi + " over 56x56 blocks)");
                }
                if (bestSpread <= 40) break;
            }
            if (arena == null) arena = deepest.up(200);
            check("open abyssal plains exist", bestSpread <= 40, "flattest deep floor nearby varies by " + bestSpread + " blocks; creature tests at " + arena);
        });
        if (deepSpot == null) return;

        int x = deepSpot.getX(), z = deepSpot.getZ();
        hud(ctx, false);
        nightVision(sp, false);
        tp(sp, x + 0.5, 70, z + 0.5, 0, 35);
        settle(ctx, sp, 60, true);
        shot(ctx, "01_deep_ocean_surface");

        int floor = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            w.getChunk(x >> 4, z >> 4);
            int top = w.getTopY(Heightmap.Type.OCEAN_FLOOR, x, z);
            int water = 0;
            for (int y = top; y < w.getSeaLevel(); y++) {
                if (w.getFluidState(new BlockPos(x, y, z)).isIn(FluidTags.WATER)) water++;
            }
            log("generated column at " + x + "," + z + ": floor=" + top + " water blocks above it=" + water + " floor block=" + id(w.getBlockState(new BlockPos(x, top - 1, z))));
            check("water reaches the deep floor", water > 250, water + " blocks of water in the column");
            return top;
        });
        deepSpot = new BlockPos(x, floor, z);

        nightVision(sp, true);
        tp(sp, x + 0.5, Math.min(20, floor + 120), z + 0.5, 0, 45);
        settle(ctx, sp, 240, false);   // underwater sight grows over the first seconds
        shot(ctx, "02_descending_into_the_abyss");
        tp(sp, x + 0.5, floor + 14, z + 0.5, 0, 28);
        settle(ctx, sp, 60, false);
        shot(ctx, "03_trench_floor_night_vision");
        nightVision(sp, false);
        ctx.waitTicks(30);
        shot(ctx, "04_trench_floor_dark");
        nightVision(sp, true);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            Map<String, Integer> counts = new LinkedHashMap<>();
            BlockPos.Mutable m = new BlockPos.Mutable();
            for (int dx = -40; dx <= 40; dx++) {
                for (int dz = -40; dz <= 40; dz++) {
                    for (int dy = -6; dy <= 10; dy++) {
                        BlockState s = w.getBlockState(m.set(x + dx, floor + dy, z + dz));
                        if (s.isAir() || s.isOf(Blocks.WATER)) continue;
                        counts.merge(id(s), 1, Integer::sum);
                    }
                }
            }
            List<Map.Entry<String, Integer>> list = new ArrayList<>(counts.entrySet());
            list.sort((a, b) -> b.getValue() - a.getValue());
            log("trench floor blocks (81x81 around the dive): " + list.subList(0, Math.min(22, list.size())));
        });
        if (arena != null) {
            tp(sp, arena.getX() + 0.5, arena.getY(), arena.getZ() + 0.5, 0, 20);
            settle(ctx, sp, 60, true);
            shot(ctx, "05_abyssal_plain");
            tp(sp, arena.getX() + 0.5, arena.getY() - 24, arena.getZ() + 0.5, 45, 15);
            settle(ctx, sp, 30, false);
            shot(ctx, "06_abyssal_plain_floor");
        }
    }

    private static void countLife(ClientGameTestContext ctx, TestSingleplayerContext sp, BlockPos where, String name, int rounds) {
        clearMobs(sp, 200);
        tp(sp, where.getX() + 0.5, where.getY(), where.getZ() + 0.5, 0, 10);
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (int i = 0; i < rounds; i++) {
            ctx.waitTicks(200);
            Map<String, Integer> now = sp.getServer().computeOnServer(server -> {
                Map<String, Integer> c = new LinkedHashMap<>();
                for (AbyssCreature e : server.getOverworld().getEntitiesByClass(AbyssCreature.class, player(server).getBoundingBox().expand(128), e -> true)) {
                    c.merge(Registries.ENTITY_TYPE.getId(e.getType()).getPath(), 1, Integer::sum);
                }
                return c;
            });
            log("natural spawns at the " + name + " after " + (i + 1) * 10 + " s: " + now);
            now.forEach((k, v) -> seen.merge(k, v, Math::max));
        }
        check("deep sea life spawns by itself at the " + name, seen.values().stream().mapToInt(Integer::intValue).sum() >= 4, "most seen at once per kind: " + seen);
    }

    private static void naturalSpawns(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (deepSpot != null) countLife(ctx, sp, deepSpot.up(20), "trench", 4);
        if (arena != null) {
            countLife(ctx, sp, arena, "abyssal plain", 4);
            hud(ctx, false);
            shot(ctx, "07_natural_spawns_on_the_plain");
        }
    }

    private static void lineup(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (arena == null) return;
        clearMobs(sp, 200);
        Vec3d cam = new Vec3d(arena.getX() + 0.5, arena.getY(), arena.getZ() + 0.5);
        float yaw = 0;
        tp(sp, cam.x, cam.y, cam.z, yaw, 8);
        hud(ctx, false);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            float face = yaw + 180;
            List<EntityType<? extends AbyssCreature>> row1 = List.of(ModEntities.LANTERNFISH, ModEntities.JELLYFISH, ModEntities.JELLYFISH,
                    ModEntities.JELLYFISH, ModEntities.ANGLERFISH, ModEntities.SNAILFISH);
            for (int i = 0; i < row1.size(); i++) {
                AbyssCreature e = spawn(w, row1.get(i), ahead(cam, yaw, 6.0, (i - 2.5) * 1.5, -0.4), face + 25, true);
                if (row1.get(i) == ModEntities.JELLYFISH) e.setVariant(i - 1);
            }
        });
        settle(ctx, sp, 20, false);
        shot(ctx, "10_small_deep_sea_creatures");
        clearMobs(sp, 40);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            float face = yaw + 180;
            List<EntityType<? extends AbyssCreature>> row2 = List.of(ModEntities.GULPER_EEL, ModEntities.GIANT_ISOPOD, ModEntities.DUMBO_OCTOPUS,
                    ModEntities.VAMPIRE_SQUID);
            for (int i = 0; i < row2.size(); i++) {
                spawn(w, row2.get(i), ahead(cam, yaw, 6.5, (i - 1.5) * 2.2, -0.6), face + 30, true);
            }
        });
        settle(ctx, sp, 20, false);
        shot(ctx, "11_more_deep_sea_creatures");
        clearMobs(sp, 40);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            spawn(w, ModEntities.MANTA_RAY, ahead(cam, yaw, 9, -3.5, -1.5), yaw + 180 + 40, true);
            spawn(w, ModEntities.ABYSSAL_SHARK, ahead(cam, yaw, 9, 3.0, -0.5), yaw + 180 - 50, true);
        });
        settle(ctx, sp, 20, false);
        shot(ctx, "12_manta_and_shark");
        clearMobs(sp, 40);
    }

    /** Spawns a big creature with its AI on, lets it swim, then photographs it from the side. */
    private static void portrait(ClientGameTestContext ctx, TestSingleplayerContext sp, EntityType<? extends AbyssCreature> type, String name, double dist, int swimTicks) {
        Vec3d at = new Vec3d(arena.getX() + 0.5, arena.getY(), arena.getZ() + 0.5);
        tp(sp, at.x, at.y + 4, at.z - dist, 0, 10);
        int id = sp.getServer().computeOnServer(server -> spawn(server.getOverworld(), type, at, 90, false).getId());
        ctx.waitTicks(swimTicks);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            Entity e = w.getEntityById(id);
            if (e == null) {
                log(name + " is gone");
                return;
            }
            Vec3d c = e.getBoundingBox().getCenter();
            Vec3d axis = e.getRotationVector(0, e.getYaw());
            if (e instanceof LeviathanEntity lev) {
                // frame the whole body, not just the head
                List<double[]> segs = lev.segments(c);
                if (segs.size() > 2) {
                    double[] last = segs.get(segs.size() - 1);
                    Vec3d tail = new Vec3d(last[0], last[1], last[2]);
                    if (tail.squaredDistanceTo(c) > 4) axis = c.subtract(tail);
                    c = c.add(tail).multiply(0.5);
                }
            }
            Vec3d flat = new Vec3d(axis.x, 0, axis.z);
            flat = flat.lengthSquared() < 1.0E-4 ? new Vec3d(1, 0, 0) : flat.normalize();
            Vec3d cam = freeCamera(w, c.add(new Vec3d(flat.z, 0, -flat.x).multiply(dist).add(0, dist * 0.25, 0)), c);
            float[] yp = look(cam, c);
            player(server).teleport(w, cam.x, cam.y, cam.z, Set.of(), yp[0], yp[1], false);
            log(name + " at " + BlockPos.ofFloored(c) + " hp " + ((AbyssCreature) e).getHealth() + "/" + ((AbyssCreature) e).getMaxHealth()
                    + " in water " + e.isTouchingWater() + " camera " + BlockPos.ofFloored(cam));
        });
        settle(ctx, sp, 15, false);
        shot(ctx, name);
    }

    private static void giants(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (arena == null) return;
        clearMobs(sp, 200);
        hud(ctx, false);
        portrait(ctx, sp, ModEntities.MEGALODON, "20_megalodon", 13, 40);
        clearMobs(sp, 200);
        portrait(ctx, sp, ModEntities.KRAKEN, "21_kraken", 15, 40);
        clearMobs(sp, 200);
        portrait(ctx, sp, ModEntities.LEVIATHAN, "22_leviathan", 26, 140);
        clearMobs(sp, 200);
    }

    private static void bossPortraits(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (arena == null) return;
        hud(ctx, true);
        portrait(ctx, sp, ModEntities.DROWNED_WARLORD, "30_boss_drowned_warlord", 12, 30);
        clearMobs(sp, 200);
        portrait(ctx, sp, ModEntities.MEGALODON_ALPHA, "31_boss_megalodon_alpha", 16, 30);
        clearMobs(sp, 200);
        portrait(ctx, sp, ModEntities.KRAKEN_MATRIARCH, "32_boss_kraken_matriarch", 18, 30);
        clearMobs(sp, 200);
        portrait(ctx, sp, ModEntities.ELDER_LEVIATHAN, "33_boss_elder_leviathan", 30, 160);
        clearMobs(sp, 200);
    }

    private static void fights(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (arena == null) return;
        fight(ctx, sp, ModEntities.MEGALODON, "megalodon", 300);
        fight(ctx, sp, ModEntities.KRAKEN, "kraken", 300);
        fight(ctx, sp, ModEntities.LEVIATHAN, "leviathan", 300);
        fight(ctx, sp, ModEntities.DROWNED_WARLORD, "drowned_warlord", 200);
        fight(ctx, sp, ModEntities.MEGALODON_ALPHA, "megalodon_alpha", 200);
        fight(ctx, sp, ModEntities.KRAKEN_MATRIARCH, "kraken_matriarch", 200);
        fight(ctx, sp, ModEntities.ELDER_LEVIATHAN, "elder_leviathan", 200);
    }

    /**
     * A real survival fight in open water: the player (made very tough) floats
     * on the abyssal plain, the monster comes for them. Logs the damage it
     * deals, then knocks it through its phases, kills it and lists the drops.
     */
    private static void fight(ClientGameTestContext ctx, TestSingleplayerContext sp, EntityType<? extends AbyssCreature> type, String name, int ticks) {
        clearMobs(sp, 200);
        Vec3d at = new Vec3d(arena.getX() + 0.5, arena.getY(), arena.getZ() + 0.5);
        tp(sp, at.x, at.y, at.z, 0, 0);
        int id = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ServerPlayerEntity p = player(server);
            p.changeGameMode(GameMode.SURVIVAL);
            p.clearStatusEffects();
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, StatusEffectInstance.INFINITE, 0, false, false));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.WATER_BREATHING, StatusEffectInstance.INFINITE, 0, false, false));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, StatusEffectInstance.INFINITE, 2, false, false));
            p.setHealth(p.getMaxHealth());
            return spawn(w, type, ahead(at, 0, 16, 0, 0), 180, false).getId();
        });
        float[] taken = {0};
        int[] hits = {0};
        double[] closest = {999};
        for (int t = 0; t < ticks; t += 20) {
            ctx.waitTicks(20);
            sp.getServer().runOnServer(server -> {
                ServerWorld w = server.getOverworld();
                ServerPlayerEntity p = player(server);
                float lost = p.getMaxHealth() - p.getHealth();
                if (lost > 0.01F) {
                    taken[0] += lost;
                    hits[0]++;
                }
                if (w.getEntityById(id) instanceof AbyssCreature c) closest[0] = Math.min(closest[0], c.distanceTo(p));
                p.setHealth(p.getMaxHealth());
                p.setAir(p.getMaxAir());
            });
            if (t == 60) {
                hud(ctx, true);
                shot(ctx, "4x_fight_" + name);
            }
        }
        String status = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ServerPlayerEntity p = player(server);
            Entity e = w.getEntityById(id);
            if (!(e instanceof AbyssCreature c)) return "gone";
            int minions = w.getEntitiesByClass(Entity.class, c.getBoundingBox().expand(48), o -> o != c && (o instanceof AbyssCreature
                    || o instanceof DrownedEntity)).size();
            return "hp " + (int) c.getHealth() + "/" + (int) c.getMaxHealth() + " dist " + (int) c.distanceTo(p)
                    + (c instanceof AbyssBoss b ? " phase " + b.boss().phase() : "") + " minions " + minions + " dormant " + c.isDormant();
        });
        log("fight " + name + ": player took " + taken[0] + " damage in " + hits[0] + " of " + ticks / 20 + " seconds (Resistance III), came as close as "
                + String.format("%.1f", closest[0]) + " blocks; monster " + status);
        check(name + " attacks the player", hits[0] > 0, "damage taken " + taken[0] + ", closest " + String.format("%.1f", closest[0]));

        // knock it through its phases and kill it
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ServerPlayerEntity p = player(server);
            if (w.getEntityById(id) instanceof AbyssCreature c) {
                for (int i = 0; i < 6 && c.getHealth() > c.getMaxHealth() * 0.55F; i++) {
                    c.timeUntilRegen = 0;
                    c.damage(w, w.getDamageSources().playerAttack(p), c.getMaxHealth() * 0.2F);
                }
            }
        });
        ctx.waitTicks(30);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ServerPlayerEntity p = player(server);
            if (w.getEntityById(id) instanceof AbyssCreature c) {
                if (c instanceof AbyssBoss b) check(name + " enters phase 2 below 67% health", b.boss().phase() >= 1, "hp " + (int) c.getHealth() + " phase " + b.boss().phase());
                c.timeUntilRegen = 0;
                c.damage(w, w.getDamageSources().playerAttack(p), c.getMaxHealth() * 2.0F);
            }
        });
        ctx.waitTicks(40);
        sp.getServer().runOnServer(server -> {
            ServerWorld w = server.getOverworld();
            ServerPlayerEntity p = player(server);
            Entity e = w.getEntityById(id);
            boolean dead = e == null || !e.isAlive();
            Map<String, Integer> drops = new LinkedHashMap<>();
            for (ItemEntity it : w.getEntitiesByClass(ItemEntity.class, p.getBoundingBox().expand(48), x -> true)) {
                drops.merge(Registries.ITEM.getId(it.getStack().getItem()).getPath(), it.getStack().getCount(), Integer::sum);
            }
            check(name + " can be killed and drops loot", dead && !drops.isEmpty(), "dead " + dead + " drops " + drops);
            p.changeGameMode(GameMode.CREATIVE);
            p.getAbilities().flying = true;
            p.sendAbilitiesUpdate();
        });
        clearMobs(sp, 200);
    }

    private static void dormancy(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (arena == null) return;
        clearMobs(sp, 200);
        Vec3d home = new Vec3d(arena.getX() + 0.5, arena.getY() - 10, arena.getZ() + 0.5);
        tp(sp, home.x, home.y + 6, home.z - 70, 0, 0);
        int id = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            AbyssCreature boss = spawn(w, ModEntities.MEGALODON_ALPHA, home, 0, false);
            boss.setDormant(true);
            ServerPlayerEntity p = player(server);
            p.changeGameMode(GameMode.SURVIVAL);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, StatusEffectInstance.INFINITE, 4, false, false));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.WATER_BREATHING, StatusEffectInstance.INFINITE, 0, false, false));
            return boss.getId();
        });
        ctx.waitTicks(60);
        boolean stillAsleep = sp.getServer().computeOnServer(server -> server.getOverworld().getEntityById(id) instanceof AbyssCreature c && c.isDormant());
        check("boss sleeps while nobody is near", stillAsleep, "player 70 blocks away");
        tp(sp, home.x, home.y + 6, home.z - 14, 0, 15);
        ctx.waitTicks(30);
        hud(ctx, true);
        shot(ctx, "50_boss_waking_up");
        ctx.waitTicks(80);
        boolean awake = sp.getServer().computeOnServer(server -> server.getOverworld().getEntityById(id) instanceof AbyssCreature c && !c.isDormant());
        check("boss wakes when a player comes close", awake, "after 5.5 s at 14 blocks");
        shot(ctx, "51_boss_awake");
        // leave the arena: after 30 s alone it heals and falls asleep again
        sp.getServer().runOnServer(server -> {
            ServerPlayerEntity p = player(server);
            p.changeGameMode(GameMode.CREATIVE);
            p.getAbilities().flying = true;
            p.sendAbilitiesUpdate();
            if (server.getOverworld().getEntityById(id) instanceof AbyssCreature c) c.setHealth(c.getMaxHealth() * 0.5F);
        });
        tp(sp, home.x, home.y + 10, home.z - 72, 0, 0);
        waitServerTicks(ctx, sp, 640);
        String after = sp.getServer().computeOnServer(server -> server.getOverworld().getEntityById(id) instanceof AbyssCreature c
                ? "dormant " + c.isDormant() + " hp " + (int) c.getHealth() + "/" + (int) c.getMaxHealth() : "gone");
        check("boss resets when everyone leaves", after.startsWith("dormant true") && after.contains("700/700"), after);
        clearMobs(sp, 200);
        sp.getServer().runOnServer(server -> {
            ServerPlayerEntity p = player(server);
            p.clearStatusEffects();
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, StatusEffectInstance.INFINITE, 0, false, false));
        });
    }

    private static void structures(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        String[] ids = {"sunken_citadel", "bone_reef", "krakens_grotto", "leviathans_sanctum", "abyssal_ruins"};
        int n = 0;
        for (String id : ids) {
            structure(ctx, sp, RegistryKey.of(RegistryKeys.STRUCTURE, Identifier.of("abyssaldepths", id)), id, "6" + n++, true);
        }
    }

    private static void vanillaStructures(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        BlockPos from = deepSpot != null ? deepSpot : spawn;
        structure(ctx, sp, StructureKeys.MONUMENT, "ocean_monument", "70", false, from);
        structure(ctx, sp, StructureKeys.TRIAL_CHAMBERS, "trial_chambers", "71", false, from);
        structure(ctx, sp, StructureKeys.STRONGHOLD, "stronghold", "72", false, from);
    }

    private static boolean loaded(ServerWorld w, int x, int z) {
        return w.getChunkManager().isChunkLoaded(x >> 4, z >> 4);
    }

    /** Finds an open spot (air, room above, a floor) in a box, nearest its middle, in loaded chunks only. */
    private static BlockPos openSpot(ServerWorld w, BlockBox box) {
        BlockPos mid = box.getCenter();
        BlockPos best = null;
        int bestD = Integer.MAX_VALUE;
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int x = box.getMinX(); x <= box.getMaxX(); x += 2) {
            for (int z = box.getMinZ(); z <= box.getMaxZ(); z += 2) {
                if (!loaded(w, x, z)) continue;
                for (int y = box.getMinY() + 1; y <= box.getMaxY() - 2; y++) {
                    if (!w.getBlockState(m.set(x, y, z)).isAir() || !w.getBlockState(m.set(x, y + 1, z)).isAir()
                            || !solid(w, m.set(x, y - 1, z))) continue;
                    int d = Math.abs(x - mid.getX()) + Math.abs(y - mid.getY()) * 2 + Math.abs(z - mid.getZ());
                    if (d < bestD) {
                        bestD = d;
                        best = new BlockPos(x, y, z);
                    }
                }
            }
        }
        return best;
    }

    private static void structure(ClientGameTestContext ctx, TestSingleplayerContext sp, RegistryKey<Structure> key, String name, String num, boolean ours) {
        structure(ctx, sp, key, name, num, ours, deepSpot != null ? deepSpot : spawn);
    }

    private static void structure(ClientGameTestContext ctx, TestSingleplayerContext sp, RegistryKey<Structure> key, String name, String num, boolean ours, BlockPos from) {
        long t = System.nanoTime();
        BlockPos found = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            RegistryEntry<Structure> entry = w.getRegistryManager().getOrThrow(RegistryKeys.STRUCTURE).getOrThrow(key);
            Pair<BlockPos, RegistryEntry<Structure>> pair = w.getChunkManager().getChunkGenerator()
                    .locateStructure(w, RegistryEntryList.of(entry), from, 100, false);
            return pair == null ? null : pair.getFirst();
        });
        log("locate " + name + " near " + from.toShortString() + " took " + (System.nanoTime() - t) / 1_000_000L + " ms: " + found);
        check(name + " generates", found != null, "nearest " + found);
        if (found == null) return;

        // its layout only needs the structure-start step of one chunk, which is cheap
        Object[] info = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            Structure s = w.getRegistryManager().getOrThrow(RegistryKeys.STRUCTURE).getOrThrow(key).value();
            StructureStart start = w.getChunk(found.getX() >> 4, found.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStructureStart(s);
            if (start == null || !start.hasChildren()) return null;
            BlockBox box = realBox(start);
            BlockBox portal = null;
            for (StructurePiece p : start.getChildren()) {
                if (p.getType() == StructurePieceType.STRONGHOLD_PORTAL_ROOM) portal = p.getBoundingBox();
            }
            int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
            for (int i = 0; i <= 4; i++) {
                for (int j = 0; j <= 4; j++) {
                    int f = floorAt(w, box.getMinX() + (box.getBlockCountX() - 1) * i / 4, box.getMinZ() + (box.getBlockCountZ() - 1) * j / 4);
                    lowest = Math.min(lowest, f);
                    highest = Math.max(highest, f);
                }
            }
            int cx = (box.getMinX() + box.getMaxX()) / 2, cz = (box.getMinZ() + box.getMaxZ()) / 2;
            int floor = floorAt(w, cx, cz);
            log(name + " real box " + box + " pieces " + start.getChildren().size() + " ground/sea floor over it " + lowest + ".." + highest
                    + " (center " + floor + ") biome " + biome(w, new BlockPos(cx, box.getMinY() + 2, cz)));
            return new Object[]{box, portal, lowest, highest, floor};
        });
        if (info == null) {
            log(name + ": no start in its chunk");
            return;
        }
        BlockBox box = (BlockBox) info[0];
        BlockBox portal = (BlockBox) info[1];
        int lowest = (Integer) info[2], highest = (Integer) info[3], floor = (Integer) info[4];
        if (name.equals("ocean_monument")) {
            check("monument sits on an even deep floor", box.getMinY() >= lowest - 2 && box.getMinY() <= highest + 2 && highest - lowest <= 40 && floor < 0,
                    "monument bottom " + box.getMinY() + ", floor " + lowest + ".." + highest);
        } else if (name.equals("trial_chambers")) {
            check("trial chambers are inside the rock", box.getMaxY() < lowest, "chambers " + box.getMinY() + ".." + box.getMaxY() + ", lowest ground or sea floor over them " + lowest);
        } else if (name.equals("stronghold")) {
            check("stronghold is under the ground, not in the water", box.getMaxY() < lowest, "stronghold " + box.getMinY() + ".." + box.getMaxY() + ", lowest ground or sea floor over it " + lowest);
        }

        // go there; the chunks around the player generate the normal way
        Vec3d c = new Vec3d((box.getMinX() + box.getMaxX()) / 2.0, (box.getMinY() + box.getMaxY()) / 2.0, (box.getMinZ() + box.getMaxZ()) / 2.0);
        double size = Math.max(box.getBlockCountX(), box.getBlockCountZ());
        hud(ctx, false);
        nightVision(sp, true);
        boolean underground = name.equals("trial_chambers") || name.equals("stronghold");
        BlockBox focus = portal != null ? portal : box;
        if (underground) {
            Vec3d f = new Vec3d((focus.getMinX() + focus.getMaxX()) / 2.0, focus.getMinY() + 2, (focus.getMinZ() + focus.getMaxZ()) / 2.0);
            tp(sp, f.x, f.y, f.z, 0, 0);
        } else {
            Vec3d wanted = c.add(0, box.getBlockCountY() * 0.45 + 12, -(size * 0.5 + 10));
            Vec3d cam = sp.getServer().computeOnServer(server -> {
                ServerWorld w = server.getOverworld();
                w.getChunk(BlockPos.ofFloored(wanted));
                return freeCamera(w, wanted, c);
            });
            float[] yp = look(cam, c);
            tp(sp, cam.x, cam.y, cam.z, yp[0], yp[1]);
        }
        settle(ctx, sp, 100, true);
        BlockPos inside = sp.getServer().computeOnServer(server -> {
            ServerWorld w = server.getOverworld();
            if (underground) {
                int water = 0, solidN = 0, frames = 0;
                BlockPos.Mutable m = new BlockPos.Mutable();
                for (int x = focus.getMinX(); x <= focus.getMaxX(); x++) {
                    for (int z = focus.getMinZ(); z <= focus.getMaxZ(); z++) {
                        if (!loaded(w, x, z)) continue;
                        for (int y = focus.getMinY(); y <= focus.getMaxY(); y++) {
                            BlockState st = w.getBlockState(m.set(x, y, z));
                            if (st.isOf(Blocks.WATER)) water++;
                            else if (!st.isAir()) solidN++;
                            if (st.isOf(Blocks.END_PORTAL_FRAME)) frames++;
                        }
                    }
                }
                if (name.equals("trial_chambers")) {
                    // a little water is normal: the chambers cut through underground water pockets, as in vanilla
                    check("trial chambers are not flooded", water * 20 < solidN, "water " + water + " solid " + solidN + " (loaded part)");
                } else {
                    check("stronghold has its End portal", frames == 12, frames + " portal frame blocks in the portal room");
                }
                return openSpot(w, focus);
            }
            if (!ours) return null;
            int chests = 0;
            Map<String, Integer> tables = new LinkedHashMap<>();
            for (int x = box.getMinX() >> 4; x <= box.getMaxX() >> 4; x++) {
                for (int z = box.getMinZ() >> 4; z <= box.getMaxZ() >> 4; z++) {
                    if (!w.getChunkManager().isChunkLoaded(x, z)) continue;
                    for (Map.Entry<BlockPos, BlockEntity> be : w.getChunk(x, z).getBlockEntities().entrySet()) {
                        if (box.contains(be.getKey()) && be.getValue() instanceof LootableContainerBlockEntity lc && lc.getLootTable() != null) {
                            chests++;
                            tables.merge(lc.getLootTable().getValue().getPath(), 1, Integer::sum);
                        }
                    }
                }
            }
            List<String> bosses = new ArrayList<>();
            for (AbyssCreature b : w.getEntitiesByClass(AbyssCreature.class, Box.from(box).expand(12), e -> e instanceof AbyssBoss)) {
                bosses.add(Registries.ENTITY_TYPE.getId(b.getType()).getPath() + " dormant=" + b.isDormant() + " at " + b.getBlockPos());
            }
            log(name + ": " + chests + " loot chests " + tables + " bosses " + bosses);
            check(name + " has loot", chests > 0, chests + " chests");
            if (!name.equals("abyssal_ruins")) check(name + " has its sleeping boss", bosses.size() == 1 && bosses.get(0).contains("dormant=true"), bosses.toString());
            check(name + " sits on the sea floor", box.getMinY() <= floor + 1 && box.getMinY() >= lowest - 8, "bottom " + box.getMinY() + ", floor " + lowest + ".." + highest);
            return null;
        });
        if (underground) {
            if (inside != null) {
                tp(sp, inside.getX() + 0.5, inside.getY() + 0.1, inside.getZ() + 0.5, 30, 15);
                settle(ctx, sp, 30, false);
            }
            shot(ctx, num + "_" + name + "_inside");
            return;
        }
        shot(ctx, num + "_" + name);
        if (ours) {
            Vec3d in = c.add(size * 0.18, box.getBlockCountY() * 0.15, -size * 0.18);
            float[] yp2 = look(in, c.add(0, -box.getBlockCountY() * 0.3, 0));
            tp(sp, in.x, in.y, in.z, yp2[0], yp2[1]);
            settle(ctx, sp, 20, false);
            shot(ctx, num + "_" + name + "_inside");
        }
    }

    private static void caves(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        hud(ctx, false);
        nightVision(sp, true);
        int n = 0;
        for (BlockPos c : CAVES) {
            BlockPos spot = sp.getServer().computeOnServer(server -> {
                ServerWorld w = server.getOverworld();
                w.getChunk(c.getX() >> 4, c.getZ() >> 4);
                BlockPos.Mutable m = new BlockPos.Mutable();
                for (int dy = 0; dy <= 12; dy++) {
                    for (int s : new int[]{1, -1}) {
                        BlockPos p = c.up(dy * s);
                        if (w.getBlockState(m.set(p)).isAir() && w.getBlockState(m.set(p.up())).isAir()) return p;
                    }
                }
                return null;
            });
            log("cave spot " + c + " -> " + spot);
            if (spot == null) continue;
            tp(sp, spot.getX() + 0.5, spot.getY() + 0.1, spot.getZ() + 0.5, n * 120, 5);
            settle(ctx, sp, 60, true);
            shot(ctx, "8" + n + "_deep_cave_y" + spot.getY());
            if (++n == 2) break;
        }
        check("deep caves you can stand in", n > 0, n + " cave screenshots");
    }

    private static void items(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        tp(sp, spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 0.5, 0, 0);
        sp.getServer().runOnServer(server -> {
            ServerPlayerEntity p = player(server);
            p.changeGameMode(GameMode.SURVIVAL);
            var inv = p.getInventory();
            inv.setStack(0, new ItemStack(ModItems.MEGALODON_TOOTH_SWORD));
            inv.setStack(1, new ItemStack(ModItems.ABYSSAL_PEARL, 3));
            inv.setStack(2, new ItemStack(ModItems.ABYSSAL_HEART));
            inv.setStack(3, new ItemStack(ModItems.MEGALODON_TOOTH, 12));
            inv.setStack(4, new ItemStack(ModItems.KRAKEN_INK, 8));
            inv.setStack(5, new ItemStack(ModItems.LEVIATHAN_SCALE, 6));
            inv.setStack(6, new ItemStack(ModItems.WARLORD_CROWN));
            p.equipStack(EquipmentSlot.HEAD, new ItemStack(ModItems.WARLORD_CROWN));
            inv.setSelectedSlot(0);
        });
        hud(ctx, true);
        settle(ctx, sp, 30, true);
        shot(ctx, "90_items_hotbar");
        ctx.runOnClient(mc -> mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT));
        ctx.waitTicks(20);
        shot(ctx, "91_warlord_crown_and_tooth_sword");
        ctx.runOnClient(mc -> mc.options.setPerspective(Perspective.FIRST_PERSON));
    }
}
