package dev.abyssaldepths.mixin;

import dev.abyssaldepths.world.MonumentSinker;
import net.minecraft.structure.StructurePiecesCollector;
import net.minecraft.structure.StructurePiecesList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.gen.structure.OceanMonumentStructure;
import net.minecraft.world.gen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ocean monuments are built at a fixed y 39; sink them onto the (now much deeper) sea floor. */
@Mixin(OceanMonumentStructure.class)
public abstract class OceanMonumentStructureMixin {
    @Inject(method = "addPieces", at = @At("TAIL"))
    private static void abyssaldepths$sink(StructurePiecesCollector collector, Structure.Context context, CallbackInfo ci) {
        MonumentSinker.sink(collector, context);
    }

    @Inject(method = "modifyPiecesOnRead", at = @At("RETURN"))
    private static void abyssaldepths$stayDown(ChunkPos pos, long worldSeed, StructurePiecesList pieces, CallbackInfoReturnable<StructurePiecesList> cir) {
        MonumentSinker.afterRead(pieces, cir.getReturnValue());
    }
}
