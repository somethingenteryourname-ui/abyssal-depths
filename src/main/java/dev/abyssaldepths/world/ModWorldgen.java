package dev.abyssaldepths.world;

import dev.abyssaldepths.AbyssalDepths;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.feature.PlacedFeature;

/** Adds the deep-zone ores and the abyssal sea floor decorations to the overworld. */
public final class ModWorldgen {
    private ModWorldgen() {}

    private static RegistryKey<PlacedFeature> key(String name) {
        return RegistryKey.of(RegistryKeys.PLACED_FEATURE, AbyssalDepths.id(name));
    }

    public static void init() {
        String[] ores = {"deep_ore_diamond", "deep_ore_diamond_buried", "deep_ore_diamond_large", "deep_ore_gold", "deep_ore_redstone",
                "deep_ore_lapis", "deep_ore_iron", "deep_ore_tuff", "deep_ore_smooth_basalt"};
        for (String ore : ores) {
            BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Feature.UNDERGROUND_ORES, key(ore));
        }
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Feature.LOCAL_MODIFICATIONS, key("deep_geode"));
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Feature.UNDERGROUND_STRUCTURES, key("deep_monster_room"));

        // the abyssal sea floor: lights, vents, bones
        BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_OCEAN), GenerationStep.Feature.LOCAL_MODIFICATIONS, key("abyss_floor_tuff"));
        BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_OCEAN), GenerationStep.Feature.LOCAL_MODIFICATIONS, key("abyss_vent_field"));
        BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_OCEAN), GenerationStep.Feature.UNDERGROUND_STRUCTURES, key("abyss_whale_fall"));
        BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_OCEAN), GenerationStep.Feature.VEGETAL_DECORATION, key("abyss_sea_pickles"));
        BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_OCEAN), GenerationStep.Feature.VEGETAL_DECORATION, key("abyss_glow_lichen"));
    }
}
