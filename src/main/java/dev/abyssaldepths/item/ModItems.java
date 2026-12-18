package dev.abyssaldepths.item;

import dev.abyssaldepths.AbyssalDepths;
import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.ModEntities;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ConsumableComponents;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.item.consume.ApplyEffectsConsumeEffect;
import net.minecraft.item.equipment.ArmorMaterial;
import net.minecraft.item.equipment.EquipmentAssetKeys;
import net.minecraft.item.equipment.EquipmentType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Rarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ModItems {
    private ModItems() {}

    public static final List<Item> ITEMS = new ArrayList<>();
    public static final List<Item> SPAWN_EGGS = new ArrayList<>();

    private static List<Text> lore(String key, int lines) {
        List<Text> out = new ArrayList<>();
        for (int i = 1; i <= lines; i++) {
            out.add(Text.translatable("item.abyssaldepths." + key + ".lore" + i).formatted(i == 1 ? Formatting.AQUA : Formatting.GRAY));
        }
        return out;
    }

    public static final ArmorMaterial CROWN = new ArmorMaterial(37, Map.of(EquipmentType.HELMET, 4), 25,
            SoundEvents.ITEM_ARMOR_EQUIP_GOLD, 2.5F, 0.1F, ItemTags.REPAIRS_GOLD_ARMOR,
            RegistryKey.of(EquipmentAssetKeys.REGISTRY_KEY, AbyssalDepths.id("warlord_crown")));

    // ---- boss and giant drops
    public static final Item ABYSSAL_HEART = register("abyssal_heart", s -> new Item(s.rarity(Rarity.EPIC)
            .component(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)
            .component(DataComponentTypes.LORE, new LoreComponent(lore("abyssal_heart", 2)))));
    public static final Item MEGALODON_TOOTH = register("megalodon_tooth", s -> new Item(s.rarity(Rarity.UNCOMMON)));
    public static final Item KRAKEN_INK = register("kraken_ink", s -> new Item(s.rarity(Rarity.UNCOMMON)));
    public static final Item LEVIATHAN_SCALE = register("leviathan_scale", s -> new Item(s.rarity(Rarity.RARE)));

    /** Eat it before a deep dive: breathe, see and swim fast in the abyss for 10 minutes. */
    public static final Item ABYSSAL_PEARL = register("abyssal_pearl", s -> new Item(s.rarity(Rarity.RARE).maxCount(16)
            .food(new FoodComponent.Builder().nutrition(1).saturationModifier(0.1F).alwaysEdible().build(),
                    ConsumableComponents.food().consumeSeconds(1.0F).consumeEffect(new ApplyEffectsConsumeEffect(List.of(
                            new StatusEffectInstance(StatusEffects.WATER_BREATHING, 12000, 0),
                            new StatusEffectInstance(StatusEffects.NIGHT_VISION, 12000, 0),
                            new StatusEffectInstance(StatusEffects.DOLPHINS_GRACE, 2400, 0)))).build())
            .component(DataComponentTypes.LORE, new LoreComponent(lore("abyssal_pearl", 2)))));

    public static final Item MEGALODON_TOOTH_SWORD = register("megalodon_tooth_sword", s -> new Item(s.rarity(Rarity.EPIC)
            .sword(ToolMaterial.NETHERITE, 4.0F, -2.3F).fireproof()
            .component(DataComponentTypes.LORE, new LoreComponent(lore("megalodon_tooth_sword", 1)))));

    /** Worn: Conduit Power whenever you are under water (breathe, see, mine). */
    public static final Item WARLORD_CROWN = register("warlord_crown", s -> new Item(s.rarity(Rarity.EPIC)
            .armor(CROWN, EquipmentType.HELMET)
            .component(DataComponentTypes.LORE, new LoreComponent(lore("warlord_crown", 2)))));

    private static Item register(String name, Function<Item.Settings, Item> factory) {
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, AbyssalDepths.id(name));
        Item item = Registry.register(Registries.ITEM, key, factory.apply(new Item.Settings().registryKey(key)));
        ITEMS.add(item);
        return item;
    }

    private static Item egg(EntityType<?> type) {
        String name = Registries.ENTITY_TYPE.getId(type).getPath() + "_spawn_egg";
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, AbyssalDepths.id(name));
        Item item = Registry.register(Registries.ITEM, key, new SpawnEggItem(new Item.Settings().registryKey(key).spawnEgg(type)));
        SPAWN_EGGS.add(item);
        return item;
    }

    public static void init() {
        for (EntityType<? extends AbyssCreature> type : ModEntities.ALL) {
            egg(type);
        }

        Registry.register(Registries.ITEM_GROUP, AbyssalDepths.id("abyssal_depths"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.abyssaldepths"))
                .icon(() -> new ItemStack(ABYSSAL_HEART))
                .entries((context, entries) -> {
                    for (Item item : ITEMS) entries.add(item);
                    for (Item item : SPAWN_EGGS) entries.add(item);
                })
                .build());
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> {
            for (Item item : SPAWN_EGGS) entries.add(item);
        });

        // The Warlord's Crown gives Conduit Power while you are under water.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 != 0) return;
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (p.getEquippedStack(EquipmentSlot.HEAD).isOf(WARLORD_CROWN) && p.isSubmergedInWater()) {
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.CONDUIT_POWER, 260, 0, true, true));
                }
            }
        });
    }
}
