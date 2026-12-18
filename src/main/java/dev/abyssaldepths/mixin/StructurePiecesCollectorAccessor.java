package dev.abyssaldepths.mixin;

import dev.abyssaldepths.world.StructurePiecesCollectorAccess;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePiecesCollector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(StructurePiecesCollector.class)
public abstract class StructurePiecesCollectorAccessor implements StructurePiecesCollectorAccess {
    @Shadow
    @Final
    private List<StructurePiece> pieces;

    @Override
    public List<StructurePiece> abyssaldepths$pieces() {
        return this.pieces;
    }
}
