package com.zbear.reliable_gui;

import com.zbear.reliable_gui.screen.ReliableScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import java.util.function.Supplier;

/** Fabric client entry point: K key, /reliablegui commands, chat filter, and per-tick screen work. */
public final class ReliableGuiClient implements ClientModInitializer {
    private static final int GLFW_KEY_K = 75;

    /** Controls category "Reliable GUI" (label from lang key key.category.reliable_gui.main). */
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("reliable_gui", "main"));

    public static final KeyMapping OPEN_KEY = new KeyMapping("key.reliable_gui.open", GLFW_KEY_K, CATEGORY);

    private static Supplier<Screen> pendingScreen = null;

    /** Opens a screen on the next tick (used by commands, since chat closes after a command runs). */
    static void openLater(Supplier<Screen> screen) {
        pendingScreen = screen;
    }

    @Override
    public void onInitializeClient() {
        KeyMappingHelper.registerKeyMapping(OPEN_KEY);
        ClientTickEvents.END_CLIENT_TICK.register(ReliableGuiClient::onClientTick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> GuiCommands.register(dispatcher));
        ClientReceiveMessageEvents.ALLOW_GAME.register(ChatFilter::allowGameMessage);
    }

    private static void onClientTick(Minecraft mc) {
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
