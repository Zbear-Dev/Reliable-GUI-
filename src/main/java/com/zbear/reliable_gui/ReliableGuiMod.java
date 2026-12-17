package com.zbear.reliable_gui;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Reliable GUI: an in-game editor for Reliable Remover and Reliable Recipes.
 * Mainly client-side. On a server it only asks NeoForge to send recipe lists to players (see RecipeSync),
 * so the Recipes tab works in multiplayer; installing it on a server is optional.
 */
@Mod(ReliableGuiMod.MOD_ID)
public class ReliableGuiMod {
    public static final String MOD_ID = "reliable_gui";

    public ReliableGuiMod(IEventBus modBus, ModContainer container) {
        // optional server part: ask NeoForge to send recipes to players (see RecipeSync)
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(RecipeSync::onDatapackSync);
        if (FMLEnvironment.getDist().isClient()) {
            ReliableGuiClient.init(modBus);
        }
    }
}
