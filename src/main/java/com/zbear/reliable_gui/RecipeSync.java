package com.zbear.reliable_gui;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side (optional): when Reliable GUI is also installed on a server, ask NeoForge to send every recipe
 * type to players when they join and after /reload, so the Recipes tab can list them. Without this, players
 * on a server only see recipes if another server-side mod requests them. Single-player doesn't need it.
 */
public final class RecipeSync {
    private RecipeSync() {}

    static void onDatapackSync(OnDatapackSyncEvent event) {
        List<RecipeType<?>> types = new ArrayList<>();
        for (RecipeType<?> type : BuiltInRegistries.RECIPE_TYPE) types.add(type);
        event.sendRecipes(types);
    }
}
