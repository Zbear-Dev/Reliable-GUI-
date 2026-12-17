package com.zbear.reliable_gui;

import net.fabricmc.fabric.api.recipe.v1.FabricRecipeAccess;
import net.fabricmc.fabric.api.recipe.v1.sync.SynchronizedRecipes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.Collection;
import java.util.List;

/**
 * Where the Recipes tab gets its recipes from (Fabric).
 *
 * Since Minecraft 1.21.2 the server no longer sends the full recipe list to players. So:
 * - in single-player, recipes are read from the built-in server (always the full, current list);
 * - on a server, recipes are only known if they were synced through Fabric API's recipe sync, which happens when
 *   Reliable GUI (or another mod marking the same recipe serializers) is also installed on the server.
 */
public final class ClientRecipes {
    private ClientRecipes() {}

    private static IntegratedServer localServer() {
        Minecraft mc = Minecraft.getInstance();
        return mc.hasSingleplayerServer() ? mc.getSingleplayerServer() : null;
    }

    /** Recipes synced by Fabric API for the current connection, or null when there are none. */
    private static SynchronizedRecipes synced() {
        try {
            ClientPacketListener conn = Minecraft.getInstance().getConnection();
            if (conn == null) return null;
            Object access = conn.recipes();
            return access instanceof FabricRecipeAccess fabric ? fabric.getSynchronizedRecipes() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** True when the recipe list is complete (single-player, or the server synced recipes). */
    public static boolean available() {
        if (localServer() != null) return true;
        SynchronizedRecipes s = synced();
        return s != null && !s.recipes().isEmpty();
    }

    /** True in single-player, where recipes come straight from the built-in server. */
    public static boolean fromLocalServer() {
        return localServer() != null;
    }

    /**
     * All known recipes. The returned collection's identity changes when the recipe list is replaced
     * (reload, recipe added or deleted), which the screen uses to know when to rebuild its cache.
     */
    public static Collection<RecipeHolder<?>> all() {
        IntegratedServer server = localServer();
        if (server != null) {
            try {
                return server.getRecipeManager().getRecipes();
            } catch (Throwable t) {
                return List.of();
            }
        }
        SynchronizedRecipes s = synced();
        return s == null ? List.of() : s.recipes();
    }

    public static ResourceKey<Recipe<?>> key(Identifier id) {
        return ResourceKey.create(Registries.RECIPE, id);
    }

    public static RecipeHolder<?> byId(Identifier id) {
        IntegratedServer server = localServer();
        if (server != null) {
            try {
                return server.getRecipeManager().byKey(key(id)).orElse(null);
            } catch (Throwable t) {
                return null;
            }
        }
        SynchronizedRecipes s = synced();
        return s == null ? null : s.get(key(id));
    }

    public static Identifier id(RecipeHolder<?> holder) {
        return holder.id().identifier();
    }
}
