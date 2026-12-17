package com.zbear.reliable_gui.screen;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reliable GUI's own settings, kept between game sessions in config/reliable_gui.properties. */
public final class GuiPrefs {
    // choices
    static final float[] WINDOW_SIZES = {1.0f, 0.9f, 0.8f, 0.7f, 0.6f};
    static final String[] WINDOW_SIZE_NAMES = {"100%", "90%", "80%", "70%", "60%"};
    /** Same sizes from smallest to largest, for the slider (60% at the left, 100% at the right). */
    static final String[] WINDOW_SIZE_NAMES_ASC = {"60%", "70%", "80%", "90%", "100%"};
    static final String[] ICON_SIZE_NAMES = {"1x", "1.5x", "2x", "2.5x", "3x"};
    static final String[] RECIPE_VIEW_NAMES = {"Row", "Grid"};
    /** Scroll speed: 1 to 10 rows per mouse-wheel notch (index 0..9). */
    static final int[] SCROLL_ROWS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
    static final String[] SCROLL_NAMES = {"1 row", "2 rows", "3 rows", "4 rows", "5 rows",
            "6 rows", "7 rows", "8 rows", "9 rows", "10 rows"};
    static final String[] GUI_STYLE_NAMES = {"Creative", "Config"};
    static final String[] TAB_STYLE_NAMES = {"Text", "Icons"};
    /** How removed items are marked: a white X over a red tint, or a small red X badge in the corner. */
    static final String[] REMOVED_MARK_NAMES = {"X", "Badge"};

    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();
    static {
        DEFAULTS.put("guiStyle", "0");        // 0 = creative inventory look, 1 = Config-button look
        DEFAULTS.put("tabIcons", "false");     // true = chest / book / cog icons instead of tab names
        DEFAULTS.put("windowSize", "2");      // index into WINDOW_SIZES: 2 = 80% by default
        DEFAULTS.put("iconScale", "0");       // index into ICON_SIZE_NAMES
        DEFAULTS.put("recipeGrid", "true");   // recipes open in the 3x3 grid view by default
        DEFAULTS.put("scrollSpeed", "1");     // index into SCROLL_ROWS (2 rows)
        DEFAULTS.put("blurBackground", "true");
        DEFAULTS.put("rememberTab", "true");
        DEFAULTS.put("confirmDelete", "true");
        DEFAULTS.put("guiTooltips", "false");  // tooltips that explain settings and buttons; off by default
        DEFAULTS.put("itemTooltips", "true");  // item / recipe / ingredient tooltips; on by default
        DEFAULTS.put("chatMessages", "true");  // false = hide chat messages from Reliable GUI / Remover / Recipes
        DEFAULTS.put("gridLines", "true");
        DEFAULTS.put("removedMark", "0");    // index into REMOVED_MARK_NAMES: 0 = white X (default)     // Config style, grid view: faint lines between crafting cells
    }

    private static final Map<String, String> VALUES = new LinkedHashMap<>(DEFAULTS);
    private static boolean loaded = false;

    private GuiPrefs() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("reliable_gui.properties");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String l = line.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                int eq = l.indexOf('=');
                if (eq <= 0) continue;
                String key = l.substring(0, eq).trim();
                if (DEFAULTS.containsKey(key)) VALUES.put(key, l.substring(eq + 1).trim());
            }
        } catch (Exception ignored) {}
    }

    private static void save() {
        StringBuilder sb = new StringBuilder("# Reliable GUI settings (also editable in the in-world Settings tab)\n");
        for (Map.Entry<String, String> e : VALUES.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        try {
            Files.writeString(file(), sb.toString(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    private static int getIndex(String key, int count) {
        load();
        try {
            int v = Integer.parseInt(VALUES.get(key));
            if (v >= 0 && v < count) return v;
        } catch (Exception ignored) {}
        return Integer.parseInt(DEFAULTS.get(key));
    }

    private static void setIndex(String key, int value, int count) {
        load();
        VALUES.put(key, String.valueOf(Math.max(0, Math.min(count - 1, value))));
        save();
    }

    private static boolean getBool(String key) {
        load();
        return "true".equalsIgnoreCase(VALUES.get(key));
    }

    private static void setBool(String key, boolean value) {
        load();
        VALUES.put(key, String.valueOf(value));
        save();
    }

    static int guiStyleIndex() { return getIndex("guiStyle", GUI_STYLE_NAMES.length); }
    static void setGuiStyleIndex(int i) { setIndex("guiStyle", i, GUI_STYLE_NAMES.length); }

    static int removedMarkIndex() { return getIndex("removedMark", REMOVED_MARK_NAMES.length); }
    static void setRemovedMarkIndex(int i) { setIndex("removedMark", i, REMOVED_MARK_NAMES.length); }

    static boolean tabIcons() { return getBool("tabIcons"); }
    static void setTabIcons(boolean v) { setBool("tabIcons", v); }

    static int windowSizeIndex() { return getIndex("windowSize", WINDOW_SIZES.length); }
    static void setWindowSizeIndex(int i) { setIndex("windowSize", i, WINDOW_SIZES.length); }
    /** Slider position (0 = 60% ... 4 = 100%); the saved value keeps its original order. */
    static int windowSizeSliderIndex() { return WINDOW_SIZES.length - 1 - windowSizeIndex(); }
    static void setWindowSizeSliderIndex(int i) { setWindowSizeIndex(WINDOW_SIZES.length - 1 - i); }

    static int iconScaleIndex() { return getIndex("iconScale", ICON_SIZE_NAMES.length); }
    static void setIconScaleIndex(int i) { setIndex("iconScale", i, ICON_SIZE_NAMES.length); }

    static boolean recipeGrid() { return getBool("recipeGrid"); }
    static void setRecipeGrid(boolean v) { setBool("recipeGrid", v); }

    static int scrollSpeedIndex() { return getIndex("scrollSpeed", SCROLL_ROWS.length); }
    static void setScrollSpeedIndex(int i) { setIndex("scrollSpeed", i, SCROLL_ROWS.length); }
    static int scrollRows() { return SCROLL_ROWS[scrollSpeedIndex()]; }

    static boolean blurBackground() { return getBool("blurBackground"); }
    static void setBlurBackground(boolean v) { setBool("blurBackground", v); }

    static boolean rememberTab() { return getBool("rememberTab"); }
    static void setRememberTab(boolean v) { setBool("rememberTab", v); }

    static boolean confirmDelete() { return getBool("confirmDelete"); }
    static void setConfirmDelete(boolean v) { setBool("confirmDelete", v); }

    static boolean gridLines() { return getBool("gridLines"); }
    static void setGridLines(boolean v) { setBool("gridLines", v); }

    public static boolean chatMessages() { return getBool("chatMessages"); }
    static void setChatMessages(boolean v) { setBool("chatMessages", v); }

    /** Time of the last action sent from the GUI or a /reliablegui command (used to hide the /reload notice it causes). */
    private static volatile long lastGuiAction = 0;
    public static void noteGuiAction() { lastGuiAction = System.currentTimeMillis(); }
    public static boolean recentGuiAction() { return System.currentTimeMillis() - lastGuiAction < 15000; }

    static boolean guiTooltips() { return getBool("guiTooltips"); }
    static void setGuiTooltips(boolean v) { setBool("guiTooltips", v); }

    static boolean itemTooltips() { return getBool("itemTooltips"); }
    static void setItemTooltips(boolean v) { setBool("itemTooltips", v); }
}
