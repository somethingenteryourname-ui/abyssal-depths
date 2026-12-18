package dev.abyssaldepths.entity;

import dev.abyssaldepths.AbyssalDepths;
import dev.abyssaldepths.entity.boss.DrownedWarlordEntity;
import dev.abyssaldepths.entity.boss.ElderLeviathanEntity;
import dev.abyssaldepths.entity.boss.KrakenMatriarchEntity;
import dev.abyssaldepths.entity.boss.MegalodonAlphaEntity;
import dev.abyssaldepths.entity.giant.KrakenEntity;
import dev.abyssaldepths.entity.giant.LeviathanEntity;
import dev.abyssaldepths.entity.giant.MegalodonEntity;
import dev.abyssaldepths.entity.sea.AbyssalSharkEntity;
import dev.abyssaldepths.entity.sea.AnglerfishEntity;
import dev.abyssaldepths.entity.sea.DumboOctopusEntity;
import dev.abyssaldepths.entity.sea.GiantIsopodEntity;
import dev.abyssaldepths.entity.sea.GulperEelEntity;
import dev.abyssaldepths.entity.sea.JellyfishEntity;
import dev.abyssaldepths.entity.sea.LanternfishEntity;
import dev.abyssaldepths.entity.sea.MantaRayEntity;
import dev.abyssaldepths.entity.sea.SnailfishEntity;
import dev.abyssaldepths.entity.sea.VampireSquidEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class ModEntities {
    private ModEntities() {}

    /** Every creature, in creative-tab order. */
    public static final List<EntityType<? extends AbyssCreature>> ALL = new ArrayList<>();

    // ---- sea life
    public static final EntityType<LanternfishEntity> LANTERNFISH = register("lanternfish", LanternfishEntity::new, 0.35F, 0.3F, 6, 3, false, LanternfishEntity::createAttributes);
    public static final EntityType<JellyfishEntity> JELLYFISH = register("jellyfish", JellyfishEntity::new, 0.7F, 1.3F, 8, 3, false, JellyfishEntity::createAttributes);
    public static final EntityType<AnglerfishEntity> ANGLERFISH = register("anglerfish", AnglerfishEntity::new, 0.9F, 0.8F, 8, 3, true, AnglerfishEntity::createAttributes);
    public static final EntityType<GulperEelEntity> GULPER_EEL = register("gulper_eel", GulperEelEntity::new, 0.9F, 0.6F, 8, 2, true, GulperEelEntity::createAttributes);
    public static final EntityType<GiantIsopodEntity> GIANT_ISOPOD = register("giant_isopod", GiantIsopodEntity::new, 1.2F, 0.6F, 8, 3, false, GiantIsopodEntity::createAttributes);
    public static final EntityType<DumboOctopusEntity> DUMBO_OCTOPUS = register("dumbo_octopus", DumboOctopusEntity::new, 0.8F, 0.8F, 8, 3, false, DumboOctopusEntity::createAttributes);
    public static final EntityType<VampireSquidEntity> VAMPIRE_SQUID = register("vampire_squid", VampireSquidEntity::new, 0.9F, 1.0F, 8, 3, false, VampireSquidEntity::createAttributes);
    public static final EntityType<MantaRayEntity> MANTA_RAY = register("manta_ray", MantaRayEntity::new, 2.4F, 0.6F, 10, 2, false, MantaRayEntity::createAttributes);
    public static final EntityType<AbyssalSharkEntity> ABYSSAL_SHARK = register("abyssal_shark", AbyssalSharkEntity::new, 1.3F, 0.9F, 10, 2, true, AbyssalSharkEntity::createAttributes);
    public static final EntityType<SnailfishEntity> SNAILFISH = register("snailfish", SnailfishEntity::new, 0.5F, 0.35F, 6, 3, false, SnailfishEntity::createAttributes);

    // ---- giant sea monsters
    public static final EntityType<MegalodonEntity> MEGALODON = register("megalodon", MegalodonEntity::new, 3.0F, 2.4F, 12, 1, true, MegalodonEntity::createAttributes);
    public static final EntityType<KrakenEntity> KRAKEN = register("kraken", KrakenEntity::new, 4.0F, 4.0F, 12, 1, true, KrakenEntity::createAttributes);
    public static final EntityType<LeviathanEntity> LEVIATHAN = register("leviathan", LeviathanEntity::new, 3.5F, 3.0F, 14, 1, true, LeviathanEntity::createAttributes);

    // ---- structure bosses
    public static final EntityType<DrownedWarlordEntity> DROWNED_WARLORD = register("drowned_warlord", DrownedWarlordEntity::new, 2.0F, 5.4F, 12, 1, true, DrownedWarlordEntity::createAttributes);
    public static final EntityType<MegalodonAlphaEntity> MEGALODON_ALPHA = register("megalodon_alpha", MegalodonAlphaEntity::new, 4.0F, 3.2F, 14, 1, true, MegalodonAlphaEntity::createAttributes);
    public static final EntityType<KrakenMatriarchEntity> KRAKEN_MATRIARCH = register("kraken_matriarch", KrakenMatriarchEntity::new, 5.2F, 5.2F, 14, 1, true, KrakenMatriarchEntity::createAttributes);
    public static final EntityType<ElderLeviathanEntity> ELDER_LEVIATHAN = register("elder_leviathan", ElderLeviathanEntity::new, 4.2F, 3.6F, 16, 1, true, ElderLeviathanEntity::createAttributes);

    private static <T extends AbyssCreature> EntityType<T> register(String name, EntityType.EntityFactory<T> factory, float w, float h,
                                                                   int trackRange, int trackInterval, boolean hostile,
                                                                   Supplier<DefaultAttributeContainer.Builder> attributes) {
        RegistryKey<EntityType<?>> key = RegistryKey.of(RegistryKeys.ENTITY_TYPE, AbyssalDepths.id(name));
        EntityType.Builder<T> b = EntityType.Builder.create(factory, SpawnGroup.MISC)
                .dimensions(w, h)
                .maxTrackingRange(trackRange)
                .trackingTickInterval(trackInterval);
        if (hostile) b = b.notAllowedInPeaceful();
        EntityType<T> type = Registry.register(Registries.ENTITY_TYPE, key, b.build(key));
        FabricDefaultAttributeRegistry.register(type, attributes.get());
        ALL.add(type);
        return type;
    }

    public static void init() {
        AbyssalDepths.LOGGER.info("Abyssal Depths: {} creatures registered", ALL.size());
    }
}
