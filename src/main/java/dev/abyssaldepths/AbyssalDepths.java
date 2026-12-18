package dev.abyssaldepths;

import dev.abyssaldepths.entity.ModEntities;
import dev.abyssaldepths.item.ModItems;
import dev.abyssaldepths.world.DeepSpawner;
import dev.abyssaldepths.world.ModWorldgen;
import dev.abyssaldepths.world.RetroFill;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AbyssalDepths implements ModInitializer {
    public static final String MOD_ID = "abyssaldepths";
    public static final Logger LOGGER = LoggerFactory.getLogger("Abyssal Depths");

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModEntities.init();
        ModItems.init();
        ModWorldgen.init();
        DeepSpawner.init();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> RetroFill.resetCount());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            int n = RetroFill.count();
            if (n > 0) LOGGER.info("Abyssal Depths: {} chunk(s) from before the mod got their deep foundation this session.", n);
        });
        LOGGER.info("Abyssal Depths loaded: the world now goes down to y {}.", DeepWorld.NEW_BOTTOM);
    }
}
