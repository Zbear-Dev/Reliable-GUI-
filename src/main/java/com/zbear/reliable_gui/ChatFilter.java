package com.zbear.reliable_gui;

import com.zbear.reliable_gui.screen.GuiPrefs;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/**
 * Hides chat messages from Reliable GUI, Reliable Remover and Reliable Recipes when "Allow Chat Messages" is off.
 * Messages are recognised by the translation keys those mods use, so other mods' and players' messages are never
 * touched. Hotbar (action bar) notices are left alone; they are not chat.
 */
final class ChatFilter {
    private ChatFilter() {}

    static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (GuiPrefs.chatMessages() || event.isOverlay()) return;
        Component message = event.getMessage();
        if (message != null && isFromReliableMods(message, 0)) event.setCanceled(true);
    }

    private static boolean isFromReliableMods(Component c, int depth) {
        if (c == null || depth > 8) return false;
        ComponentContents contents = c.getContents();
        if (contents instanceof TranslatableContents tr) {
            String key = tr.getKey();
            if (key.contains("reliable_remover") || key.contains("reliable_recipes") || key.contains("reliable_gui")) {
                return true;
            }
            // vanilla "Reloading!" / reload failure, only right after the GUI caused a reload
            if (key.startsWith("commands.reload.") && GuiPrefs.recentGuiAction()) return true;
            for (Object arg : tr.getArgs()) {
                if (arg instanceof Component inner && isFromReliableMods(inner, depth + 1)) return true;
            }
        }
        for (Component sibling : c.getSiblings()) {
            if (isFromReliableMods(sibling, depth + 1)) return true;
        }
        // Reliable Remover's few plain-text messages
        if (depth == 0) {
            String text = c.getString();
            return text.startsWith("Opened Reliable Remover config folder") || text.startsWith("Failed to open config folder");
        }
        return false;
    }
}
