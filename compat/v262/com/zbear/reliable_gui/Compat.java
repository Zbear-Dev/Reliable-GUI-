package com.zbear.reliable_gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Version-specific bits (26.2+: the current screen moved to Minecraft.gui). */
public final class Compat {
    private Compat() {}

    public static Screen currentScreen() {
        Minecraft mc = Minecraft.getInstance();
        return mc.gui.screen();
    }

    public static void setScreen(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(screen);
    }
}
