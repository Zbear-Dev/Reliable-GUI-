package com.zbear.reliable_gui;

import com.zbear.reliable_gui.screen.ReliableScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.function.Supplier;

/** Fabric client entry point: K key, /reliablegui commands, chat filter, and per-tick screen work. */
public final class ReliableGuiClient implements ClientModInitializer {
    public static final String MOD_ID = "reliable_gui";
    private static final int GLFW_KEY_K = 75;

    public static final KeyMapping OPEN_KEY = new KeyMapping(
            "key.reliable_gui.open", InputConstants.Type.KEYSYM, GLFW_KEY_K, "key.categories.reliable_gui");

    private static Supplier<Screen> pendingScreen = null;

    /** Opens a screen on the next tick (used by commands, since chat closes after a command runs). */
    static void openLater(Supplier<Screen> screen) {
        pendingScreen = screen;
    }

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(OPEN_KEY);
        ClientTickEvents.END_CLIENT_TICK.register(ReliableGuiClient::onClientTick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> GuiCommands.register(dispatcher));
        ClientReceiveMessageEvents.ALLOW_GAME.register(ChatFilter::allowGameMessage);
    }

    private static void onClientTick(Minecraft mc) {
        boolean open = false;
        while (OPEN_KEY.consumeClick()) {
            open = true;
        }
        if (open && mc.player != null && mc.screen == null) {
            mc.setScreen(new ReliableScreen(null, true)); // in-world: classic look
        }
        if (pendingScreen != null && mc.screen == null) {
            Supplier<Screen> s = pendingScreen;
            pendingScreen = null;
            if (mc.player != null) mc.setScreen(s.get());
        }
        if (mc.screen instanceof ReliableScreen screen) {
            screen.tickGui();
        }
    }
}
