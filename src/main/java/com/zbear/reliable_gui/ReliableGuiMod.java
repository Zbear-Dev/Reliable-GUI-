package com.zbear.reliable_gui;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Fabric common entry point (runs on clients and servers).
 *
 * Since Minecraft 1.21.2 servers no longer send the full recipe list to players. Fabric API can send recipes
 * whose serializers are marked for synchronisation, when both the server and the player have them marked. So
 * Reliable GUI marks every recipe serializer, including ones other mods register later. Installing Reliable GUI
 * on a server is optional: without it there, the Recipes tab only works in single-player.
 */
public final class ReliableGuiMod implements ModInitializer {
    public static final String MOD_ID = "reliable_gui";

    @Override
    public void onInitialize() {
        RegistryEntryAddedCallback.allEntries(BuiltInRegistries.RECIPE_SERIALIZER, entry -> {
            try {
                RecipeSynchronization.synchronizeRecipeSerializer(entry.value());
            } catch (Throwable ignored) {
                // serializers without a network codec can't be synced; skip them
            }
        });
    }
}
