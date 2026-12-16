package com.zbear.reliable_gui;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Reliable GUI: an in-game editor for Reliable Remover and Reliable Recipes.
 * Client-only; does nothing when loaded on a dedicated server.
 */
@Mod(ReliableGuiMod.MOD_ID)
public class ReliableGuiMod {
    public static final String MOD_ID = "reliable_gui";

    public ReliableGuiMod(IEventBus modBus, ModContainer container) {
        if (FMLEnvironment.dist.isClient()) {
            ReliableGuiClient.init(modBus);
        }
    }
}
