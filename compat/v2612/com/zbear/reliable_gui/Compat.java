package com.zbear.reliable_gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Version-specific bits (26.1.x: the current screen lives on Minecraft). */
public final class Compat {
    private Compat() {}

    public static Screen currentScreen() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen;
    }

    public static void setScreen(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(screen);
    }
}
