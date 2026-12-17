package com.zbear.reliable_gui;

import com.zbear.reliable_gui.screen.ReliableScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Supplier;

public final class ReliableGuiClient {
    private static final int GLFW_KEY_K = 75;

    /** Controls category "Reliable GUI" (label from lang key key.category.reliable_gui.main). */
    private static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("reliable_gui", "main"));

    public static final KeyMapping OPEN_KEY = new KeyMapping(
            "key.reliable_gui.open", GLFW_KEY_K, CATEGORY);

    private static Supplier<Screen> pendingScreen = null;

    /** Opens a screen on the next tick (used by commands, since chat closes after a command runs). */
    static void openLater(Supplier<Screen> screen) {
        pendingScreen = screen;
    }

    private ReliableGuiClient() {}

    static void init(IEventBus modBus) {
        modBus.addListener(ReliableGuiClient::onRegisterKeys);
        modBus.addListener(ReliableGuiClient::onClientSetup);
        NeoForge.EVENT_BUS.addListener(ReliableGuiClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(ReliableGuiClient::onRegisterClientCommands);
        NeoForge.EVENT_BUS.addListener(ChatFilter::onSystemChat);
        NeoForge.EVENT_BUS.addListener(ClientRecipes::onRecipesReceived);
        NeoForge.EVENT_BUS.addListener(ClientRecipes::onLoggingOut);
    }

    /**
     * Makes the "Config" button of Reliable GUI, Reliable Remover and Reliable Recipes in the Mods list open this GUI.
     * Runs after every mod's constructor, so it replaces Reliable Remover's own YACL screen if present.
     */
    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (String modId : new String[]{"reliable_gui", "reliable_remover", "reliable_recipes"}) {
                ModList.get().getModContainerById(modId).ifPresent(container ->
                        container.registerExtensionPoint(IConfigScreenFactory.class,
                                (IConfigScreenFactory) (mod, parent) -> new ReliableScreen(parent)));
            }
        });
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(OPEN_KEY);
    }

    private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        GuiCommands.register(event.getDispatcher());
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean open = false;
        while (OPEN_KEY.consumeClick()) {
            open = true;
        }
        if (open && mc.player != null && Compat.currentScreen() == null) {
            Compat.setScreen(new ReliableScreen(null, true)); // in-world: classic look
        }
        if (pendingScreen != null && Compat.currentScreen() == null) {
            Supplier<Screen> s = pendingScreen;
            pendingScreen = null;
            if (mc.player != null) Compat.setScreen(s.get());
        }
        if (Compat.currentScreen() instanceof ReliableScreen screen) {
            screen.tickGui();
        }
    }
}
