package com.zbear.reliable_gui.screen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Drawing helpers in the style of the vanilla 1.21 option screens (as seen in Iris' shader pack screen):
 * dark translucent buttons with a light grey 1px outline, white shadowed text, grey italic captions,
 * and two-tone header/footer separator lines over the blurred world.
 */
final class Ui {
    static final int WHITE = 0xFFFFFFFF;
    static final int GREY = 0xFFA0A0A0;
    static final int DARK_GREY = 0xFF707070;
    static final int RED = 0xFFFF6B6B;
    static final int GREEN = 0xFF7CE38B;
    static final int GOLD = 0xFFFFC15A;

    static final int BTN_FILL = 0xA0000000;
    static final int BTN_FILL_HOVER = 0xB0202020;
    static final int BTN_FILL_ACTIVE = 0xB0383838;
    static final int BTN_BORDER = 0xFFA0A0A0;
    static final int BTN_BORDER_HOVER = 0xFFFFFFFF;
    static final int BTN_BORDER_DISABLED = 0xFF4A4A4A;

    private Ui() {}

    static Font font() {
        return Minecraft.getInstance().font;
    }

    // All text uses Minecraft's default font.
    static MutableComponent text(String s) {
        return Component.literal(s);
    }

    static MutableComponent bold(String s) {
        return Component.literal(s).withStyle(ChatFormatting.BOLD);
    }

    static MutableComponent italic(String s) {
        return Component.literal(s).withStyle(ChatFormatting.ITALIC);
    }

    static int width(Component c) {
        return font().width(c);
    }

    /** Plain-text widths and shortened strings are cached: they are asked for every frame. */
    private static final Map<String, Integer> WIDTH_CACHE = new HashMap<>();
    private static final Map<String, String> CLIP_CACHE = new HashMap<>();
    private static final int CACHE_LIMIT = 4096;

    static void clearCaches() {
        WIDTH_CACHE.clear();
        CLIP_CACHE.clear();
    }

    static int width(String s) {
        Integer cached = WIDTH_CACHE.get(s);
        if (cached != null) return cached;
        if (WIDTH_CACHE.size() > CACHE_LIMIT) WIDTH_CACHE.clear();
        int w = width(text(s));
        WIDTH_CACHE.put(s, w);
        return w;
    }

    /** Shortens a string with "..." so it fits in maxW pixels. */
    static String clip(String s, int maxW) {
        if (width(s) <= maxW) return s;
        String key = maxW + "\u0000" + s;
        String cached = CLIP_CACHE.get(key);
        if (cached != null) return cached;
        if (CLIP_CACHE.size() > CACHE_LIMIT) CLIP_CACHE.clear();
        // binary search for the longest prefix that fits with "..." (instead of trimming one letter at a time)
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (width(s.substring(0, mid) + "...") <= maxW) lo = mid;
            else hi = mid - 1;
        }
        String out = s.substring(0, lo) + "...";
        CLIP_CACHE.put(key, out);
        return out;
    }

    static void draw(GuiGraphicsExtractor g, Component c, int x, int y, int color) {
        g.text(font(), c, x, y, color, true);
    }

    static void draw(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        draw(g, text(s), x, y, color);
    }

    /** No drop shadow (used by the classic in-world look). */
    static void drawFlat(GuiGraphicsExtractor g, Component c, int x, int y, int color) {
        g.text(font(), c, x, y, color, false);
    }

    static void drawFlat(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        g.text(font(), text(s), x, y, color, false);
    }

    static void drawCentered(GuiGraphicsExtractor g, Component c, int cx, int y, int color) {
        draw(g, c, cx - width(c) / 2, y, color);
    }

    static void drawCentered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
        drawCentered(g, text(s), cx, y, color);
    }

    static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + 1, c);
        g.fill(x, y + h - 1, x + w, y + h, c);
        g.fill(x, y + 1, x + 1, y + h - 1, c);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, c);
    }

    /** Vanilla-style separator: a light line with a dark line under it, full screen width. */
    static void headerSeparator(GuiGraphicsExtractor g, int width, int y) {
        g.fill(0, y, width, y + 1, 0x99FFFFFF);
        g.fill(0, y + 1, width, y + 2, 0xBF000000);
    }

    static void footerSeparator(GuiGraphicsExtractor g, int width, int y) {
        g.fill(0, y, width, y + 1, 0xBF000000);
        g.fill(0, y + 1, width, y + 2, 0x99FFFFFF);
    }

    /** Draws a button and returns whether the mouse is over it. */
    static boolean button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my,
                          boolean enabled, boolean selected, int textColor) {
        boolean hover = enabled && in(mx, my, x, y, w, h);
        int fill = selected ? BTN_FILL_ACTIVE : (hover ? BTN_FILL_HOVER : BTN_FILL);
        int border = !enabled ? BTN_BORDER_DISABLED : (hover || selected ? BTN_BORDER_HOVER : BTN_BORDER);
        g.fill(x, y, x + w, y + h, fill);
        outline(g, x, y, w, h, border);
        String shown = clip(label, w - 8);
        drawCentered(g, shown, x + w / 2, y + (h - 8) / 2, enabled ? textColor : DARK_GREY);
        return hover;
    }

    static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static List<String> wrapLines(String text, int maxW) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (width(candidate) > maxW && !line.isEmpty()) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }
}
