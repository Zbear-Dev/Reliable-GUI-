package com.zbear.reliable_gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeMap;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;

import java.util.Collection;
import java.util.List;

/**
 * Where the Recipes tab gets its recipes from.
 *
 * Since Minecraft 1.21.2 the server no longer sends the full recipe list to players. So:
 * - in single-player, recipes are read from the built-in server (always the full, current list);
 * - on a server, recipes are only known if a server-side mod asked NeoForge to send them. Reliable GUI does
 *   this itself when it is also installed on the server (see {@link RecipeSync}); recipe viewers may too.
 */
public final class ClientRecipes {
    private ClientRecipes() {}

    /** Recipes the server sent through NeoForge's recipe sync (empty when it sent none). */
    private static volatile RecipeMap synced = RecipeMap.EMPTY;

    static void onRecipesReceived(RecipesReceivedEvent event) {
        RecipeMap map = event.getRecipeMap();
        synced = map == null ? RecipeMap.EMPTY : map;
    }

    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        synced = RecipeMap.EMPTY;
    }

    private static IntegratedServer localServer() {
        Minecraft mc = Minecraft.getInstance();
        return mc.hasSingleplayerServer() ? mc.getSingleplayerServer() : null;
    }

    /** True when the recipe list is complete (single-player, or the server sent recipes). */
    public static boolean available() {
        return localServer() != null || !synced.values().isEmpty();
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
        return synced.values();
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
        return synced.byKey(key(id));
    }

    public static Identifier id(RecipeHolder<?> holder) {
        return holder.id().identifier();
    }
}
