package com.zbear.reliable_gui;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.zbear.reliable_gui.screen.ReliableScreen;

/** Mod Menu: the Config button of Reliable GUI opens the config-screen version of the GUI. */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ReliableScreen::new;
    }
}
