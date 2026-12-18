package dev.abyssaldepths.world;

import dev.abyssaldepths.DeepWorld;
import dev.abyssaldepths.mixin.OceanMonumentBaseAccessor;
import net.minecraft.structure.OceanMonumentGenerator;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.Structure;

import java.util.List;

/**
 * Vanilla builds ocean monuments at a fixed height (bottom at y 39) because the
 * vanilla deep ocean floor is around y 30-40. Here the deep ocean floor is
 * around y -250, so the monument is moved down to sit on the sea floor
 * (its pillars still reach down into any dips).
 */
public final class MonumentSinker {
    private MonumentSinker() {}

    public static void sink(StructurePiecesCollector collector, Structure.Context context) {
        if (!DeepWorld.isDeep(context.world().getBottomY())) return;
        List<StructurePiece> pieces = ((StructurePiecesCollectorAccess) (Object) collector).abyssaldepths$pieces();
        if (pieces == null || pieces.isEmpty() || !(pieces.get(0) instanceof OceanMonumentGenerator.Base base)) return;
        BlockBox box = base.getBoundingBox();
        int cx = (box.getMinX() + box.getMaxX()) / 2;
        int cz = (box.getMinZ() + box.getMaxZ()) / 2;
        int[][] samples = {{0, 0}, {-18, -18}, {18, -18}, {-18, 18}, {18, 18}};
        long sum = 0;
        for (int[] s : samples) {
            sum += context.chunkGenerator().getHeightOnGround(cx + s[0], cz + s[1], Heightmap.Type.OCEAN_FLOOR_WG, context.world(), context.noiseConfig());
        }
        int floor = (int) (sum / samples.length);
        floor = Math.max(floor, context.world().getBottomY() + 30);
        int dy = floor - box.getMinY();
        if (dy >= -2) return;
        move(base, dy);
    }

    public static void afterRead(StructurePiecesList original, StructurePiecesList rebuilt) {
        if (original == null || rebuilt == null || original.pieces().isEmpty() || rebuilt.pieces().isEmpty()) return;
        StructurePiece saved = original.pieces().get(0);
        StructurePiece fresh = rebuilt.pieces().get(0);
        if (!(fresh instanceof OceanMonumentGenerator.Base base)) return;
        int dy = saved.getBoundingBox().getMinY() - fresh.getBoundingBox().getMinY();
        if (dy != 0) move(base, dy);
    }

    private static void move(OceanMonumentGenerator.Base base, int dy) {
        base.translate(0, dy, 0);
        for (StructurePiece child : ((OceanMonumentBaseAccessor) base).abyssaldepths$getChildren()) {
            child.translate(0, dy, 0);
        }
    }
}
