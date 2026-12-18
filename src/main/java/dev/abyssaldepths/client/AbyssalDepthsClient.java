package dev.abyssaldepths.client;

import dev.abyssaldepths.AbyssalDepths;
import dev.abyssaldepths.client.model.AbyssModel;
import dev.abyssaldepths.client.model.gen.*;
import dev.abyssaldepths.client.render.AbyssRenderer;
import dev.abyssaldepths.client.render.LeviathanRenderer;
import dev.abyssaldepths.entity.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.entity.model.EntityModelLayer;

public final class AbyssalDepthsClient implements ClientModInitializer {
    private static EntityModelLayer layer(String name, EntityModelLayerRegistry.TexturedModelDataProvider provider) {
        EntityModelLayer l = new EntityModelLayer(AbyssalDepths.id(name), "main");
        EntityModelLayerRegistry.registerModelLayer(l, provider);
        return l;
    }

    @Override
    public void onInitializeClient() {
        EntityModelLayer lantern = layer("lanternfish", LanternfishModel::getTexturedModelData);
        EntityModelLayer jelly = layer("jellyfish", JellyfishModel::getTexturedModelData);
        EntityModelLayer angler = layer("anglerfish", AnglerfishModel::getTexturedModelData);
        EntityModelLayer eel = layer("gulper_eel", GulperEelModel::getTexturedModelData);
        EntityModelLayer isopod = layer("giant_isopod", GiantIsopodModel::getTexturedModelData);
        EntityModelLayer dumbo = layer("dumbo_octopus", DumboOctopusModel::getTexturedModelData);
        EntityModelLayer vampire = layer("vampire_squid", VampireSquidModel::getTexturedModelData);
        EntityModelLayer manta = layer("manta_ray", MantaRayModel::getTexturedModelData);
        EntityModelLayer shark = layer("abyssal_shark", AbyssalSharkModel::getTexturedModelData);
        EntityModelLayer snail = layer("snailfish", SnailfishModel::getTexturedModelData);
        EntityModelLayer mega = layer("megalodon", MegalodonModel::getTexturedModelData);
        EntityModelLayer kraken = layer("kraken", KrakenModel::getTexturedModelData);
        EntityModelLayer levHead = layer("leviathan", LeviathanHeadModel::getTexturedModelData);
        EntityModelLayer levSeg = layer("leviathan_segment", LeviathanSegmentModel::getTexturedModelData);
        EntityModelLayer levTail = layer("leviathan_tail", LeviathanTailModel::getTexturedModelData);
        EntityModelLayer warlord = layer("drowned_warlord", DrownedWarlordModel::getTexturedModelData);

        EntityRendererRegistry.register(ModEntities.LANTERNFISH, c -> new AbyssRenderer<>(c, new LanternfishModel(c.getPart(lantern)), 1.0F, 0.12F, true, true, "lanternfish"));
        EntityRendererRegistry.register(ModEntities.JELLYFISH, c -> new AbyssRenderer<>(c, new JellyfishModel(c.getPart(jelly)), 1.0F, 0.25F, false, true, "jellyfish_pink", "jellyfish_cyan", "jellyfish_amber"));
        EntityRendererRegistry.register(ModEntities.ANGLERFISH, c -> new AbyssRenderer<>(c, new AnglerfishModel(c.getPart(angler)), 1.0F, 0.35F, true, true, "anglerfish"));
        EntityRendererRegistry.register(ModEntities.GULPER_EEL, c -> new AbyssRenderer<>(c, new GulperEelModel(c.getPart(eel)), 1.0F, 0.3F, true, true, "gulper_eel"));
        EntityRendererRegistry.register(ModEntities.GIANT_ISOPOD, c -> new AbyssRenderer<>(c, new GiantIsopodModel(c.getPart(isopod)), 1.0F, 0.6F, false, false, "giant_isopod"));
        EntityRendererRegistry.register(ModEntities.DUMBO_OCTOPUS, c -> new AbyssRenderer<>(c, new DumboOctopusModel(c.getPart(dumbo)), 1.0F, 0.35F, false, false, "dumbo_octopus"));
        EntityRendererRegistry.register(ModEntities.VAMPIRE_SQUID, c -> new AbyssRenderer<>(c, new VampireSquidModel(c.getPart(vampire)), 1.0F, 0.35F, false, true, "vampire_squid"));
        EntityRendererRegistry.register(ModEntities.MANTA_RAY, c -> new AbyssRenderer<>(c, new MantaRayModel(c.getPart(manta)), 1.6F, 1.4F, true, false, "manta_ray"));
        EntityRendererRegistry.register(ModEntities.ABYSSAL_SHARK, c -> new AbyssRenderer<>(c, new AbyssalSharkModel(c.getPart(shark)), 1.0F, 0.6F, true, true, "abyssal_shark"));
        EntityRendererRegistry.register(ModEntities.SNAILFISH, c -> new AbyssRenderer<>(c, new SnailfishModel(c.getPart(snail)), 1.0F, 0.18F, true, false, "snailfish"));
        EntityRendererRegistry.register(ModEntities.MEGALODON, c -> new AbyssRenderer<>(c, new MegalodonModel(c.getPart(mega)), 2.6F, 2.2F, true, false, "megalodon"));
        EntityRendererRegistry.register(ModEntities.MEGALODON_ALPHA, c -> new AbyssRenderer<>(c, new MegalodonModel(c.getPart(mega)), 3.4F, 2.8F, true, true, "megalodon_alpha"));
        EntityRendererRegistry.register(ModEntities.KRAKEN, c -> new AbyssRenderer<>(c, new KrakenModel(c.getPart(kraken)), 2.3F, 2.6F, false, true, "kraken"));
        EntityRendererRegistry.register(ModEntities.KRAKEN_MATRIARCH, c -> new AbyssRenderer<>(c, new KrakenModel(c.getPart(kraken)), 3.0F, 3.2F, false, true, "kraken_matriarch"));
        EntityRendererRegistry.register(ModEntities.LEVIATHAN, c -> new LeviathanRenderer(c, new LeviathanHeadModel(c.getPart(levHead)),
                new LeviathanSegmentModel(c.getPart(levSeg)), new LeviathanTailModel(c.getPart(levTail)), 2.2F, "leviathan"));
        EntityRendererRegistry.register(ModEntities.ELDER_LEVIATHAN, c -> new LeviathanRenderer(c, new LeviathanHeadModel(c.getPart(levHead)),
                new LeviathanSegmentModel(c.getPart(levSeg)), new LeviathanTailModel(c.getPart(levTail)), 2.6F, "elder_leviathan"));
        EntityRendererRegistry.register(ModEntities.DROWNED_WARLORD, c -> new AbyssRenderer<>(c, new DrownedWarlordModel(c.getPart(warlord)), 2.6F, 1.6F, false, true, "drowned_warlord"));
    }
}
