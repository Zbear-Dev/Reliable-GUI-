package com.zbear.reliable_gui.screen;

import com.evandev.reliable_recipes.client.RecipeDeletionRequests;
import com.evandev.reliable_remover.api.ReliableRemoverAPI;
import com.evandev.reliable_remover.client.ServerCommands;
import com.evandev.reliable_remover.config.RuleManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.item.crafting.display.StonecutterRecipeDisplay;
import net.minecraft.util.context.ContextMap;
import net.minecraft.server.permissions.Permissions;
import com.zbear.reliable_gui.ClientRecipes;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import static com.zbear.reliable_gui.screen.Ui.in;

/**
 * Reliable GUI: Items (Reliable Remover), Recipes (Reliable Recipes) and Settings (both),
 * styled like the vanilla 1.21 option screens: blurred world, header/footer separators,
 * dark translucent outlined buttons and white shadowed text.
 */
public class ReliableScreen extends Screen {

    private static final int SLOT = 18;
    private static final int ROW_H = 22;
    private static final int BTN_H = 20;

    private enum Tab { ITEMS("Items"), RECIPES("Recipes"), SETTINGS("Settings");
        final String label; Tab(String l) { label = l; } }
    private enum ItemFilter { ALL("All items"), REMOVED("Removed"), AVAILABLE("Available");
        final String label; ItemFilter(String l) { label = l; } }

    private static Tab lastTab = Tab.ITEMS;
    private static ItemFilter lastItemFilter = ItemFilter.ALL;
    private static final List<DeletedRecipe> DELETED_RECIPES = new ArrayList<>();

    private final Screen parent;
    /** true = the original in-world look (K key); false = the vanilla options look (Mods list Config button). */
    private final boolean classic;
    private Tab tab = lastTab;
    private ItemFilter itemFilter = lastItemFilter;
    private boolean showDeletedRecipes = false;

    private final TextField itemSearch = new TextField("Search items... (@mod filters by mod)");
    private final TextField recipeSearch = new TextField("Search recipes... (@mod, id, output, type)");

    /**
     * The item list is built once and reused every time the window opens. It is rebuilt only if the
     * game language changed (item names are translated), detected by a cheap probe string.
     */
    private static List<ItemEntry> CACHED_ITEMS = null;
    private static String CACHED_ITEMS_LANG = null;
    /** Items that couldn't be made into stacks in the last build (in 26.x item data only exists in a world). */
    private static int itemBuildFailures = 0;
    /** Last finished rule-file scan, shown straight away when the window reopens. */
    private static Set<String> CACHED_RULE_HIDDEN = null;

    private List<ItemEntry> allItems = new ArrayList<>();
    private final List<ItemEntry> visibleItems = new ArrayList<>();
    private Set<String> blacklist = new HashSet<>();
    private Set<String> ruleHidden = new HashSet<>();
    private final Map<String, Boolean> pendingItems = new LinkedHashMap<>();
    private final Map<String, Long> pendingItemTimes = new LinkedHashMap<>();
    private boolean canRemoveItems = false;
    private boolean ruleScanNeeded = false;

    /**
     * The recipe list is built the first time the Recipes tab is shown and reused across opens.
     * It is rebuilt only when the game's recipe collection changes (new world, /reload, deletion, restore).
     */
    private static List<RecipeEntry> CACHED_RECIPES = new ArrayList<>();
    private static Set<String> CACHED_RECIPE_IDS = new HashSet<>();
    private static Object CACHED_RECIPE_SOURCE = null;
    private static int CACHED_RECIPE_COUNT = -1;

    private List<RecipeEntry> allRecipes = CACHED_RECIPES;
    private final List<RecipeEntry> visibleRecipes = new ArrayList<>();
    /** False until this window has filled visibleRecipes once (a new window reuses the cached list). */
    private boolean recipesFiltered = false;
    private String armedRecipe = null;
    private long armedAt = 0;

    private final List<Toggle> removerToggles = new ArrayList<>();
    private final List<Toggle> recipeToggles = new ArrayList<>();

    private int itemScroll = 0;
    private int recipeScroll = 0;
    private int settingsScroll = 0;
    private int tickCount = 0;

    private String status = "";
    private int statusColor = Ui.WHITE;
    private long statusAt = 0;

    private final List<Hit> hits = new ArrayList<>();
    private List<Component> tooltip = null;
    private int tooltipX, tooltipY;

    public ReliableScreen() {
        this(null);
    }

    /** @param parent screen to return to on close (e.g. the Mods list), or null for the game. */
    public ReliableScreen(Screen parent) {
        this(parent, false);
    }

    public ReliableScreen(Screen parent, boolean classic) {
        this(parent, classic, null);
    }

    /** @param startTab "items", "recipes" or "settings"; null keeps the last tab used. */
    public ReliableScreen(Screen parent, boolean classic, String startTab) {
        super(Component.literal("Reliable GUI"));
        this.parent = parent;
        this.classic = classic;
        if (startTab == null && !GuiPrefs.rememberTab()) {
            tab = Tab.ITEMS;
        }
        if (startTab != null) {
            for (Tab t : Tab.values()) {
                if (t.name().equalsIgnoreCase(startTab)) {
                    tab = t;
                    lastTab = t;
                }
            }
        }
        buildToggles();
        buildGuiOptions();
    }

    // ---------------------------------------------------------------- hooks for /reliablegui commands

    /** Records a recipe deleted by command so it shows under "Deleted this session" with a Restore button. */
    public static void noteRecipeDeleted(Identifier id, RecipeHolder<?> holder) {
        try {
            RecipeEntry entry = holder != null ? RecipeEntry.of(holder, displayContext()) : RecipeEntry.unknown(id.toString());
            DELETED_RECIPES.removeIf(d -> d.id.equals(entry.id));
            DELETED_RECIPES.add(0, new DeletedRecipe(entry));
        } catch (Throwable ignored) {}
    }

    public static void noteRecipeRestoring(String id) {
        for (DeletedRecipe d : DELETED_RECIPES) {
            if (d.id.equals(id)) {
                d.restoring = true;
                d.at = System.currentTimeMillis();
            }
        }
    }

    public static List<String> deletedRecipeIds() {
        List<String> ids = new ArrayList<>();
        for (DeletedRecipe d : DELETED_RECIPES) ids.add(d.id);
        return ids;
    }

    // ================================================================ lifecycle

    /** Scale of the in-world window from the Window Size setting (1 for the Config-button look). */
    private float uiScale() {
        return classic ? GuiPrefs.WINDOW_SIZES[GuiPrefs.windowSizeIndex()] : 1f;
    }

    /** Converts a real mouse position into the window's full-size layout coordinates. */
    private double toLayoutX(double mx) {
        return (mx - width / 2.0) / uiScale() + width / 2.0;
    }

    private double toLayoutY(double my) {
        return (my - height / 2.0) / uiScale() + height / 2.0;
    }

    private static boolean online() {
        return Minecraft.getInstance().getConnection() != null;
    }

    @Override
    protected void init() {
        Ui.clearCaches(); // fonts or language may have changed since the last open
        TR_CACHE.clear();
        String langProbe = tr("item.minecraft.stone");
        if (CACHED_ITEMS == null || !langProbe.equals(CACHED_ITEMS_LANG)) {
            buildItems();
            // only keep a complete list; one built where items couldn't be loaded is rebuilt next time
            CACHED_ITEMS = itemBuildFailures == 0 ? allItems : null;
            CACHED_ITEMS_LANG = langProbe;
        } else {
            allItems = CACHED_ITEMS;
        }
        if (CACHED_RULE_HIDDEN != null) ruleHidden = new HashSet<>(CACHED_RULE_HIDDEN);
        refreshItemState();
        if (CACHED_RULE_HIDDEN == null) scanAllRulesNow(); // first open this session: show correct state at once
        refilterItems();
        if (tab == Tab.RECIPES) ensureRecipes();
    }

    @Override
    public boolean isPauseScreen() {
        // In single-player a paused server would not process the remove/restore commands.
        return false;
    }

    @Override
    public void onClose() {
        lastTab = tab;
        lastItemFilter = itemFilter;
        com.zbear.reliable_gui.Compat.setScreen(parent);
    }

    /** Called every client tick while this screen is open. Work is only done for the tab on screen. */
    public void tickGui() {
        tickCount++;
        if (tab == Tab.ITEMS) scanRulesStep();
        if (tickCount % 10 == 0) {
            refreshItemState();
            if (tab == Tab.RECIPES) {
                ensureRecipes();
                reconcileDeleted(CACHED_RECIPE_IDS);
            }
        }
    }

    // ================================================================ data: items

    private void buildItems() {
        allItems = new ArrayList<>();
        itemBuildFailures = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            Identifier key = BuiltInRegistries.ITEM.getKey(item);
            if (key == null) continue;
            String id = key.toString();
            if (id.equals("minecraft:air")) continue;
            ItemStack stack;
            try {
                stack = item.getDefaultInstance();
            } catch (Throwable t) {
                itemBuildFailures++; // item data isn't loaded yet (outside a world)
                continue;
            }
            if (stack == null || stack.isEmpty()) continue;
            allItems.add(new ItemEntry(stack, id, key.getNamespace(), safeName(stack, id)));
        }
    }

    /** The blacklist as the game currently sees it (live rules in a world, the config file otherwise). */
    private static List<String> readBlacklist() {
        try {
            if (online()) return RuleManager.getBlacklistedItems();
            return rem().blacklistedItems;
        } catch (Throwable t) {
            return null;
        }
    }

    /** How many items are checked against the rule files per tick (spreads the work out). */
    private static final int RULE_SCAN_PER_TICK = 256;
    private int ruleScanCursor = 0;
    private Set<String> ruleScanResult = new HashSet<>();

    private boolean isRuleHidden(ItemEntry e) {
        try {
            return ReliableRemoverAPI.isItemHidden(e.stack);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Checks every item at once; only used the first time the window opens in a session. */
    private void scanAllRulesNow() {
        Set<String> rh = new HashSet<>();
        for (ItemEntry e : allItems) {
            if (!blacklist.contains(e.id) && isRuleHidden(e)) rh.add(e.id);
        }
        ruleHidden = rh;
        CACHED_RULE_HIDDEN = rh;
        ruleScanCursor = 0;
        ruleScanResult = new HashSet<>();
    }

    /**
     * Checks a slice of the items against the rule files. A full pass is spread over many ticks instead of
     * checking everything at once every few seconds; the finished pass replaces the previous result.
     */
    private void scanRulesStep() {
        if (allItems.isEmpty()) return;
        if (ruleScanNeeded) {
            ruleScanNeeded = false;
            ruleScanCursor = 0;
            ruleScanResult = new HashSet<>();
        }
        int end = Math.min(allItems.size(), ruleScanCursor + RULE_SCAN_PER_TICK);
        for (int i = ruleScanCursor; i < end; i++) {
            ItemEntry e = allItems.get(i);
            if (!blacklist.contains(e.id) && isRuleHidden(e)) ruleScanResult.add(e.id);
        }
        ruleScanCursor = end;
        if (ruleScanCursor >= allItems.size()) {
            boolean changed = !ruleScanResult.equals(ruleHidden);
            ruleHidden = ruleScanResult;
            CACHED_RULE_HIDDEN = ruleScanResult;
            ruleScanCursor = 0;
            ruleScanResult = new HashSet<>();
            if (changed && itemFilter != ItemFilter.ALL) refilterItems();
        }
    }

    private void refreshItemState() {
        Set<String> bl = new HashSet<>();
        List<String> list = readBlacklist();
        if (list != null) bl.addAll(list);

        boolean changed = !bl.equals(blacklist);
        if (changed) {
            // blacklisted items are never "removed by rule", and the rule pass restarts with the new list
            ruleHidden.removeAll(bl);
            ruleScanNeeded = true;
        }
        blacklist = bl;

        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Boolean>> it = pendingItems.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Boolean> p = it.next();
            Long at = pendingItemTimes.get(p.getKey());
            if (blacklist.contains(p.getKey()) == p.getValue() || at == null || now - at > 8000) {
                it.remove();
                pendingItemTimes.remove(p.getKey());
                changed = true;
            }
        }
        if (online()) {
            try {
                canRemoveItems = ServerCommands.canRemoveItems();
            } catch (Throwable t) {
                canRemoveItems = false;
            }
        } else {
            canRemoveItems = true; // editing the local config file directly
        }
        if (changed && itemFilter != ItemFilter.ALL) refilterItems();
    }

    private boolean isRemoved(ItemEntry e) {
        Boolean p = pendingItems.get(e.id);
        if (p != null) return p;
        return blacklist.contains(e.id);
    }

    /** Why the item grid is empty: no search match, or item data isn't available outside a world. */
    private String emptyItemsText() {
        if (allItems.isEmpty() && itemBuildFailures > 0) return "Items can only be listed in a world. Join a world, then open this again.";
        return "No items match.";
    }

    private void refilterItems() {
        visibleItems.clear();
        Query q = Query.parse(itemSearch.text);
        for (ItemEntry e : allItems) {
            if (!q.matches(e.ns, e.id + " " + e.nameLower)) continue;
            boolean removed = isRemoved(e) || ruleHidden.contains(e.id);
            if (itemFilter == ItemFilter.REMOVED && !removed) continue;
            if (itemFilter == ItemFilter.AVAILABLE && removed) continue;
            visibleItems.add(e);
        }
    }

    private void toggleItem(ItemEntry e) {
        if (ruleHidden.contains(e.id) && !blacklist.contains(e.id)) {
            setStatus(e.name + " is removed by a rule file. Edit config/reliable_remover to change it.", Ui.GOLD);
            return;
        }
        if (!canRemoveItems) {
            setStatus("You need operator permission (and Reliable Remover on the server) to change items.", Ui.RED);
            return;
        }
        boolean nowRemoved = !isRemoved(e);
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        if (conn != null) {
            GuiPrefs.noteGuiAction();
            conn.sendCommand((nowRemoved ? "rremover remove " : "rremover undo ") + e.id);
            pendingItems.put(e.id, nowRemoved);
            pendingItemTimes.put(e.id, System.currentTimeMillis());
            setStatus((nowRemoved ? "Removed " : "Restored ") + e.name, nowRemoved ? Ui.RED : Ui.GREEN);
        } else {
            // Not in a world (opened from the Mods list): edit the config file directly.
            try {
                List<String> list = rem().blacklistedItems;
                if (nowRemoved) {
                    if (!list.contains(e.id)) list.add(e.id);
                } else {
                    list.remove(e.id);
                }
                com.evandev.reliable_remover.config.ModConfig.save();
                setStatus((nowRemoved ? "Removed " : "Restored ") + e.name + ". Applies when you load a world.",
                        nowRemoved ? Ui.RED : Ui.GREEN);
            } catch (Throwable t) {
                setStatus("Could not save the Reliable Remover config.", Ui.RED);
            }
            refreshItemState();
        }
        if (itemFilter != ItemFilter.ALL) refilterItems();
    }

    // ================================================================ data: recipes

    /** Resolves recipe slots (including item tags) against the current world's registries. */
    private static ContextMap displayContext() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : SlotDisplayContext.fromLevel(mc.level);
    }

    private static int safeSize(Collection<?> c) {
        return c == null ? 0 : c.size();
    }

    /**
     * Makes sure the recipe list matches the game's recipes, rebuilding only when they changed. The game
     * replaces its recipe collection whenever recipes change, so comparing that object (and its size) is
     * enough to tell; nothing is rebuilt while the recipes stay the same.
     */
    private void ensureRecipes() {
        Collection<RecipeHolder<?>> recipes = Minecraft.getInstance().level == null ? null : ClientRecipes.all();
        int count = safeSize(recipes);
        if (recipes == CACHED_RECIPE_SOURCE && count == CACHED_RECIPE_COUNT) {
            if (allRecipes != CACHED_RECIPES || !recipesFiltered) {
                allRecipes = CACHED_RECIPES;
                refilterRecipes();
            }
            return;
        }
        List<RecipeEntry> built = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        ContextMap ctx = displayContext();
        if (recipes != null) {
            for (RecipeHolder<?> holder : recipes) {
                try {
                    RecipeEntry e = RecipeEntry.of(holder, ctx);
                    built.add(e);
                    ids.add(e.id);
                } catch (Throwable ignored) {}
            }
        }
        built.sort((a, b) -> a.id.compareTo(b.id));
        CACHED_RECIPES = built;
        CACHED_RECIPE_IDS = ids;
        CACHED_RECIPE_SOURCE = recipes;
        CACHED_RECIPE_COUNT = count;
        allRecipes = built;
        if (recipes != null) reconcileDeleted(ids);
        refilterRecipes();
    }

    /** Drops "deleted" entries that are back (restored) or never went away (server refused). */
    private void reconcileDeleted(Set<String> present) {
        long now = System.currentTimeMillis();
        boolean changed;
        if (ClientRecipes.fromLocalServer()) {
            // single-player: the list is live, so a recipe that's still there was restored (or never deleted)
            changed = DELETED_RECIPES.removeIf(d -> present.contains(d.id) && (d.restoring || now - d.at > 6000));
        } else {
            // on a server the recipe list sent at join doesn't change when recipes are deleted or restored,
            // so it can't confirm either; restored entries are simply dropped after a moment
            changed = DELETED_RECIPES.removeIf(d -> d.restoring && now - d.at > 2000);
        }
        if (changed && showDeletedRecipes) refilterRecipes();
    }

    private void refilterRecipes() {
        recipesFiltered = true;
        visibleRecipes.clear();
        Query q = Query.parse(recipeSearch.text);
        if (showDeletedRecipes) {
            for (DeletedRecipe d : DELETED_RECIPES) {
                if (q.matches(d.entry.ns, d.entry.searchText)) visibleRecipes.add(d.entry);
            }
        } else {
            Set<String> hidden = new HashSet<>();
            if (!ClientRecipes.fromLocalServer()) for (DeletedRecipe d : DELETED_RECIPES) if (!d.restoring) hidden.add(d.id);
            for (RecipeEntry r : allRecipes) {
                if (hidden.contains(r.id)) continue;
                if (q.matches(r.ns, r.searchText)) visibleRecipes.add(r);
            }
        }
    }

    /** What an empty recipe list means: nothing deleted, no search match, or the server sent no recipes. */
    private String emptyRecipesText() {
        if (showDeletedRecipes) return "Nothing deleted this session.";
        if (!ClientRecipes.available()) return "This server sends no recipe list. Install Reliable GUI on the server too.";
        return "No recipes match.";
    }

    private DeletedRecipe findDeleted(String id) {
        for (DeletedRecipe d : DELETED_RECIPES) if (d.id.equals(id)) return d;
        return null;
    }

    private void deleteRecipe(RecipeEntry r) {
        long now = System.currentTimeMillis();
        boolean confirmed = Minecraft.getInstance().hasShiftDown() || !GuiPrefs.confirmDelete()
                || (r.id.equals(armedRecipe) && now - armedAt < 3000);
        if (!confirmed) {
            armedRecipe = r.id;
            armedAt = now;
            setStatus("Click Delete again to confirm (Shift-click skips confirmation).", Ui.GOLD);
            return;
        }
        armedRecipe = null;
        if (!recipeDevMode()) {
            setStatus("Turn on Dev Mode (below) to delete recipes.", Ui.GOLD);
            return;
        }
        Identifier id = Identifier.tryParse(r.id);
        if (id == null) return;
        // With chat messages off, explain the permission problem here instead of letting Reliable Recipes say it in chat.
        if (!GuiPrefs.chatMessages() && !hasOperatorPermission()) {
            setStatus("You need operator permission to delete recipes.", Ui.RED);
            return;
        }
        GuiPrefs.noteGuiAction();
        boolean sent;
        try {
            sent = RecipeDeletionRequests.send(id);
        } catch (Throwable t) {
            sent = false;
        }
        if (sent) {
            if (findDeleted(r.id) == null) DELETED_RECIPES.add(0, new DeletedRecipe(r));
            setStatus("Deleted " + r.id + ". Undo it under \"Deleted this session\".", Ui.RED);
        } else {
            setStatus("Could not delete " + r.id
                    + (GuiPrefs.chatMessages() ? " (see chat for details)." : " (the server may not have Reliable Recipes)."), Ui.RED);
        }
    }

    private void restoreRecipe(RecipeEntry r) {
        DeletedRecipe d = findDeleted(r.id);
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        if (d == null || conn == null) return;
        GuiPrefs.noteGuiAction();
        conn.sendCommand("rrecipes_undo " + r.id);
        d.restoring = true;
        d.at = System.currentTimeMillis();
        setStatus("Restoring " + r.id + "...", Ui.GREEN);
    }

    private static boolean hasOperatorPermission() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static boolean recipeDevMode() {
        try {
            return rec().devMode;
        } catch (Throwable t) {
            return false;
        }
    }

    // ================================================================ data: settings

    private void buildToggles() {
        Runnable saveRemover = com.evandev.reliable_remover.config.ModConfig::save;
        Runnable saveRecipes = com.evandev.reliable_recipes.config.ModConfig::save;
        String r = "config.reliable_remover.option.";

        addRemover(r + "remove_creative_tab_items", () -> rem().removeItemsFromCreativeTabs, v -> rem().removeItemsFromCreativeTabs = v, saveRemover);
        addRemover(r + "remove_recipe_viewer_items", () -> rem().removeItemsFromRecipeViewers, v -> rem().removeItemsFromRecipeViewers = v, saveRemover);
        addRemover(r + "remove_inventory_items", () -> rem().removeItemsFromInventories, v -> rem().removeItemsFromInventories = v, saveRemover);
        addRemover(r + "remove_on_inventory_open", () -> rem().removeItemsOnInventoryOpen, v -> rem().removeItemsOnInventoryOpen = v, saveRemover);
        addRemover(r + "remove_dropped_items", () -> rem().removeDroppedItems, v -> rem().removeDroppedItems = v, saveRemover);
        addRemover(r + "remove_loot_items", () -> rem().removeItemsFromLootChests, v -> rem().removeItemsFromLootChests = v, saveRemover);
        addRemover(r + "remove_storage_items", () -> rem().removeItemsFromStorage, v -> rem().removeItemsFromStorage = v, saveRemover);
        addRemover(r + "remove_trades", () -> rem().removeItemsFromTrades, v -> rem().removeItemsFromTrades = v, saveRemover);
        addRemover(r + "remove_recipes", () -> rem().removeRecipes, v -> rem().removeRecipes = v, saveRemover);
        addRemover(r + "remove_mob_equipment", () -> rem().removeMobEquipment, v -> rem().removeMobEquipment = v, saveRemover);
        addRemover(r + "remove_info_tabs", () -> rem().removeItemsFromInfoTabs, v -> rem().removeItemsFromInfoTabs = v, saveRemover);
        addRemover(r + "remove_cnm_children", () -> rem().removeCnmChildren, v -> rem().removeCnmChildren = v, saveRemover);
        addRemover(r + "show_removal_message", () -> rem().showRemovalMessage, v -> rem().showRemovalMessage = v, saveRemover);
        addRemover(r + "show_attack_message", () -> rem().showAttackMessage, v -> rem().showAttackMessage = v, saveRemover);
        addRemover(r + "show_hand_swing_message", () -> rem().showHandSwingMessage, v -> rem().showHandSwingMessage = v, saveRemover);
        addRemover(r + "reload_rrv", () -> rem().reloadAfterRemoval, v -> rem().reloadAfterRemoval = v, saveRemover);

        String c = "config.reliable_recipes.";
        recipeToggles.add(new Toggle(c + "dev_mode", () -> rec().devMode, v -> rec().devMode = v, saveRecipes));
        recipeToggles.add(new Toggle(c + "show_toast", () -> rec().showToast, v -> rec().showToast = v, saveRecipes));
        recipeToggles.add(new Toggle(c + "show_chat_messages", () -> rec().showChatMessages, v -> rec().showChatMessages = v, saveRecipes));
        recipeToggles.add(new Toggle(c + "reload_rrv", () -> rec().reloadRrv, v -> rec().reloadRrv = v, saveRecipes));
    }

    /** Reliable GUI's own settings, shown first on the in-world Settings tab. */
    private final List<Object> guiOptions = new ArrayList<>();

    private void buildGuiOptions() {
        String k = "reliable_gui.option.";
        Runnable nothing = () -> {};
        guiOptions.add(new Choice(k + "gui_style", GuiPrefs.GUI_STYLE_NAMES,
                GuiPrefs::guiStyleIndex, GuiPrefs::setGuiStyleIndex));
        guiOptions.add(new Choice(k + "tab_style", GuiPrefs.TAB_STYLE_NAMES,
                () -> GuiPrefs.tabIcons() ? 1 : 0, i -> GuiPrefs.setTabIcons(i == 1)));
        guiOptions.add(new Choice(k + "window_size", GuiPrefs.WINDOW_SIZE_NAMES_ASC,
                GuiPrefs::windowSizeSliderIndex, GuiPrefs::setWindowSizeSliderIndex));
        guiOptions.add(new Choice(k + "icon_size", GuiPrefs.ICON_SIZE_NAMES,
                GuiPrefs::iconScaleIndex, i -> { GuiPrefs.setIconScaleIndex(i); itemScroll = 0; }));
        guiOptions.add(new Choice(k + "recipe_view", GuiPrefs.RECIPE_VIEW_NAMES,
                () -> GuiPrefs.recipeGrid() ? 1 : 0, i -> { GuiPrefs.setRecipeGrid(i == 1); recipeScroll = 0; }));
        guiOptions.add(new Choice(k + "scroll_speed", GuiPrefs.SCROLL_NAMES,
                GuiPrefs::scrollSpeedIndex, GuiPrefs::setScrollSpeedIndex));
        guiOptions.add(new Choice(k + "removed_mark", GuiPrefs.REMOVED_MARK_NAMES,
                GuiPrefs::removedMarkIndex, GuiPrefs::setRemovedMarkIndex));
        guiOptions.add(new Toggle(k + "blur_background", GuiPrefs::blurBackground, GuiPrefs::setBlurBackground, nothing));
        guiOptions.add(new Toggle(k + "remember_tab", GuiPrefs::rememberTab, GuiPrefs::setRememberTab, nothing));
        guiOptions.add(new Toggle(k + "confirm_delete", GuiPrefs::confirmDelete, GuiPrefs::setConfirmDelete, nothing));
        guiOptions.add(new Toggle(k + "gui_tooltips", GuiPrefs::guiTooltips, GuiPrefs::setGuiTooltips, nothing));
        guiOptions.add(new Toggle(k + "item_tooltips", GuiPrefs::itemTooltips, GuiPrefs::setItemTooltips, nothing));
        guiOptions.add(new Toggle(k + "grid_lines", GuiPrefs::gridLines, GuiPrefs::setGridLines, nothing));
        guiOptions.add(new Toggle(k + "chat_messages", GuiPrefs::chatMessages, GuiPrefs::setChatMessages, nothing));
    }

    /** A setting with several values, shown as "< value >": left half steps back, right half (or the row) steps forward. */
    private record Choice(String key, String[] names, IntSupplier get, IntConsumer set) {
        void step(int delta) {
            int n = names.length;
            set.accept(((get.getAsInt() + delta) % n + n) % n);
        }
    }

    // ---------------------------------------------------------------- settings controls (Bedrock-style switches/sliders)

    private static final int BR_DARK = 0xFF1E1E1F;
    private static final int BR_TRACK = 0xFF8C8D90;
    private static final int BR_TRACK_HI = 0xFF9C9DA0;
    private static final int BR_GREEN = 0xFF3C8527;
    private static final int BR_GREEN_HI = 0xFF4D9B36;
    private static final int BR_KNOB = 0xFFD0D1D4;
    private static final int BR_KNOB_HOVER = 0xFFE2E3E6;
    private static final int BR_KNOB_EDGE = 0xFFF2F2F3;
    private static final int BR_KNOB_LIP = 0xFF58585A;
    private static final Identifier BUTTON_SPRITE = Identifier.fromNamespaceAndPath("minecraft", "widget/button");
    private static final Identifier BUTTON_SPRITE_HOVER = Identifier.fromNamespaceAndPath("minecraft", "widget/button_highlighted");

    /** Raised square knob: dark border, light face with a bright top/left edge and a dark lip along the bottom. */
    private static void bedrockKnob(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover) {
        g.fill(x, y, x + w, y + h, BR_DARK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, BR_KNOB_LIP);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 3, hover ? BR_KNOB_HOVER : BR_KNOB);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, BR_KNOB_EDGE);
        g.fill(x + 1, y + 1, x + 2, y + h - 3, BR_KNOB_EDGE);
    }

    /**
     * On/off switch: grey track with an "O" and the knob on the left when off; green track with an "I" and the
     * knob on the right when on. Drawn in the 14px settings row starting at (x, y).
     */
    private static void bedrockToggle(GuiGraphicsExtractor g, int x, int y, boolean on, boolean hover) {
        int tw = 24, ty = y + 2, th = 10;
        g.fill(x, ty, x + tw, ty + th, BR_DARK);
        g.fill(x + 1, ty + 1, x + tw - 1, ty + th - 1, on ? BR_GREEN : BR_TRACK);
        g.fill(x + 1, ty + 1, x + tw - 1, ty + 2, on ? BR_GREEN_HI : BR_TRACK_HI);
        if (on) {
            // "I" in the left half
            g.fill(x + 6, ty + 3, x + 7, ty + 8, 0xFFFFFFFF);
        } else {
            // "O" in the right half
            int ox = x + 15;
            g.fill(ox, ty + 3, ox + 4, ty + 4, BR_DARK);
            g.fill(ox, ty + 7, ox + 4, ty + 8, BR_DARK);
            g.fill(ox, ty + 4, ox + 1, ty + 7, BR_DARK);
            g.fill(ox + 3, ty + 4, ox + 4, ty + 7, BR_DARK);
        }
        int kw = 12;
        bedrockKnob(g, on ? x + tw - kw : x, y + 1, kw, 12, hover);
    }

    /** Slider track (green before the knob, grey after) with a raised knob at kx. */
    private static void bedrockSlider(GuiGraphicsExtractor g, int x, int y, int w, int kx, int knobW, boolean hover) {
        int ty = y + 4, th = 6;
        int split = kx + knobW / 2;
        g.fill(x, ty, x + w, ty + th, BR_DARK);
        if (split > x + 1) {
            g.fill(x + 1, ty + 1, split, ty + th - 1, BR_GREEN);
            g.fill(x + 1, ty + 1, split, ty + 2, BR_GREEN_HI);
        }
        if (split < x + w - 1) {
            g.fill(split, ty + 1, x + w - 1, ty + th - 1, BR_TRACK);
            g.fill(split, ty + 1, x + w - 1, ty + 2, BR_TRACK_HI);
        }
        bedrockKnob(g, kx, y + 1, knobW, 12, hover);
    }

    private static final Identifier BUTTON_SPRITE_DISABLED = Identifier.fromNamespaceAndPath("minecraft", "widget/button_disabled");

    /** Stone button with disabled state (Creative style). */
    private static void stoneButton(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover, boolean enabled) {
        if (!enabled) g.blitSprite(RenderPipelines.GUI_TEXTURED, BUTTON_SPRITE_DISABLED, x, y, w, h);
        else vanillaButton(g, x, y, w, h, hover);
    }

    /** Text colours on stone buttons: white text like vanilla, keeping bright red/green/gold where they carry meaning. */
    private static int onStone(int c) {
        if (c == Ui.RED || c == C_RED_DARK) return Ui.RED;
        if (c == Ui.GREEN || c == C_GREEN_DARK) return Ui.GREEN;
        if (c == Ui.GOLD || c == C_GOLD_DARK) return Ui.GOLD;
        return 0xFFFFFFFF;
    }

    /** Delete / Confirm / Restore buttons in the recipe rows. */
    private void rowButton(GuiGraphicsExtractor g, int bx, int by, int bw, int bh, String label, boolean hover, boolean enabled,
                           boolean armed, int creativeTextColor) {
        if (CFG_STYLE) {
            raised(g, bx, by, bw, bh, armed ? 0xFFC03030 : (hover ? BTN_FILL_HOVER : BTN_FILL));
            cText(g, label, bx + (bw - Ui.width(label)) / 2, by + 4, armed ? 0xFFFFFFFF : creativeTextColor);
            return;
        }
        stoneButton(g, bx, by, bw, bh, hover || armed, enabled);
        if (armed) g.fill(bx + 1, by + 1, bx + bw - 1, by + bh - 1, 0x90C02020); // red tint while waiting for confirmation
        Ui.draw(g, label, bx + (bw - Ui.width(label)) / 2, by + 4, onStone(creativeTextColor == 0xFF000000 ? 0xFFFFFFFF : creativeTextColor));
    }

    /** The standard Minecraft button, drawn with the game's own button texture. */
    private static void vanillaButton(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, hover ? BUTTON_SPRITE_HOVER : BUTTON_SPRITE, x, y, w, h);
    }

    /** Width of the slider / button column on the Reliable GUI settings rows. */
    private static final int CONTROL_W = 64;

    /**
     * Settings with several values are sliders (drag the knob, or click anywhere on the track); settings with
     * two values are a single button that flips between them.
     */
    private void drawChoiceRow(GuiGraphicsExtractor g, Choice c, int x, int y, int w, int mx, int my) {
        boolean hover = in(mx, my, x - 2, y, w + 2, CLASSIC_ROW_H - 1);
        if (hover) g.fill(x - 2, y, x + w, y + CLASSIC_ROW_H - 1, styleColor(0xFFD8D8D8));

        int n = c.names().length;
        boolean previewing = draggingSlider != null && draggingSlider.choice() == c && sliderPreview >= 0;
        int index = Math.max(0, Math.min(n - 1, previewing ? sliderPreview : c.get().getAsInt()));
        String value = c.names()[index];
        String label = tr(c.key());

        if (n == 2) {
            // two values: a button showing the current one
            boolean bHover = in(mx, my, x, y + 1, CONTROL_W, 12);
            if (CFG_STYLE) {
                // Config look: same dark see-through, grey-outlined button as everywhere else in that look
                raised(g, x, y + 1, CONTROL_W, 12, bHover ? BTN_FILL_HOVER : BTN_FILL);
            } else {
                vanillaButton(g, x, y + 1, CONTROL_W, 12, bHover);
            }
            Ui.draw(g, value, x + (CONTROL_W - Ui.width(value)) / 2, y + 3, 0xFFFFFFFF);
            hits.add(new Hit(x - 2, y, w + 2, CLASSIC_ROW_H - 1, () -> c.step(1)));
        } else {
            // slider: dark-bordered track, green up to the knob and grey after it, with a raised knob
            int knobW = 8;
            int kx = x + (CONTROL_W - knobW) * index / (n - 1);
            boolean dragging = draggingSlider != null && draggingSlider.choice == c;
            boolean kHover = dragging || in(mx, my, x, y, CONTROL_W, CLASSIC_ROW_H - 1);
            bedrockSlider(g, x, y, CONTROL_W, kx, knobW, kHover);
            sliders.add(new Slider(x, y, CONTROL_W, CLASSIC_ROW_H - 1, knobW, c));
        }

        String text = label + ": " + value;
        int labelX = x + CONTROL_W + 6;
        cText(g, Ui.clip(text, x + w - labelX), labelX, y + 3, TEXT_DARK);

        if (hover) {
            List<Component> lines = new ArrayList<>();
            lines.add(Ui.text(text));
            String tipKey = c.key() + ".tooltip";
            String tip = tr(tipKey);
            if (!tip.equals(tipKey)) {
                for (String line : Ui.wrapLines(tip, 220)) lines.add(Ui.text(line).withStyle(ChatFormatting.GRAY));
            }
            lines.add(Ui.text(n == 2 ? "Click to switch" : "Drag or click the slider to change").withStyle(ChatFormatting.DARK_GRAY));
            setGuiTooltip(lines, mx, my);
        }
    }

    /** A slider drawn this frame; its geometry is kept from the moment a drag starts so the knob tracks the mouse. */
    private record Slider(int x, int y, int w, int h, int knobW, Choice choice) {
        int indexFromMouse(double mx) {
            int n = choice.names().length;
            double t = (mx - x - knobW / 2.0) / Math.max(1, w - knobW);
            return (int) Math.round(Math.max(0, Math.min(1, t)) * (n - 1));
        }

        /** Window Size rescales the window under the mouse, so it only applies when the mouse is released. */
        boolean live() {
            return !choice.key().endsWith("window_size");
        }
    }

    private final List<Slider> sliders = new ArrayList<>();
    private Slider draggingSlider = null;
    private int sliderPreview = -1;

    private void moveSlider(Slider sl, double mx) {
        int index = sl.indexFromMouse(mx);
        if (sl.live()) {
            if (index != sl.choice().get().getAsInt()) sl.choice().set().accept(index);
        } else {
            sliderPreview = index;
        }
    }

    private void addRemover(String key, BooleanSupplier get, Consumer<Boolean> set, Runnable save) {
        removerToggles.add(new Toggle(key, get, set, save));
    }

    private static com.evandev.reliable_remover.config.ModConfig rem() {
        return com.evandev.reliable_remover.config.ModConfig.get();
    }

    private static com.evandev.reliable_recipes.config.ModConfig rec() {
        return com.evandev.reliable_recipes.config.ModConfig.get();
    }

    // ================================================================ layout

    private int headerBottom() { return 32; }
    private int footerTop() { return height - 58; }
    private int contentLeft() { return width / 2 - contentWidth() / 2; }
    private int contentWidth() { return Math.min(width - 40, 420); }

    // ================================================================ rendering

    /** Blurred, darkened background; the in-world look can turn it off in its Settings tab. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (!classic || GuiPrefs.blurBackground()) super.extractBackground(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        scrollBars.clear();
        sliders.clear();
        tooltip = null;
        if (classic) {
            // Window Size: lay the window out at full size, then scale everything (text, buttons, icons,
            // spacing) around the centre of the screen. Mouse positions are converted to match.
            float scale = uiScale();
            g.pose().pushMatrix();
            g.pose().translate(width / 2f, height / 2f);
            g.pose().scale(scale, scale);
            g.pose().translate(-width / 2f, -height / 2f);
            renderClassic(g, (int) Math.floor(toLayoutX(mouseX)), (int) Math.floor(toLayoutY(mouseY)));
            g.pose().popMatrix();
            // tooltips stay full size, at the real mouse position, so they remain readable
            if (tooltip != null && tooltipAllowed()) g.setComponentTooltipForNextFrame(Ui.font(), tooltip, mouseX, mouseY);
            return;
        }

        int cx = width / 2;

        // header: title + grey italic subtitle, then separator
        Ui.drawCentered(g, Ui.text("Reliable GUI"), cx, 6, Ui.WHITE);
        Ui.drawCentered(g, Ui.italic(tab.label), cx, 18, Ui.GREY);
        Ui.headerSeparator(g, width, headerBottom());

        // tab row, like the "Shaders: Enabled" button
        int tabW = Math.min(100, (width - 40) / 3 - 4);
        int tabsTotal = tabW * 3 + 8;
        int tx = cx - tabsTotal / 2;
        for (Tab t : Tab.values()) {
            final Tab target = t;
            boolean selected = tab == t;
            Ui.button(g, tx, headerBottom() + 6, tabW, BTN_H, t.label, mouseX, mouseY, true, selected, Ui.WHITE);
            if (!selected) {
                hits.add(new Hit(tx, headerBottom() + 6, tabW, BTN_H, () -> switchTab(target)));
            }
            tx += tabW + 4;
        }

        int top = headerBottom() + 32;
        switch (tab) {
            case ITEMS -> renderItems(g, mouseX, mouseY, top);
            case RECIPES -> renderRecipes(g, mouseX, mouseY, top);
            case SETTINGS -> renderSettings(g, mouseX, mouseY, top);
        }

        // status line just above the footer
        long age = System.currentTimeMillis() - statusAt;
        if (!status.isEmpty() && age < 6000) {
            Ui.drawCentered(g, Ui.clip(status, width - 20), cx, footerTop() - 12, statusColor);
        }

        // footer
        Ui.footerSeparator(g, width, footerTop());
        renderFooter(g, mouseX, mouseY);

        if (tooltip != null && tooltipAllowed()) {
            g.setComponentTooltipForNextFrame(Ui.font(), tooltip, tooltipX, tooltipY);
        }
    }

    private void switchTab(Tab t) {
        sizeMenuOpen = false;
        tab = t;
        if (t == Tab.RECIPES) ensureRecipes();
        lastTab = t;
        itemSearch.focused = false;
        recipeSearch.focused = false;
    }

    private void footerButton(GuiGraphicsExtractor g, int x, int y, int w, String label, int color, int mx, int my, boolean enabled, Runnable action) {
        Ui.button(g, x, y, w, BTN_H, label, mx, my, enabled, false, color);
        if (enabled) hits.add(new Hit(x, y, w, BTN_H, action));
    }

    private void renderFooter(GuiGraphicsExtractor g, int mx, int my) {
        int total = Math.min(308, width - 20);
        int x0 = width / 2 - total / 2;
        int half = (total - 4) / 2;
        int row1 = footerTop() + 6;
        int row2 = row1 + 24;

        switch (tab) {
            case ITEMS -> {
                footerButton(g, x0, row1, half, "Show: " + itemFilter.label, Ui.WHITE, mx, my, true, () -> {
                    itemFilter = ItemFilter.values()[(itemFilter.ordinal() + 1) % ItemFilter.values().length];
                    lastItemFilter = itemFilter;
                    itemScroll = 0;
                    refilterItems();
                });
                footerButton(g, x0 + half + 4, row1, total - half - 4, "Run /reload", Ui.WHITE, mx, my, online(), () -> {
                    ClientPacketListener conn = Minecraft.getInstance().getConnection();
                    if (conn != null) {
                        GuiPrefs.noteGuiAction();
                        conn.sendCommand("reload");
                        setStatus("Sent /reload. Creative tabs and recipe viewers refresh when it finishes.", Ui.WHITE);
                    }
                });
            }
            case RECIPES -> {
                String mode = showDeletedRecipes ? "Deleted this session (" + DELETED_RECIPES.size() + ")" : "Showing: Active recipes";
                footerButton(g, x0, row1, half, mode, Ui.WHITE, mx, my, true, () -> {
                    showDeletedRecipes = !showDeletedRecipes;
                    recipeScroll = 0;
                    refilterRecipes();
                });
                boolean dev = recipeDevMode();
                footerButton(g, x0 + half + 4, row1, total - half - 4, "Dev Mode: " + (dev ? "Enabled" : "Disabled"),
                        Ui.WHITE, mx, my, true, () -> {
                            try {
                                rec().devMode = !rec().devMode;
                                com.evandev.reliable_recipes.config.ModConfig.save();
                                setStatus(rec().devMode
                                        ? "Dev Mode on. On a dedicated server, the server's config needs it on too."
                                        : "Dev Mode off. Recipe deletion is disabled.", Ui.WHITE);
                            } catch (Throwable t) {
                                setStatus("Could not change the Reliable Recipes config.", Ui.RED);
                            }
                        });
            }
            case SETTINGS -> { }
        }
        footerButton(g, x0, row2, total, "Done", Ui.WHITE, mx, my, true, this::onClose);
    }

    // ---------------------------------------------------------------- items tab

    private void renderItems(GuiGraphicsExtractor g, int mx, int my, int top) {
        int cw = contentWidth();
        int cl = contentLeft();
        itemSearch.render(g, cl, top, cw, BTN_H, hits);

        String counts = visibleItems.size() + " shown  -  " + blacklist.size() + " removed"
                + (ruleHidden.isEmpty() ? "" : "  -  " + ruleHidden.size() + " by rule files");
        Ui.drawCentered(g, Ui.italic(counts), width / 2, top + 25, Ui.GREY);

        int gy0 = top + 38;
        int gy1 = footerTop() - 16;
        int cols = Math.max(1, (width - 40) / SLOT);
        cols = Math.min(cols, Math.max(9, cw / SLOT));
        int rows = Math.max(1, (gy1 - gy0) / SLOT);
        int gridW = cols * SLOT;
        int gx0 = width / 2 - gridW / 2;
        int totalRows = (visibleItems.size() + cols - 1) / cols;
        int maxScroll = Math.max(0, totalRows - rows);
        itemScroll = clamp(itemScroll, 0, maxScroll);

        ItemEntry hovered = null;
        int start = itemScroll * cols;
        int end = Math.min(visibleItems.size(), start + rows * cols);
        for (int i = start; i < end; i++) {
            int idx = i - start;
            int sx = gx0 + (idx % cols) * SLOT;
            int sy = gy0 + (idx / cols) * SLOT;
            ItemEntry e = visibleItems.get(i);
            boolean hover = in(mx, my, sx, sy, SLOT, SLOT);
            g.fill(sx, sy, sx + SLOT, sy + SLOT, 0x70000000);
            if (hover) Ui.outline(g, sx, sy, SLOT, SLOT, Ui.BTN_BORDER_HOVER);
            g.fakeItem(e.stack, sx + 1, sy + 1);
            if (hover) hovered = e;
        }
        addGridHit(gx0, gy0, cols, rows, SLOT, start, end);

        // overlays above the item models
        g.pose().pushMatrix();
        boolean badgeMark = GuiPrefs.removedMarkIndex() == 1;
        for (int i = start; i < end; i++) {
            int idx = i - start;
            int sx = gx0 + (idx % cols) * SLOT;
            int sy = gy0 + (idx / cols) * SLOT;
            ItemEntry e = visibleItems.get(i);
            if (isRemoved(e)) {
                if (!badgeMark) g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0x99B01818);
                drawRemovedMark(g, sx + 1, sy + 1, 16, badgeMark);
            } else if (ruleHidden.contains(e.id)) {
                g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0x88C06A10);
            }
        }
        g.pose().popMatrix();

        drawScrollbar(g, gx0 + gridW + 3, gy0, gy0 + rows * SLOT, itemScroll, maxScroll, rows, totalRows, v -> itemScroll = v);

        if (visibleItems.isEmpty()) {
            Ui.drawCentered(g, Ui.italic(Ui.clip(emptyItemsText(), width - 20)), width / 2, gy0 + 6, Ui.GREY);
        }

        if (hovered != null) {
            List<Component> lines = new ArrayList<>();
            lines.add(Ui.text(hovered.name));
            lines.add(Ui.text(hovered.id).withStyle(ChatFormatting.DARK_GRAY));
            boolean removed = isRemoved(hovered);
            boolean byRule = !removed && ruleHidden.contains(hovered.id);
            if (pendingItems.containsKey(hovered.id)) {
                lines.add(Ui.text("Waiting for the server...").withStyle(ChatFormatting.YELLOW));
            } else if (removed) {
                lines.add(Ui.text("Removed").withStyle(ChatFormatting.RED));
            } else if (byRule) {
                lines.add(Ui.text("Removed by a rule file").withStyle(ChatFormatting.GOLD));
            } else {
                lines.add(Ui.text("Available").withStyle(ChatFormatting.GREEN));
            }
            if (byRule) {
                lines.add(Ui.text("Edit config/reliable_remover to change").withStyle(ChatFormatting.GRAY));
            } else if (canRemoveItems) {
                lines.add(Ui.text(removed ? "Click to restore" : "Click to remove").withStyle(ChatFormatting.GRAY));
            } else {
                lines.add(Ui.text("Needs operator permission").withStyle(ChatFormatting.GRAY));
            }
            setTooltip(lines, mx, my);
        }
    }

    // ---------------------------------------------------------------- recipes tab

    private void renderRecipes(GuiGraphicsExtractor g, int mx, int my, int top) {
        int cw = contentWidth();
        int cl = contentLeft();
        int cr = cl + cw;
        recipeSearch.render(g, cl, top, cw, BTN_H, hits);

        int ly0 = top + 38;
        if (!online()) {
            Ui.drawCentered(g, Ui.italic("Join a world to browse and delete recipes."), width / 2, top + 25, Ui.GREY);
            return;
        }

        String caption = showDeletedRecipes
                ? "Restore works for recipes deleted since the server last started."
                : visibleRecipes.size() + " recipes" + (recipeDevMode() ? "  -  Shift-click Delete to skip confirmation" : "  -  Dev Mode is off");
        Ui.drawCentered(g, Ui.italic(Ui.clip(caption, cw)), width / 2, top + 25, Ui.GREY);

        int ly1 = footerTop() - 16;
        int rows = Math.max(1, (ly1 - ly0) / ROW_H);
        int maxScroll = Math.max(0, visibleRecipes.size() - rows);
        recipeScroll = clamp(recipeScroll, 0, maxScroll);

        int btnW = 50;
        int ingredientSlots = Math.max(0, Math.min(9, (cw - btnW - 190) / 17));
        int ingX0 = cr - btnW - 8 - ingredientSlots * 17;
        int textMaxW = (ingredientSlots > 0 ? ingX0 - 8 : cr - btnW - 8) - (cl + 24);
        long now = System.currentTimeMillis();

        for (int i = 0; i < rows && recipeScroll + i < visibleRecipes.size(); i++) {
            RecipeEntry r = visibleRecipes.get(recipeScroll + i);
            int ry = ly0 + i * ROW_H;
            int rh = ROW_H - 2;
            boolean rowHover = in(mx, my, cl, ry, cw, rh);
            g.fill(cl, ry, cr, ry + rh, rowHover ? 0x90101010 : 0x70000000);
            if (rowHover) Ui.outline(g, cl, ry, cw, rh, 0x60FFFFFF);

            // output
            if (!r.output.isEmpty()) g.fakeItem(r.output, cl + 2, ry + 2);
            if (in(mx, my, cl + 1, ry + 1, 18, 18) && !r.output.isEmpty()) {
                setTooltip(List.of(Ui.text(r.outputName), Ui.text(r.outputId).withStyle(ChatFormatting.DARK_GRAY)), mx, my);
            }

            String line1 = r.outputName + (r.output.getCount() > 1 ? " x" + r.output.getCount() : "");
            Ui.draw(g, Ui.clip(line1, textMaxW), cl + 22, ry + 2, Ui.WHITE);
            Ui.draw(g, Ui.clip(r.id + "  [" + r.type + "]", textMaxW), cl + 22, ry + 11, Ui.GREY);
            if (in(mx, my, cl + 22, ry, Math.max(0, textMaxW), rh)) {
                setTooltip(List.of(Ui.text(line1), Ui.text(r.id).withStyle(ChatFormatting.GRAY),
                        Ui.text("Type: " + r.type).withStyle(ChatFormatting.DARK_GRAY)), mx, my);
            }

            // ingredients
            for (int k = 0; k < ingredientSlots && k < r.ingredients().size(); k++) {
                ItemStack[] options = r.ingredients().get(k);
                int ix = ingX0 + k * 17;
                g.fill(ix, ry + 2, ix + 16, ry + 18, 0x50000000);
                ItemStack shown = options[(int) ((now / 1000) % options.length)];
                g.fakeItem(shown, ix, ry + 2);
                if (in(mx, my, ix, ry + 2, 16, 16)) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(Ui.text(safeName(shown, "?")));
                    if (options.length > 1) {
                        lines.add(Ui.text("(one of " + options.length + " items)").withStyle(ChatFormatting.GRAY));
                    }
                    setTooltip(lines, mx, my);
                }
            }
            if (r.ingredients().size() > ingredientSlots && ingredientSlots > 0) {
                Ui.draw(g, "+", ingX0 - 8, ry + 6, Ui.GREY);
            }

            // action button
            int bx = cr - btnW - 2;
            int by = ry + 2;
            if (showDeletedRecipes) {
                DeletedRecipe d = findDeleted(r.id);
                boolean restoring = d != null && d.restoring;
                Ui.button(g, bx, by, btnW, 16, restoring ? "..." : "Restore", mx, my, !restoring, false, Ui.GREEN);
                if (!restoring) {
                    final RecipeEntry entry = r;
                    hits.add(new Hit(bx, by, btnW, 16, () -> restoreRecipe(entry)));
                }
            } else {
                boolean armed = r.id.equals(armedRecipe) && now - armedAt < 3000;
                Ui.button(g, bx, by, btnW, 16, armed ? "Confirm" : "Delete", mx, my, true, armed, armed ? Ui.WHITE : Ui.RED);
                final RecipeEntry entry = r;
                hits.add(new Hit(bx, by, btnW, 16, () -> deleteRecipe(entry)));
            }
        }

        drawScrollbar(g, cr + 3, ly0, ly0 + rows * ROW_H, recipeScroll, maxScroll, rows, visibleRecipes.size(), v -> recipeScroll = v);

        if (visibleRecipes.isEmpty()) {
            String msg = emptyRecipesText();
            Ui.drawCentered(g, Ui.italic(msg), width / 2, ly0 + 6, Ui.GREY);
        }
    }

    private static String safeName(ItemStack s, String fallback) {
        try {
            return s.getHoverName().getString();
        } catch (Throwable t) {
            return fallback;
        }
    }

    // ---------------------------------------------------------------- settings tab

    private void renderSettings(GuiGraphicsExtractor g, int mx, int my, int top0) {
        int top = top0 - 4;
        int bottom = footerTop() - 16;
        int colGap = 8;
        int colW = Math.min(200, (width - 40 - colGap) / 2);
        int x0 = width / 2 - (colW * 2 + colGap) / 2;
        int step = BTN_H + 4;

        int removerRows = (removerToggles.size() + 1) / 2;
        int recipeRows = (recipeToggles.size() + 1) / 2;
        // Section titles get room above and below them: 6px above the text, 10px between text and buttons.
        int headH = 24;
        int sectionGap = 12;
        int contentH = headH + removerRows * step + sectionGap + headH + recipeRows * step + 4;
        int maxScroll = Math.max(0, contentH - (bottom - top));
        settingsScroll = clamp(settingsScroll, 0, maxScroll);

        g.enableScissor(0, top, width, bottom);
        int y = top - settingsScroll;
        Ui.drawCentered(g, Ui.bold("Reliable Remover"), width / 2, y + 6, Ui.WHITE);
        y += headH;
        y = toggleGrid(g, removerToggles, x0, y, colW, colGap, step, mx, my, top, bottom);
        y += sectionGap;
        Ui.drawCentered(g, Ui.bold("Reliable Recipes"), width / 2, y + 6, Ui.WHITE);
        y += headH;
        toggleGrid(g, recipeToggles, x0, y, colW, colGap, step, mx, my, top, bottom);
        g.disableScissor();

        drawScrollbar(g, x0 + colW * 2 + colGap + 3, top, bottom, settingsScroll, maxScroll, bottom - top, contentH, v -> settingsScroll = v);
        // shown at the bottom, in the footer row above Done (Settings has no buttons there)
        Ui.drawCentered(g, Ui.italic(Ui.clip("Saved to your config folder. In multiplayer, the server's config is what counts.", width - 20)),
                width / 2, footerTop() + 12, Ui.GREY);
    }

    private int toggleGrid(GuiGraphicsExtractor g, List<Toggle> toggles, int x0, int y, int colW, int colGap, int step,
                           int mx, int my, int top, int bottom) {
        for (int i = 0; i < toggles.size(); i++) {
            Toggle t = toggles.get(i);
            int bx = x0 + (i % 2) * (colW + colGap);
            int by = y + (i / 2) * step;
            boolean value;
            try {
                value = t.get.getAsBoolean();
            } catch (Throwable ex) {
                continue;
            }
            boolean visible = by + BTN_H > top && by < bottom;
            if (!visible) continue;
            boolean mouseInView = my >= top && my < bottom;
            String suffix = ": " + (value ? "ON" : "OFF");
            String label = Ui.clip(tr(t.key), colW - 10 - Ui.width(suffix)) + suffix;
            boolean hover = Ui.button(g, bx, by, colW, BTN_H, label, mouseInView ? mx : -1, mouseInView ? my : -1,
                    true, false, Ui.WHITE);
            int hy = Math.max(by, top);
            int hh = Math.min(by + BTN_H, bottom) - hy;
            if (hh > 0) {
                hits.add(new Hit(bx, hy, colW, hh, () -> {
                    try {
                        t.set.accept(!t.get.getAsBoolean());
                        t.save.run();
                    } catch (Throwable ex) {
                        setStatus("Could not save that setting.", Ui.RED);
                    }
                }));
            }
            if (hover) {
                List<Component> lines = new ArrayList<>();
                lines.add(Ui.text(tr(t.key)));
                String tipKey = t.key + ".tooltip";
                String tip = tr(tipKey);
                if (!tip.equals(tipKey)) {
                    for (String line : Ui.wrapLines(tip, 200)) lines.add(Ui.text(line).withStyle(ChatFormatting.GRAY));
                }
                setGuiTooltip(lines, mx, my);
            }
        }
        return y + ((toggles.size() + 1) / 2) * step;
    }

    /** Translations used every frame (setting names, tooltips), cached until the window is reopened. */
    private static final Map<String, String> TR_CACHE = new HashMap<>();

    private static String tr(String key) {
        String cached = TR_CACHE.get(key);
        if (cached != null) return cached;
        Component c = Component.translatable(key);
        String value = c.getString();
        TR_CACHE.put(key, value);
        return value;
    }

    // ================================================================ classic look (in-world, K key / commands)
    // Styled after the vanilla creative inventory: light grey panel with a black outline and
    // white/dark bevels, sunken inventory slots, raised grey buttons and dark grey text.
    // Layout and sizes are unchanged from the original in-world screen.

    private static final int P_BG = 0xFFC6C6C6;        // panel fill
    private static final int P_LIGHT = 0xFFFFFFFF;     // top/left highlight
    private static final int P_SHADOW = 0xFF555555;    // bottom/right shadow
    private static final int P_OUTLINE = 0xFF000000;
    private static final int SLOT_FILL = 0xFF8B8B8B;
    private static final int SLOT_DARK = 0xFF373737;
    private static final int TEXT_DARK = 0xFF404040;   // vanilla container title colour
    private static final int TEXT_MID = 0xFF5E5E5E;
    private static final int TAB_IDLE = 0xFFA9A9A9;
    private static final int BTN_FILL = 0xFFB4B4B4;
    private static final int BTN_FILL_HOVER = 0xFFD2D2D2;
    private static final int ROW_FILL = 0xFFB9B9B9;
    private static final int ROW_FILL_HOVER = 0xFFCFCFCF;
    private static final int C_RED_DARK = 0xFFAA1E1E;
    private static final int C_GREEN_DARK = 0xFF1E7A1E;
    private static final int C_GOLD_DARK = 0xFF8A5200;
    private static final int C_BLUE_DARK = 0xFF1F4F9E;
    // used by the classic text field
    private static final int C_BORDER = 0xFFA0A0A0;
    private static final int C_TEXT = 0xFFE0E0E0;
    private static final int C_ACCENT = 0xFFFFFFFF;
    private static final int CLASSIC_ROW_H = 14;

    private int px0, py0, px1, py1;

    /** Status colours are chosen for a dark background; darken them for the light panel. */
    private static int onLight(int c) {
        if (CFG_STYLE) return c;
        if (c == Ui.RED) return C_RED_DARK;
        if (c == Ui.GREEN) return C_GREEN_DARK;
        if (c == Ui.GOLD) return C_GOLD_DARK;
        if (c == Ui.WHITE) return TEXT_DARK;
        if (c == 0xFF5FA8FF) return C_BLUE_DARK;
        return c;
    }

    /**
     * true while the in-world window is drawn in the "Config" GUI style: the same layout, but with the
     * Config-button look (dark see-through boxes, grey/white outlines, white shadowed text).
     */
    private static boolean CFG_STYLE = false;

    /** Maps the creative-look colours to their Config-look equivalents (unchanged in the creative look). */
    private static int styleColor(int c) {
        if (!CFG_STYLE) return c;
        if (c == TEXT_DARK || c == 0xFF000000) return Ui.WHITE;
        if (c == TEXT_MID) return Ui.GREY;
        if (c == C_RED_DARK) return Ui.RED;
        if (c == C_GREEN_DARK) return Ui.GREEN;
        if (c == C_GOLD_DARK) return Ui.GOLD;
        if (c == C_BLUE_DARK) return 0xFF5FA8FF;
        if (c == 0xFF8A8A8A) return Ui.DARK_GREY;
        if (c == 0xFFD8D8D8) return 0x30FFFFFF; // row hover
        return c;
    }

    /** Text in the in-world window: flat dark text in the creative look, white shadowed text in the Config look. */
    private static void cText(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        if (CFG_STYLE) Ui.draw(g, s, x, y, styleColor(color));
        else Ui.drawFlat(g, s, x, y, color);
    }

    /** Raised box: highlight on top/left, shadow on bottom/right. */
    private static void raised(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill) {
        if (CFG_STYLE) {
            // Config look: dark see-through box with a 1px outline (white when hovered or selected)
            boolean strong = fill == P_BG || fill == BTN_FILL_HOVER || fill == 0xFFE6E6E6;
            int f = fill == 0xFFC03030 ? 0xC0A02020
                    : fill == P_BG || fill == 0xFFE6E6E6 ? Ui.BTN_FILL_ACTIVE
                    : fill == BTN_FILL_HOVER ? Ui.BTN_FILL_HOVER : Ui.BTN_FILL;
            g.fill(x, y, x + w, y + h, f);
            Ui.outline(g, x, y, w, h, strong || fill == 0xFFC03030 ? Ui.BTN_BORDER_HOVER : Ui.BTN_BORDER);
            return;
        }
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w - 1, y + 1, P_LIGHT);
        g.fill(x, y, x + 1, y + h - 1, P_LIGHT);
        g.fill(x + 1, y + h - 1, x + w, y + h, P_SHADOW);
        g.fill(x + w - 1, y + 1, x + w, y + h, P_SHADOW);
    }

    /** Sunken box (inventory slot style): dark on top/left, white on bottom/right. */
    private static void sunken(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill) {
        if (CFG_STYLE) {
            // Config look: plain dark see-through fill, like the Config screen's slots and rows
            int f = fill == ROW_FILL_HOVER ? 0x90101010 : fill == ROW_FILL ? 0x70000000 : 0x60000000;
            g.fill(x, y, x + w, y + h, f);
            if (fill == ROW_FILL_HOVER) Ui.outline(g, x, y, w, h, 0x60FFFFFF);
            return;
        }
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w - 1, y + 1, SLOT_DARK);
        g.fill(x, y, x + 1, y + h - 1, SLOT_DARK);
        g.fill(x + 1, y + h - 1, x + w, y + h, P_LIGHT);
        g.fill(x + w - 1, y + 1, x + w, y + h, P_LIGHT);
    }

    /** The creative-inventory window: black outline with cut corners, 2px bevel, light grey fill. */
    private static void creativePanel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        if (CFG_STYLE) return; // Config look: no window, just the blurred world behind
        g.fill(x0, y0 - 1, x1, y0, P_OUTLINE);
        g.fill(x0, y1, x1, y1 + 1, P_OUTLINE);
        g.fill(x0 - 1, y0, x0, y1, P_OUTLINE);
        g.fill(x1, y0, x1 + 1, y1, P_OUTLINE);
        g.fill(x0, y0, x1, y1, P_BG);
        g.fill(x0, y0, x1 - 2, y0 + 2, P_LIGHT);
        g.fill(x0, y0, x0 + 2, y1 - 2, P_LIGHT);
        g.fill(x0 + 2, y1 - 2, x1, y1, P_SHADOW);
        g.fill(x1 - 2, y0 + 2, x1, y1, P_SHADOW);
    }

    private void renderClassic(GuiGraphicsExtractor g, int mx, int my) {
        // always laid out at full size; Window Size scales the finished window (see render)
        px0 = 8;
        py0 = 8;
        px1 = width - 8;
        py1 = height - 8;
        CFG_STYLE = GuiPrefs.guiStyleIndex() == 1;
        creativePanel(g, px0, py0, px1, py1);

        int tx = px0 + 6;
        if (CFG_STYLE) for (Tab t : Tab.values()) tx = classicTab(g, tx, t, mx, my);
        else tx = classicTabsEnd();
        String title = "Reliable GUI";
        int titleX = px1 - 8 - Ui.width(title);
        if (titleX > tx + 8) cText(g, title, titleX, py0 + 9, TEXT_DARK);
        // divider under the tabs: engraved in the creative look, the Config screen's separator otherwise
        if (CFG_STYLE) {
            g.fill(px0, py0 + 24, px1, py0 + 25, 0x99FFFFFF);
            g.fill(px0, py0 + 25, px1, py0 + 26, 0xBF000000);
        } else {
            // creative look: the edge the tabs stand on (black line, white highlight); drawn before the
            // tabs so the open tab can run through it into the window
            g.fill(px0 + 2, py0 + 24, px1 - 2, py0 + 25, P_OUTLINE);
            g.fill(px0 + 2, py0 + 25, px1 - 2, py0 + 26, P_LIGHT);
        }

        if (!CFG_STYLE) {
            int x = px0 + 6;
            for (Tab t : Tab.values()) x = classicTab(g, x, t, mx, my);
        }

        switch (tab) {
            case ITEMS -> classicItems(g, mx, my);
            case RECIPES -> classicRecipes(g, mx, my);
            case SETTINGS -> classicSettings(g, mx, my);
        }

        if (statusShowing()) {
            // same two-line area as the hint, which steps aside while this is visible
            int maxW = px1 - px0 - 16;
            List<String> lines = Ui.wrapLines(status, maxW);
            for (int i = 0; i < lines.size() && i < 2; i++) {
                cText(g, Ui.clip(lines.get(i), maxW), px0 + 8, py1 - 24 + i * 10, onLight(statusColor));
            }
        }
    }

    private int classicTab(GuiGraphicsExtractor g, int x, Tab t, int mx, int my) {
        if (GuiPrefs.tabIcons()) return classicIconTab(g, x, t, mx, my);
        int w = Ui.width(t.label) + 16;
        int y = py0 + 5;
        boolean active = tab == t;
        boolean hover = in(mx, my, x, y, w, 16);
        if (CFG_STYLE) {
            raised(g, x, y, w, 16, active ? P_BG : (hover ? BTN_FILL_HOVER : TAB_IDLE));
            cText(g, t.label, x + 8, y + 4, active ? TEXT_DARK : TEXT_MID);
            if (!active) hits.add(new Hit(x, y, w, 16, () -> switchTab(t)));
        } else {
            // Creative style: coloured like the creative inventory's tabs (open tab light, others darker)
            int h = py0 + TAB_EDGE - y;
            connectedTab(g, x, y, w, active, hover);
            Ui.drawFlat(g, t.label, x + 8, y + 5, TEXT_DARK);
            if (!active) hits.add(new Hit(x, y, w, h, () -> switchTab(t)));
        }
        return x + w + 4;
    }

    /** Row (from the window top) of the edge under the tabs in the creative look. */
    private static final int TAB_EDGE = 24;

    /**
     * Creative-inventory tab that reaches down to the edge under the header. Idle tabs stand on that edge;
     * the open tab runs through it, so it joins the window below like the creative inventory's open tab.
     */
    private void connectedTab(GuiGraphicsExtractor g, int x, int y, int w, boolean active, boolean hover) {
        int edge = py0 + TAB_EDGE;
        g.fill(x, y - 1, x + w, y, P_OUTLINE);
        g.fill(x - 1, y, x, edge, P_OUTLINE);
        g.fill(x + w, y, x + w + 1, edge, P_OUTLINE);
        int bottom = active ? edge + 2 : edge;
        g.fill(x, y, x + w, bottom, creativeTabFill(active, hover));
        g.fill(x, y, x + w - 1, y + 1, P_LIGHT);
        g.fill(x, y, x + 1, bottom, P_LIGHT);
        g.fill(x + w - 1, y + 1, x + w, active ? edge + 1 : edge, P_SHADOW);
    }

    /** Where the tab row ends (for placing the title) without drawing the tabs. */
    private int classicTabsEnd() {
        int x = px0 + 6;
        for (Tab t : Tab.values()) {
            x += (GuiPrefs.tabIcons() ? 20 : Ui.width(t.label) + 16) + 4;
        }
        return x;
    }

    /** Creative inventory tab colours: the open tab matches the window, the others are darker grey. */
    private static int creativeTabFill(boolean active, boolean hover) {
        return active ? P_BG : hover ? TAB_IDLE : SLOT_FILL;
    }

    /** Light creative-inventory tab: black outline, light grey face with white/dark bevels; whiter when lit. */
    private static void creativeTab(GuiGraphicsExtractor g, int x, int y, int w, boolean lit) {
        creativeTab(g, x, y, w, 16, lit);
    }

    private static void creativeTab(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean lit) {
        creativeTab(g, x, y, w, h, lit ? 0xFFE6E6E6 : P_BG);
    }

    private static void creativeTab(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill) {
        g.fill(x, y - 1, x + w, y, P_OUTLINE);
        g.fill(x, y + h, x + w, y + h + 1, P_OUTLINE);
        g.fill(x - 1, y, x, y + h, P_OUTLINE);
        g.fill(x + w, y, x + w + 1, y + h, P_OUTLINE);
        raised(g, x, y, w, h, fill);
    }

    /** Tab drawn as an icon: chest = Items, crafting table = Recipes, command block = Settings. */
    private int classicIconTab(GuiGraphicsExtractor g, int x, Tab t, int mx, int my) {
        // square 20x20 tab, filling the header from just under the window edge to just above the divider
        int size = 20;
        int y = py0 + 3;
        boolean active = tab == t;
        boolean hover = in(mx, my, x, y, size, size);
        if (CFG_STYLE) {
            raised(g, x, y, size, size, active ? P_BG : (hover ? BTN_FILL_HOVER : TAB_IDLE));
        } else {
            // Creative style: coloured like the creative inventory's icon tabs (open tab light, others darker)
            connectedTab(g, x, y, size, active, hover);
        }
        // All three icons look the same size: full blocks are drawn at 14px; the chest's model is only
        // 14/16 of a block, so it is drawn at the full 16px to match.
        switch (t) {
            case ITEMS -> renderScaledItem(g, tabIcon(0), x + 2, y + 2, 1.0f);
            case RECIPES -> renderScaledItem(g, tabIcon(1), x + 3, y + 3, 0.875f);
            case SETTINGS -> renderScaledItem(g, tabIcon(2), x + 3, y + 3, 0.875f);
        }
        int w = size;
        int hitH = CFG_STYLE ? size : py0 + TAB_EDGE - y;
        if (!active) hits.add(new Hit(x, y, size, hitH, () -> switchTab(t)));
        if (hover) setGuiTooltip(List.of(Ui.text(t.label)), mx, my);
        return x + w + 4;
    }

    private static ItemStack[] TAB_ICONS = null;

    private static ItemStack tabIcon(int i) {
        if (TAB_ICONS == null) {
            try {
                TAB_ICONS = new ItemStack[]{new ItemStack(Items.CHEST), new ItemStack(Items.CRAFTING_TABLE),
                        new ItemStack(Items.COMMAND_BLOCK)};
            } catch (Throwable t) {
                return ItemStack.EMPTY; // item data not loaded (outside a world); try again next time
            }
        }
        return TAB_ICONS[i];
    }

    private static int classicButtonWidth(String label) {
        return Ui.width(label) + 12;
    }

    private int classicButton(GuiGraphicsExtractor g, int x, int y, String label, int textColor, int mx, int my, boolean enabled, Runnable action) {
        int w = classicButtonWidth(label);
        boolean hover = enabled && in(mx, my, x, y, w, 16);
        if (CFG_STYLE) {
            raised(g, x, y, w, 16, hover ? BTN_FILL_HOVER : BTN_FILL);
            cText(g, label, x + 6, y + 4, enabled ? onLight(textColor) : 0xFF8A8A8A);
        } else {
            stoneButton(g, x, y, w, 16, hover, enabled);
            Ui.draw(g, label, x + 6, y + 4, enabled ? onStone(textColor) : 0xFFA0A0A0);
        }
        if (enabled) hits.add(new Hit(x, y, w, 16, action));
        return w;
    }

    /** Lays out a search box plus buttons on one row so nothing overlaps; returns the search box width. */
    private int classicSearchWidth(String... buttonLabels) {
        int buttons = 0;
        for (String l : buttonLabels) buttons += classicButtonWidth(l) + 6;
        int avail = px1 - px0 - 16;
        return Math.max(80, Math.min(240, avail - buttons));
    }

    private boolean statusShowing() {
        return !status.isEmpty() && System.currentTimeMillis() - statusAt < 6000;
    }

    /**
     * Hint text at the bottom of the window. It wraps onto a second line instead of being cut off; a status
     * message (shown for a few seconds after an action) takes this space over while it is visible.
     */
    private void classicHint(GuiGraphicsExtractor g, String text, int color) {
        if (statusShowing()) return;
        int maxW = px1 - px0 - 16;
        List<String> lines = Ui.wrapLines(text, maxW);
        for (int i = 0; i < lines.size() && i < 2; i++) {
            String line = lines.get(i);
            if (i == 1 && lines.size() > 2) line = Ui.clip(line + " ...", maxW);
            cText(g, Ui.clip(line, maxW), px0 + 8, py1 - 24 + i * 10, onLight(color));
        }
    }

    /** Creative-style scrollbar: sunken track with a raised grey knob. */
    private void classicScrollbar(GuiGraphicsExtractor g, int x, int y0, int y1, int scroll, int maxScroll, int visible, int total,
                                  IntConsumer setScroll) {
        if (maxScroll <= 0) return;
        int h = y1 - y0 - 2;
        int barH = Math.max(12, h * visible / Math.max(1, total));
        int barY = y0 + 1 + (h - barH) * scroll / maxScroll;
        boolean active = draggingBar != null && draggingBar.x == x - 2 && draggingBar.trackTop == y0 + 1;
        if (CFG_STYLE) {
            g.fill(x, y0, x + 4, y1, 0x80000000);
            g.fill(x, barY, x + 4, barY + barH, active ? 0xFFFFFFFF : 0xFFA0A0A0);
            g.fill(x, barY, x + 3, barY + barH - 1, active ? 0xFFFFFFFF : 0xFFC6C6C6);
        } else {
            sunken(g, x - 1, y0, 6, y1 - y0, SLOT_FILL);
            raised(g, x, barY, 4, barH, active ? 0xFFE6E6E6 : P_BG);
        }
        scrollBars.add(new ScrollBar(x - 2, 8, y0, y1, y0 + 1, h, barH, maxScroll, setScroll));
    }

    /** Inventory slot drawn in the same 18px cell the old layout used. */
    private static void slot(GuiGraphicsExtractor g, int x, int y, boolean hover) {
        sunken(g, x, y, SLOT - 1, SLOT - 1, SLOT_FILL);
        if (hover) g.fill(x + 1, y + 1, x + SLOT - 2, y + SLOT - 2, 0x80FFFFFF);
    }

    // ---------------------------------------------------------------- in-world Items tab: icon size menu

    /** Icon scales offered by the ≡ menu; the slot is the scaled 16px icon plus a 1px border on each side. */
    private static final float[] ICON_SCALES = {1.0f, 1.5f, 2.0f, 2.5f, 3.0f};
    private static final String[] ICON_SCALE_NAMES = {"Small (1x)", "Medium (1.5x)", "Large (2x)", "Larger (2.5x)", "Huge (3x)"};
    private boolean sizeMenuOpen = false;
    private int sizeMenuX, sizeMenuY, sizeMenuW, sizeMenuH;
    private int menuBtnX = -100, menuBtnY = -100;

    private static int iconPixels(int scaleIndex) {
        return Math.round(16 * ICON_SCALES[scaleIndex]);
    }

    /** Draws the three-line menu button. */
    private void classicMenuButton(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
        boolean hover = in(mx, my, x, y, 16, 16);
        if (CFG_STYLE) {
            raised(g, x, y, 16, 16, sizeMenuOpen ? BTN_FILL_HOVER : (hover ? BTN_FILL_HOVER : BTN_FILL));
        } else {
            stoneButton(g, x, y, 16, 16, hover || sizeMenuOpen, true);
        }
        int lineColor = CFG_STYLE ? styleColor(TEXT_DARK) : 0xFFFFFFFF;
        for (int i = 0; i < 3; i++) {
            if (!CFG_STYLE) g.fill(x + 5, y + 5 + i * 3, x + 13, y + 6 + i * 3, 0xFF3F3F3F); // shadow, like button text
            g.fill(x + 4, y + 4 + i * 3, x + 12, y + 5 + i * 3, lineColor);
        }
        hits.add(new Hit(x, y, 16, 16, () -> sizeMenuOpen = !sizeMenuOpen));
        if (hover && !sizeMenuOpen) {
            setGuiTooltip(List.of(Ui.text("Icon size")), mx, my);
        }
    }

    /** Dropdown listing the icon sizes, drawn above everything else in the tab. */
    private void classicSizeMenu(GuiGraphicsExtractor g, int rightX, int y, int mx, int my) {
        int rowH = 14;
        int w = 0;
        for (String n : ICON_SCALE_NAMES) w = Math.max(w, Ui.width(n));
        w += 20;
        int h = ICON_SCALE_NAMES.length * rowH + 4;
        int x = rightX - w;
        sizeMenuX = x;
        sizeMenuY = y;
        sizeMenuW = w;
        sizeMenuH = h;
        g.nextStratum(); // pop-up menu: its own layer, above everything drawn so far
        g.pose().pushMatrix();
        if (CFG_STYLE) {
            g.fill(x, y, x + w, y + h, 0xF0101010); // opaque enough to read over the item grid
            Ui.outline(g, x, y, w, h, Ui.BTN_BORDER);
        } else {
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, P_OUTLINE);
            raised(g, x, y, w, h, P_BG);
        }
        int current = GuiPrefs.iconScaleIndex();
        for (int i = 0; i < ICON_SCALE_NAMES.length; i++) {
            int ry = y + 2 + i * rowH;
            boolean hover = in(mx, my, x + 2, ry, w - 4, rowH);
            if (hover) g.fill(x + 2, ry, x + w - 2, ry + rowH, styleColor(0xFFD8D8D8));
            if (i == current) cText(g, ">", x + 5, ry + 3, TEXT_DARK);
            cText(g, ICON_SCALE_NAMES[i], x + 13, ry + 3, TEXT_DARK);
            final int index = i;
            hits.add(new Hit(x + 2, ry, w - 4, rowH, () -> {
                GuiPrefs.setIconScaleIndex(index);
                sizeMenuOpen = false;
                itemScroll = 0;
            }));
        }
        g.pose().popMatrix();
    }

    private boolean mouseInSizeMenu(double mx, double my) {
        return sizeMenuOpen && in(mx, my, sizeMenuX - 1, sizeMenuY - 1, sizeMenuW + 2, sizeMenuH + 2);
    }

    private void classicItems(GuiGraphicsExtractor g, int mx, int my) {
        int y = py0 + 31;
        String filterLabel = "Show: " + itemFilter.label;
        String reloadLabel = "Run /reload";
        // room for both buttons plus the 16px ≡ button, each with a 6px gap
        int avail = px1 - px0 - 16 - (classicButtonWidth(filterLabel) + 6) - (classicButtonWidth(reloadLabel) + 6) - (16 + 6);
        int searchW = Math.max(80, Math.min(240, avail));
        itemSearch.renderClassic(g, px0 + 8, y, searchW, 16, hits);
        int x = px0 + 8 + searchW + 6;
        x += classicButton(g, x, y, filterLabel, TEXT_DARK, mx, my, true, () -> {
            itemFilter = ItemFilter.values()[(itemFilter.ordinal() + 1) % ItemFilter.values().length];
            lastItemFilter = itemFilter;
            itemScroll = 0;
            refilterItems();
        }) + 6;
        x += classicButton(g, x, y, reloadLabel, TEXT_DARK, mx, my, online(), () -> {
            ClientPacketListener conn = Minecraft.getInstance().getConnection();
            if (conn != null) {
                GuiPrefs.noteGuiAction();
                conn.sendCommand("reload");
                setStatus("Sent /reload. Creative tabs and recipe viewers refresh when it finishes.", 0xFF5FA8FF);
            }
        }) + 6;
        int menuX = x;
        menuBtnX = menuX;
        menuBtnY = y;
        classicMenuButton(g, menuX, y, mx, my);

        String counts = visibleItems.size() + " shown  |  " + blacklist.size() + " blacklisted"
                + (ruleHidden.isEmpty() ? "" : "  |  " + ruleHidden.size() + " by rules");
        cText(g, Ui.clip(counts, px1 - px0 - 16), px0 + 8, y + 22, TEXT_DARK);

        int scaleIndex = GuiPrefs.iconScaleIndex();
        float scale = ICON_SCALES[scaleIndex];
        int icon = iconPixels(scaleIndex);
        int cell = icon + 2; // 1px slot border on each side, so the icon sits exactly inside

        int gx0 = px0 + 8;
        int gy0 = y + 34;
        int gx1 = px1 - 14;
        int gy1 = py1 - 30;
        int cols = Math.max(1, (gx1 - gx0) / cell);
        int rows = Math.max(1, (gy1 - gy0) / cell);
        int totalRows = (visibleItems.size() + cols - 1) / cols;
        int maxScroll = Math.max(0, totalRows - rows);
        itemScroll = clamp(itemScroll, 0, maxScroll);

        classicHint(g, canRemoveItems
                ? "Click an item to remove it from the game; click again to restore it."
                : "Read-only: you need operator permission to remove or restore items.",
                canRemoveItems ? TEXT_MID : Ui.GOLD);

        boolean menuBlocksMouse = mouseInSizeMenu(mx, my);
        ItemEntry hovered = null;
        int start = itemScroll * cols;
        int end = Math.min(visibleItems.size(), start + rows * cols);
        for (int i = start; i < end; i++) {
            int idx = i - start;
            int sx = gx0 + (idx % cols) * cell;
            int sy = gy0 + (idx / cols) * cell;
            ItemEntry e = visibleItems.get(i);
            sunken(g, sx, sy, cell, cell, SLOT_FILL);
            renderScaledItem(g, e.stack, sx + 1, sy + 1, scale);
            if (!menuBlocksMouse && in(mx, my, sx, sy, cell, cell)) hovered = e;
        }
        addGridHit(gx0, gy0, cols, rows, cell, start, end);

        g.pose().pushMatrix();
        boolean badgeMark = GuiPrefs.removedMarkIndex() == 1;
        for (int i = start; i < end; i++) {
            int idx = i - start;
            int sx = gx0 + (idx % cols) * cell;
            int sy = gy0 + (idx / cols) * cell;
            ItemEntry e = visibleItems.get(i);
            // overlays stay inside the slot border (1px in from each edge)
            if (isRemoved(e)) {
                if (!badgeMark) g.fill(sx + 1, sy + 1, sx + cell - 1, sy + cell - 1, 0x90C01818);
                drawRemovedMark(g, sx + 1, sy + 1, icon, badgeMark);
            } else if (ruleHidden.contains(e.id)) {
                g.fill(sx + 1, sy + 1, sx + cell - 1, sy + cell - 1, 0x80D07010);
            }
            if (hovered == e) g.fill(sx + 1, sy + 1, sx + cell - 1, sy + cell - 1, 0x80FFFFFF);
        }
        g.pose().popMatrix();

        classicScrollbar(g, px1 - 10, gy0, gy0 + rows * cell, itemScroll, maxScroll, rows, totalRows, v -> itemScroll = v);
        if (visibleItems.isEmpty()) cText(g, Ui.clip(emptyItemsText(), gx1 - gx0), gx0, gy0 + 4, TEXT_MID);

        if (sizeMenuOpen) {
            classicSizeMenu(g, Math.min(px1 - 4, menuX + 16), y + 19, mx, my);
        }
        if (hovered != null) setTooltip(itemTooltip(hovered), mx, my);
    }

    /** Renders a 16px item at (x, y) scaled by `scale`, so it fills exactly 16*scale pixels. */
    /**
     * Draws an item icon. In the in-world window at a Window Size other than 100%, the icon is snapped to
     * whole screen pixels at an even pixel size: at in-between sizes, block icons can otherwise pick up a
     * sliver of a neighbouring texture where two faces meet (a thin grey line down the middle).
     */
    private void renderScaledItem(GuiGraphicsExtractor g, ItemStack stack, int x, int y, float scale) {
        float s = classic ? uiScale() : 1f;
        if (s != 1f) {
            double gs = Minecraft.getInstance().getWindow().getGuiScale();
            double k = s * gs; // screen pixels per layout pixel
            // where the icon's corner lands on screen (the window is scaled around the screen centre)
            long rx = Math.round(((x - width / 2.0) * s + width / 2.0) * gs);
            long ry = Math.round(((y - height / 2.0) * s + height / 2.0) * gs);
            long px = Math.max(2, Math.round(16 * scale * k / 2.0) * 2); // even icon size in screen pixels
            float lx = (float) ((rx / gs - width / 2.0) / s + width / 2.0);
            float ly = (float) ((ry / gs - height / 2.0) / s + height / 2.0);
            float sc = (float) (px / (16.0 * k));
            g.pose().pushMatrix();
            g.pose().translate(lx, ly);
            g.pose().scale(sc, sc);
            g.fakeItem(stack, 0, 0);
            g.pose().popMatrix();
            return;
        }
        if (scale == 1.0f) {
            g.fakeItem(stack, x, y);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(scale, scale);
        g.fakeItem(stack, 0, 0);
        g.pose().popMatrix();
    }

    /** Diagonal cross filling a size x size square with a small margin. */
    // Removed-item marks, drawn on a 16x16 pixel grid and scaled to the icon size.
    // X: 2px white X with a black outline. Badge: 9x9 red square in the bottom-right corner with a white X.
    private static int[][] MARK_X = null;

    private static int[][] markX() {
        if (MARK_X != null) return MARK_X;
        boolean[][] core = new boolean[16][16];
        for (int i = 3; i < 13; i++) {
            for (int t = 0; t < 2; t++) {
                if (i + t < 16) core[i][i + t] = true;          // [y][x]
                if (15 - i - t >= 0) core[i][15 - i - t] = true;
            }
        }
        java.util.List<int[]> px = new ArrayList<>();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if (core[y][x]) { px.add(new int[]{x, y, 0xFFFFFFFF}); continue; }
                boolean edge = false;
                for (int dy = -1; dy <= 1 && !edge; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx >= 0 && ny >= 0 && nx < 16 && ny < 16 && core[ny][nx]) { edge = true; break; }
                    }
                if (edge) px.add(new int[]{x, y, 0xFF000000});
            }
        }
        MARK_X = px.toArray(new int[0][]);
        return MARK_X;
    }

    private static void drawRemovedMark(GuiGraphicsExtractor g, int x, int y, int size, boolean badge) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        float s = size / 16f;
        g.pose().scale(s, s);
        if (badge) {
            g.fill(7, 7, 16, 16, 0xFF000000);
            g.fill(8, 8, 15, 15, 0xFFC81E1E);
            for (int i = 2; i < 7; i++) {
                g.fill(7 + i, 7 + i, 8 + i, 8 + i, 0xFFFFFFFF);
                g.fill(15 - i, 7 + i, 16 - i, 8 + i, 0xFFFFFFFF);
            }
        } else {
            for (int[] p : markX()) g.fill(p[0], p[1], p[0] + 1, p[1] + 1, p[2]);
        }
        g.pose().popMatrix();
    }

    private List<Component> itemTooltip(ItemEntry e) {
        List<Component> lines = new ArrayList<>();
        lines.add(Ui.text(e.name));
        lines.add(Ui.text(e.id).withStyle(ChatFormatting.DARK_GRAY));
        boolean removed = isRemoved(e);
        boolean byRule = !removed && ruleHidden.contains(e.id);
        if (pendingItems.containsKey(e.id)) {
            lines.add(Ui.text("Waiting for the server...").withStyle(ChatFormatting.YELLOW));
        } else if (removed) {
            lines.add(Ui.text("Removed").withStyle(ChatFormatting.RED));
        } else if (byRule) {
            lines.add(Ui.text("Removed by a rule file").withStyle(ChatFormatting.GOLD));
        } else {
            lines.add(Ui.text("Available").withStyle(ChatFormatting.GREEN));
        }
        if (byRule) {
            lines.add(Ui.text("Edit config/reliable_remover to change").withStyle(ChatFormatting.GRAY));
        } else if (canRemoveItems) {
            lines.add(Ui.text(removed ? "Click to restore" : "Click to remove").withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Ui.text("Needs operator permission").withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private void classicRecipes(GuiGraphicsExtractor g, int mx, int my) {
        int y = py0 + 31;
        boolean dev = recipeDevMode();
        String modeLabel = showDeletedRecipes ? "Deleted this session (" + DELETED_RECIPES.size() + ")" : "Active recipes";
        String devLabel = dev ? "Dev Mode: ON" : "Dev Mode: OFF";
        boolean gridView = GuiPrefs.recipeGrid();
        String viewLabel = gridView ? "View: Grid" : "View: Row";
        int searchW = classicSearchWidth(modeLabel, devLabel, viewLabel);
        recipeSearch.renderClassic(g, px0 + 8, y, searchW, 16, hits);
        int x = px0 + 8 + searchW + 6;
        x += classicButton(g, x, y, modeLabel, showDeletedRecipes ? Ui.GOLD : TEXT_DARK, mx, my, true, () -> {
            showDeletedRecipes = !showDeletedRecipes;
            recipeScroll = 0;
            refilterRecipes();
        }) + 6;
        x += classicButton(g, x, y, devLabel, dev ? Ui.GREEN : Ui.RED, mx, my, true, () -> {
            try {
                rec().devMode = !rec().devMode;
                com.evandev.reliable_recipes.config.ModConfig.save();
                setStatus(rec().devMode
                        ? "Dev Mode on. On a dedicated server, the server's config must also have it on."
                        : "Dev Mode off. Recipe deletion is disabled.", 0xFF5FA8FF);
            } catch (Throwable t) {
                setStatus("Could not change the Reliable Recipes config.", Ui.RED);
            }
        }) + 6;
        classicButton(g, x, y, viewLabel, TEXT_DARK, mx, my, true, () -> {
            GuiPrefs.setRecipeGrid(!GuiPrefs.recipeGrid());
            recipeScroll = 0;
        });

        cText(g, Ui.clip(visibleRecipes.size() + " shown", px1 - px0 - 16), px0 + 8, y + 22, TEXT_DARK);

        int lx0 = px0 + 8;
        int ly0 = y + 34;
        int lx1 = px1 - 14;
        int ly1 = py1 - 30;
        int rowH = gridView ? GRID_ROW_H : ROW_H;
        int rows = Math.max(1, (ly1 - ly0) / rowH);
        int maxScroll = Math.max(0, visibleRecipes.size() - rows);
        recipeScroll = clamp(recipeScroll, 0, maxScroll);

        String hint = showDeletedRecipes
                ? "Restore works for recipes deleted since the server last started."
                : (dev ? "Delete removes the recipe and saves a rule, so it stays gone. Shift-click skips confirmation."
                       : "Dev Mode is off: turn it on to delete recipes.");
        classicHint(g, hint, TEXT_MID); // same grey as the other hints, Dev Mode on or off

        if (gridView) {
            classicRecipeGrid(g, mx, my, lx0, ly0, lx1, rows);
            classicScrollbar(g, px1 - 10, ly0, ly0 + rows * rowH, recipeScroll, maxScroll, rows, visibleRecipes.size(), v -> recipeScroll = v);
            if (visibleRecipes.isEmpty()) {
                cText(g, Ui.clip(emptyRecipesText(), lx1 - lx0), lx0, ly0 + 4, TEXT_MID);
            }
            return;
        }

        int btnW = 52;
        int ingredientSlots = Math.max(0, Math.min(9, (lx1 - lx0 - btnW - 200) / 18));
        int ingX0 = lx1 - btnW - 10 - ingredientSlots * 18 + 1;
        int textX = lx0 + 24;
        int textMaxW = (ingredientSlots > 0 ? ingX0 - 10 : lx1 - btnW - 8) - textX;
        long now = System.currentTimeMillis();

        for (int i = 0; i < rows && recipeScroll + i < visibleRecipes.size(); i++) {
            RecipeEntry r = visibleRecipes.get(recipeScroll + i);
            int ry = ly0 + i * ROW_H;
            boolean rowHover = in(mx, my, lx0, ry, lx1 - lx0, ROW_H - 2);
            sunken(g, lx0, ry, lx1 - lx0, ROW_H - 2, rowHover ? ROW_FILL_HOVER : ROW_FILL);

            // 16px slot with a 14px icon, leaving a 1px gap inside the 20px row on every side
            sunken(g, lx0 + 3, ry + 2, 16, 16, SLOT_FILL);
            if (!r.output.isEmpty()) renderScaledItem(g, r.output, lx0 + 4, ry + 3, ROW_ICON_SCALE);
            if (in(mx, my, lx0 + 3, ry + 2, 16, 16) && !r.output.isEmpty()) {
                setTooltip(List.of(Ui.text(r.outputName), Ui.text(r.outputId).withStyle(ChatFormatting.DARK_GRAY)), mx, my);
            }

            String line1 = r.outputName + (r.output.getCount() > 1 ? " x" + r.output.getCount() : "");
            String line2 = r.id + "  [" + r.type + "]";
            cText(g, Ui.clip(line1, textMaxW), textX, ry + 2, TEXT_DARK);
            cText(g, Ui.clip(line2, textMaxW), textX, ry + 11, TEXT_MID);
            if (in(mx, my, textX, ry, Math.max(0, textMaxW), ROW_H - 2)) {
                setTooltip(List.of(Ui.text(line1), Ui.text(r.id).withStyle(ChatFormatting.GRAY),
                        Ui.text("Type: " + r.type).withStyle(ChatFormatting.DARK_GRAY)), mx, my);
            }

            for (int k = 0; k < ingredientSlots && k < r.ingredients().size(); k++) {
                ItemStack[] options = r.ingredients().get(k);
                int ix = ingX0 + k * 18;
                // 16px slot with a 14px icon so it sits inside the row with a gap all round
                sunken(g, ix, ry + 2, 16, 16, SLOT_FILL);
                ItemStack shown = options[(int) ((now / 1000) % options.length)];
                renderScaledItem(g, shown, ix + 1, ry + 3, ROW_ICON_SCALE);
                if (in(mx, my, ix, ry + 2, 16, 16)) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(Ui.text(safeName(shown, "?")));
                    if (options.length > 1) {
                        lines.add(Ui.text("(one of " + options.length + " items)").withStyle(ChatFormatting.GRAY));
                    }
                    setTooltip(lines, mx, my);
                }
            }

            int bx = lx1 - btnW - 4; // 4px gap to the row's right edge
            int by = ry + 3;
            boolean bHover = in(mx, my, bx, by, btnW, 15);
            if (showDeletedRecipes) {
                DeletedRecipe d = findDeleted(r.id);
                boolean restoring = d != null && d.restoring;
                String lbl = restoring ? "..." : "Restore";
                rowButton(g, bx, by, btnW, 15, lbl, bHover && !restoring, !restoring, false, C_GREEN_DARK);
                if (!restoring) {
                    final RecipeEntry entry = r;
                    hits.add(new Hit(bx, by, btnW, 15, () -> restoreRecipe(entry)));
                }
            } else {
                boolean armed = r.id.equals(armedRecipe) && now - armedAt < 3000;
                String lbl = armed ? "Confirm" : "Delete";
                rowButton(g, bx, by, btnW, 15, lbl, bHover, true, armed, 0xFF000000);
                final RecipeEntry entry = r;
                hits.add(new Hit(bx, by, btnW, 15, () -> deleteRecipe(entry)));
            }
        }

        classicScrollbar(g, px1 - 10, ly0, ly0 + rows * ROW_H, recipeScroll, maxScroll, rows, visibleRecipes.size(), v -> recipeScroll = v);
        if (visibleRecipes.isEmpty()) {
            cText(g, Ui.clip(emptyRecipesText(), lx1 - lx0), lx0, ly0 + 4, TEXT_MID);
        }
    }


    // ---------------------------------------------------------------- in-world Recipes tab: 3x3 grid view

    private static final int GRID_ROW_H = 60;
    /** Row view draws icons at 14px (16 * 0.875) inside 16px slots. */
    private static final float ROW_ICON_SCALE = 0.875f;

    /** Recipes laid out like the crafting table: name on the left, 3x3 grid, arrow, big output slot, button. */
    private void classicRecipeGrid(GuiGraphicsExtractor g, int mx, int my, int lx0, int ly0, int lx1, int rows) {
        int btnW = 52;
        long now = System.currentTimeMillis();
        for (int i = 0; i < rows && recipeScroll + i < visibleRecipes.size(); i++) {
            RecipeEntry r = visibleRecipes.get(recipeScroll + i);
            int ry = ly0 + i * GRID_ROW_H;
            int rh = GRID_ROW_H - 2;
            boolean rowHover = in(mx, my, lx0, ry, lx1 - lx0, rh);
            sunken(g, lx0, ry, lx1 - lx0, rh, rowHover ? ROW_FILL_HOVER : ROW_FILL);

            int bx = lx1 - btnW - 8; // 8px gap to the row's right edge
            int by = ry + (rh - 15) / 2;
            int outX = bx - 12 - 26;
            int outY = ry + (rh - 26) / 2;
            int arrowX = outX - 8 - 22;
            int gridX = arrowX - 8 - 54;
            int gridY = ry + 2;
            int textX = lx0 + 6;
            int textMaxW = gridX - 10 - textX;

            // name and id
            String line1 = r.outputName + (r.output.getCount() > 1 ? " x" + r.output.getCount() : "");
            cText(g, Ui.clip(line1, textMaxW), textX, ry + 6, TEXT_DARK);
            cText(g, Ui.clip(r.id, textMaxW), textX, ry + 18, TEXT_MID);
            cText(g, Ui.clip("[" + r.type + "]", textMaxW), textX, ry + 30, TEXT_MID);
            if (in(mx, my, textX, ry, Math.max(0, textMaxW), rh)) {
                setTooltip(List.of(Ui.text(line1), Ui.text(r.id).withStyle(ChatFormatting.GRAY),
                        Ui.text("Type: " + r.type).withStyle(ChatFormatting.DARK_GRAY)), mx, my);
            }

            // 3x3 grid: every cell is a full 18px slot with the 16px icon inside its border
            for (int c = 0; c < 9; c++) {
                int sx = gridX + (c % 3) * 18;
                int sy = gridY + (c / 3) * 18;
                sunken(g, sx, sy, 18, 18, SLOT_FILL);
                ItemStack[] options = r.grid()[c];
                if (options == null) continue;
                ItemStack shown = options[(int) ((now / 1000) % options.length)];
                renderScaledItem(g, shown, sx + 1, sy + 1, 1.0f);
                if (in(mx, my, sx, sy, 18, 18)) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(Ui.text(safeName(shown, "?")));
                    if (options.length > 1) {
                        lines.add(Ui.text("(one of " + options.length + " items)").withStyle(ChatFormatting.GRAY));
                    }
                    setTooltip(lines, mx, my);
                }
            }

            if (CFG_STYLE && GuiPrefs.gridLines()) drawGridLines(g, gridX, gridY);

            drawCraftingArrow(g, arrowX, ry + rh / 2);

            // big output slot, like the crafting table's result slot
            sunken(g, outX, outY, 26, 26, SLOT_FILL);
            if (CFG_STYLE && GuiPrefs.gridLines()) hairlineBox(g, outX, outY, 26, 26, GRID_LINE);
            if (!r.output.isEmpty()) {
                renderScaledItem(g, r.output, outX + 5, outY + 5, 1.0f);
                if (r.output.getCount() > 1) {
                    String count = String.valueOf(r.output.getCount());
                    // in the slot's bottom-right corner, inside the border (text + shadow end 1px short of it),
                    // drawn well above the item model so no part of the block can cover it
                    g.pose().pushMatrix();
                                Ui.draw(g, count, outX + 23 - Ui.width(count), outY + 15, 0xFFFFFFFF);
                    g.pose().popMatrix();
                }
                if (in(mx, my, outX, outY, 26, 26)) {
                    setTooltip(List.of(Ui.text(r.outputName), Ui.text(r.outputId).withStyle(ChatFormatting.DARK_GRAY)), mx, my);
                }
            }

            // action button, vertically centred
            boolean bHover = in(mx, my, bx, by, btnW, 15);
            if (showDeletedRecipes) {
                DeletedRecipe d = findDeleted(r.id);
                boolean restoring = d != null && d.restoring;
                String lbl = restoring ? "..." : "Restore";
                rowButton(g, bx, by, btnW, 15, lbl, bHover && !restoring, !restoring, false, C_GREEN_DARK);
                if (!restoring) {
                    final RecipeEntry entry = r;
                    hits.add(new Hit(bx, by, btnW, 15, () -> restoreRecipe(entry)));
                }
            } else {
                boolean armed = r.id.equals(armedRecipe) && now - armedAt < 3000;
                String lbl = armed ? "Confirm" : "Delete";
                rowButton(g, bx, by, btnW, 15, lbl, bHover, true, armed, 0xFF000000);
                final RecipeEntry entry = r;
                hits.add(new Hit(bx, by, btnW, 15, () -> deleteRecipe(entry)));
            }
        }
    }

    /** Faint see-through white for the Config look's grid lines. */
    private static final int GRID_LINE = 0x50FFFFFF;

    /** How many real screen pixels one layout pixel covers (GUI scale times the Window Size scale). */
    private float pixelsPerUnit() {
        double gui = Minecraft.getInstance().getWindow().getGuiScale();
        return (float) Math.max(1.0, gui * uiScale());
    }

    /**
     * Config look: hairlines (one real screen pixel wide) between the 3x3 cells, with no border around the grid. They sit on the
     * cell edges, outside the 16px icons, so they never cover an item.
     */
    private void drawGridLines(GuiGraphicsExtractor g, int gridX, int gridY) {
        float k = pixelsPerUnit();
        int size = Math.round(54 * k);
        g.pose().pushMatrix();
        g.pose().translate((float) gridX, (float) gridY);
        g.pose().scale(1f / k, 1f / k); // draw in real pixels from here on
        // only the two inner lines each way: no outer square around the grid
        // 2 real pixels wide, centred on the line between two cells; horizontal lines skip the crossings
        // so the see-through colour isn't drawn twice there
        int a = Math.round(18 * k), b = Math.round(36 * k);
        for (int off : new int[]{a, b}) g.fill(off - 1, 0, off + 1, size, GRID_LINE); // vertical
        for (int off : new int[]{a, b}) {
            g.fill(0, off - 1, a - 1, off + 1, GRID_LINE);
            g.fill(a + 1, off - 1, b - 1, off + 1, GRID_LINE);
            g.fill(b + 1, off - 1, size, off + 1, GRID_LINE);
        }
        g.pose().popMatrix();
    }

    /** One-real-pixel outline of a box given in layout coordinates. */
    private void hairlineBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        float k = pixelsPerUnit();
        int pw = Math.round(w * k);
        int ph = Math.round(h * k);
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(1f / k, 1f / k);
        g.fill(0, 0, pw, 1, color);
        g.fill(0, ph - 1, pw, ph, color);
        g.fill(0, 1, 1, ph - 1, color);
        g.fill(pw - 1, 1, pw, ph - 1, color);
        g.pose().popMatrix();
    }

    /** Grey crafting-table style arrow, 22px wide, centred on y. */
    private static void drawCraftingArrow(GuiGraphicsExtractor g, int x, int y) {
        int c = SLOT_FILL;
        g.fill(x, y - 2, x + 15, y + 2, c);
        for (int i = 0; i < 7; i++) {
            g.fill(x + 15 + i, y - 7 + i, x + 16 + i, y + 7 - i, c);
        }
    }

    /**
     * One full-width column of whole rows (headers and switches). Scrolls by row, so a row is either
     * fully drawn or not drawn at all, and labels get the whole panel width.
     */
    private void classicSettings(GuiGraphicsExtractor g, int mx, int my) {
        int top = py0 + 32;
        int bottom = py1 - 30;
        int x = px0 + 8;
        int w = px1 - px0 - 30;

        List<Object> rows = new ArrayList<>();
        rows.add("Reliable GUI");
        rows.addAll(guiOptions);
        rows.add("");
        rows.add("Reliable Remover");
        rows.addAll(removerToggles);
        rows.add("");
        rows.add("Reliable Recipes");
        rows.addAll(recipeToggles);

        // rows can differ in height (headings get extra room below them), so work out how many fit
        int avail = bottom - top;
        int fitFromEnd = 0;
        for (int i = rows.size() - 1, used = 0; i >= 0; i--) {
            used += settingsRowH(rows.get(i));
            if (used > avail) break;
            fitFromEnd++;
        }
        int maxScroll = Math.max(0, rows.size() - Math.max(1, fitFromEnd));
        settingsScroll = clamp(settingsScroll, 0, maxScroll);

        int visible = 0;
        int y = top;
        for (int idx = settingsScroll; idx < rows.size(); idx++) {
            Object row = rows.get(idx);
            int rh = settingsRowH(row);
            if (y + rh > bottom && visible > 0) break;
            visible++;
            int rowY = y;
            y += rh;
            if (row instanceof String header) {
                if (!header.isEmpty()) cHeading(g, header, x, rowY + 3);
                continue;
            }
            drawSettingsRow(g, row, x, rowY, w, mx, my);
        }
        int trackEnd = top + (avail / CLASSIC_ROW_H) * CLASSIC_ROW_H;
        classicScrollbar(g, px1 - 10, top, trackEnd, settingsScroll, maxScroll, visible, rows.size(), v -> settingsScroll = v);
        classicHint(g, "Changes save to your config folder. In multiplayer, the server's config is what counts.", TEXT_MID);
    }

    /** Extra space under a section heading, so it doesn't sit right on the first button. */
    private static final int HEADING_GAP = 6;

    private static int settingsRowH(Object row) {
        return row instanceof String h && !h.isEmpty() ? CLASSIC_ROW_H + HEADING_GAP : CLASSIC_ROW_H;
    }

    /** Bold section heading in the in-world settings tab. */
    private static void cHeading(GuiGraphicsExtractor g, String s, int x, int y) {
        if (CFG_STYLE) Ui.draw(g, Ui.bold(s), x, y, styleColor(TEXT_DARK));
        else Ui.drawFlat(g, Ui.bold(s), x, y, TEXT_DARK);
    }

    private void drawSettingsRow(GuiGraphicsExtractor g, Object row, int x, int y, int w, int mx, int my) {
        {
            if (row instanceof Choice c) {
                drawChoiceRow(g, c, x, y, w, mx, my);
                return;
            }
            Toggle t = (Toggle) row;
            boolean value;
            try {
                value = t.get.getAsBoolean();
            } catch (Throwable ex) {
                return;
            }
            boolean hover = in(mx, my, x - 2, y, w + 2, CLASSIC_ROW_H - 1);
            if (hover) g.fill(x - 2, y, x + w, y + CLASSIC_ROW_H - 1, styleColor(0xFFD8D8D8));
            bedrockToggle(g, x, y, value, hover);
            String label = tr(t.key);
            cText(g, Ui.clip(label, w - 32), x + 28, y + 3, TEXT_DARK);
            hits.add(new Hit(x - 2, y, w + 2, CLASSIC_ROW_H - 1, () -> {
                try {
                    t.set.accept(!t.get.getAsBoolean());
                    t.save.run();
                } catch (Throwable ex) {
                    setStatus("Could not save that setting.", Ui.RED);
                }
            }));
            if (hover) {
                List<Component> lines = new ArrayList<>();
                lines.add(Ui.text(label));
                String tipKey = t.key + ".tooltip";
                String tip = tr(tipKey);
                if (!tip.equals(tipKey)) {
                    for (String line : Ui.wrapLines(tip, 220)) lines.add(Ui.text(line).withStyle(ChatFormatting.GRAY));
                }
                setGuiTooltip(lines, mx, my);
            }
        }
    }

    // ---------------------------------------------------------------- shared helpers

    private void drawScrollbar(GuiGraphicsExtractor g, int x, int y0, int y1, int scroll, int maxScroll, int visible, int total,
                               IntConsumer setScroll) {
        if (maxScroll <= 0) return;
        g.fill(x, y0, x + 4, y1, 0x80000000);
        int h = y1 - y0;
        int barH = Math.max(12, h * visible / Math.max(1, total));
        int barY = y0 + (h - barH) * scroll / maxScroll;
        g.fill(x, barY, x + 4, barY + barH, 0xFFA0A0A0);
        g.fill(x, barY, x + 3, barY + barH - 1, 0xFFC6C6C6);
        scrollBars.add(new ScrollBar(x - 2, 8, y0, y1, y0, h, barH, maxScroll, setScroll));
    }

    // ---------------------------------------------------------------- draggable scrollbars

    /**
     * A scrollbar drawn this frame. The knob (barH tall) moves over `travel` pixels starting at trackTop;
     * clicks anywhere in [x, x+w) x [y0, y1) grab it.
     */
    private record ScrollBar(int x, int w, int y0, int y1, int trackTop, int trackH, int barH, int maxScroll,
                             IntConsumer set) {
        int knobY(int scroll) {
            return trackTop + (trackH - barH) * scroll / Math.max(1, maxScroll);
        }

        /** Sets the scroll so the knob's grab point follows the mouse. */
        void dragTo(double mouseY, double grabOffset) {
            int travel = trackH - barH;
            if (travel <= 0) return;
            double t = (mouseY - grabOffset - trackTop) / travel;
            t = Math.max(0, Math.min(1, t));
            set.accept((int) Math.round(t * maxScroll));
        }
    }

    private final List<ScrollBar> scrollBars = new ArrayList<>();
    private ScrollBar draggingBar = null;
    private double dragGrabOffset = 0;

    private int currentScroll() {
        return switch (tab) {
            case ITEMS -> itemScroll;
            case RECIPES -> recipeScroll;
            case SETTINGS -> settingsScroll;
        };
    }

    /** Starts a drag if the click is on a scrollbar: on the knob it grabs it, on the track it jumps there. */
    private boolean clickScrollbar(double mx, double my) {
        for (ScrollBar b : scrollBars) {
            if (!in(mx, my, b.x, b.y0, b.w, b.y1 - b.y0)) continue;
            int knobY = b.knobY(currentScroll());
            dragGrabOffset = (my >= knobY && my < knobY + b.barH) ? my - knobY : b.barH / 2.0;
            draggingBar = b;
            b.dragTo(my, dragGrabOffset);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mx = toLayoutX(event.x());
        double my = toLayoutY(event.y());
        int button = event.button();
        if (draggingBar != null && button == 0) {
            draggingBar.dragTo(my, dragGrabOffset);
            return true;
        }
        if (draggingSlider != null && button == 0) {
            moveSlider(draggingSlider, mx);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        int button = event.button();
        if (button == 0 && (draggingBar != null || draggingSlider != null)) {
            if (draggingSlider != null && !draggingSlider.live() && sliderPreview >= 0) {
                draggingSlider.choice().set().accept(sliderPreview);
            }
            draggingBar = null;
            draggingSlider = null;
            sliderPreview = -1;
            return true;
        }
        return false;
    }

    /** true when the current tooltip describes the GUI itself (settings, buttons) rather than an item or recipe. */
    private boolean tooltipIsGui = false;

    /** Item and recipe tooltips (names, IDs, status, ingredients); shown when "Show Item/Recipe Tooltips" is on. */
    private void setTooltip(List<Component> lines, int x, int y) {
        tooltip = lines;
        tooltipX = x;
        tooltipY = y;
        tooltipIsGui = false;
    }

    /** Tooltips that explain the GUI (setting descriptions, button hints); shown when "Show GUI Tooltips" is on. */
    private void setGuiTooltip(List<Component> lines, int x, int y) {
        setTooltip(lines, x, y);
        tooltipIsGui = true;
    }

    private boolean tooltipAllowed() {
        return tooltipIsGui ? GuiPrefs.guiTooltips() : GuiPrefs.itemTooltips();
    }

    private void setStatus(String s, int color) {
        status = s;
        statusColor = color;
        statusAt = System.currentTimeMillis();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ================================================================ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = toLayoutX(event.x());
        double my = toLayoutY(event.y());
        int button = event.button();
        TextField active = activeSearch();
        if (button == 1 && active != null && active.contains(mx, my)) {
            active.text = "";
            active.focused = true;
            onSearchChanged();
            return true;
        }
        if (button != 0) return false;
        // an open size menu closes on any click outside it (the ≡ button toggles it itself)
        if (sizeMenuOpen && !mouseInSizeMenu(mx, my) && !in(mx, my, menuBtnX, menuBtnY, 16, 16)) {
            sizeMenuOpen = false;
            return true;
        }
        itemSearch.focused = false;
        recipeSearch.focused = false;
        if (clickScrollbar(mx, my)) return true;
        for (Slider sl : sliders) {
            if (in(mx, my, sl.x, sl.y, sl.w, sl.h)) {
                draggingSlider = sl;
                sliderPreview = -1;
                moveSlider(sl, mx);
                return true;
            }
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (in(mx, my, h.x, h.y, h.w, h.h)) {
                lastClickX = mx;
                lastClickY = my;
                h.action.run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        int d = scrollY > 0 ? -1 : (scrollY < 0 ? 1 : 0);
        switch (tab) {
            case ITEMS -> itemScroll += d * GuiPrefs.scrollRows();
            case RECIPES -> recipeScroll += d * GuiPrefs.scrollRows();
            case SETTINGS -> settingsScroll += classic ? d : d * 16;
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int mods = event.modifiers();
        if (key == 256 && sizeMenuOpen) { // ESC closes the size menu first
            sizeMenuOpen = false;
            return true;
        }
        TextField active = activeSearch();
        if (active != null && active.focused) {
            if (key == 259) { // backspace
                if (!active.text.isEmpty()) {
                    if ((mods & 2) != 0) {
                        String t = active.text.stripTrailing();
                        int cut = t.lastIndexOf(' ');
                        active.text = cut < 0 ? "" : t.substring(0, cut + 1);
                    } else {
                        active.text = active.text.substring(0, active.text.length() - 1);
                    }
                    onSearchChanged();
                }
                return true;
            }
            if (key == 257 || key == 335) { // enter
                active.focused = false;
                return true;
            }
            if (key != 256) return true; // swallow other keys while typing; ESC still closes
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        TextField active = activeSearch();
        int c = event.codepoint();
        if (active == null || c < 32 || c == 127) return false;
        active.focused = true;
        if (active.text.length() < 80) {
            active.text += event.codepointAsString();
            onSearchChanged();
        }
        return true;
    }

    private TextField activeSearch() {
        return switch (tab) {
            case ITEMS -> itemSearch;
            case RECIPES -> recipeSearch;
            default -> null;
        };
    }

    private void onSearchChanged() {
        if (tab == Tab.ITEMS) {
            itemScroll = 0;
            refilterItems();
        } else if (tab == Tab.RECIPES) {
            recipeScroll = 0;
            refilterRecipes();
        }
    }

    // ================================================================ small types

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    /** Where the last click landed, so a single grid-wide click target can work out which slot was hit. */
    private double lastClickX, lastClickY;

    /** One click target for the whole item grid instead of one per slot (fewer objects every frame). */
    private void addGridHit(int gx0, int gy0, int cols, int rows, int cell, int start, int end) {
        hits.add(new Hit(gx0, gy0, cols * cell, rows * cell, () -> {
            int col = (int) Math.floor((lastClickX - gx0) / cell);
            int row = (int) Math.floor((lastClickY - gy0) / cell);
            if (col < 0 || col >= cols || row < 0) return;
            int index = start + row * cols + col;
            if (index >= start && index < end && index < visibleItems.size()) toggleItem(visibleItems.get(index));
        }));
    }

    private record Toggle(String key, BooleanSupplier get, Consumer<Boolean> set, Runnable save) {}

    private static final class ItemEntry {
        final ItemStack stack;
        final String id;
        final String ns;
        final String name;
        final String nameLower;

        ItemEntry(ItemStack stack, String id, String ns, String name) {
            this.stack = stack;
            this.id = id;
            this.ns = ns;
            this.name = name;
            this.nameLower = name.toLowerCase(Locale.ROOT);
        }
    }

    private static final class RecipeEntry {
        String id;
        String ns;
        String type;
        ItemStack output = ItemStack.EMPTY;
        String outputName = "(no item output)";
        String outputId = "";
        /** Kept so ingredients can be looked up later, only for rows that are actually shown. */
        private Recipe<?> recipe;
        private RecipeDisplay display;
        private ContextMap ctx;
        private List<ItemStack[]> ingredients;
        /** 3x3 crafting-grid layout (row-major); null = empty cell. */
        private ItemStack[][] grid;
        String searchText;

        /** Ingredient options in order (resolving tags can be slow, so this runs on first use). */
        List<ItemStack[]> ingredients() {
            if (ingredients == null) resolveIngredients();
            return ingredients;
        }

        ItemStack[][] grid() {
            if (grid == null) resolveIngredients();
            return grid;
        }

        private ItemStack[] stacks(SlotDisplay slot) {
            if (slot == null || ctx == null) return null;
            List<ItemStack> list = slot.resolveForStacks(ctx);
            List<ItemStack> kept = new ArrayList<>();
            for (ItemStack st : list) if (st != null && !st.isEmpty()) kept.add(st);
            return kept.isEmpty() ? null : kept.toArray(new ItemStack[0]);
        }

        private ItemStack[] stacks(Ingredient ing) {
            if (ing == null || ing.isEmpty()) return null;
            return stacks(ing.display());
        }

        private void resolveIngredients() {
            ingredients = new ArrayList<>();
            grid = new ItemStack[9][];
            if (recipe == null && display == null) return;
            try {
                List<ItemStack[]> positioned = new ArrayList<>(); // keeps empty cells as null
                int w = 0, h = 0;
                boolean smithing = false;
                List<SlotDisplay> slots = null;
                if (display instanceof ShapedCraftingRecipeDisplay shaped) {
                    slots = shaped.ingredients();
                    w = shaped.width();
                    h = shaped.height();
                } else if (display instanceof ShapelessCraftingRecipeDisplay shapeless) {
                    slots = shapeless.ingredients();
                } else if (display instanceof FurnaceRecipeDisplay furnace) {
                    slots = List.of(furnace.ingredient());
                } else if (display instanceof StonecutterRecipeDisplay cutter) {
                    slots = List.of(cutter.input());
                } else if (display instanceof SmithingRecipeDisplay smith) {
                    slots = List.of(smith.template(), smith.base(), smith.addition());
                    smithing = true;
                }
                if (slots != null && ctx != null) {
                    for (SlotDisplay slot : slots) positioned.add(stacks(slot));
                } else if (recipe != null) {
                    // other recipe types: fall back to the recipe's ingredient list
                    for (Ingredient ing : recipe.placementInfo().ingredients()) positioned.add(stacks(ing));
                }
                for (ItemStack[] items : positioned) if (items != null) ingredients.add(items);
                if (w > 0 && h > 0 && w <= 3 && h <= 3) {
                    // shaped: keep the real pattern positions
                    for (int i = 0; i < positioned.size() && i < w * h; i++) {
                        grid[(i / w) * 3 + (i % w)] = positioned.get(i);
                    }
                } else if (smithing) {
                    for (int i = 0; i < positioned.size() && i < 3; i++) grid[3 + i] = positioned.get(i); // middle row
                } else if (ingredients.size() == 1) {
                    grid[4] = ingredients.get(0); // single input (smelting, stonecutting...) in the centre
                } else {
                    for (int i = 0; i < ingredients.size() && i < 9; i++) grid[i] = ingredients.get(i);
                }
            } catch (Throwable ignored) {}
        }

        static RecipeEntry of(RecipeHolder<?> holder, ContextMap ctx) {
            RecipeEntry e = new RecipeEntry();
            Identifier rid = holder.id().identifier();
            e.id = rid.toString();
            e.ns = rid.getNamespace();
            Recipe<?> recipe = holder.value();
            try {
                Identifier typeId = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
                e.type = typeId == null ? "?" : typeId.getPath();
            } catch (Throwable t) {
                e.type = "?";
            }
            e.ctx = ctx;
            try {
                List<RecipeDisplay> displays = recipe.display();
                if (displays != null && !displays.isEmpty()) e.display = displays.get(0);
            } catch (Throwable ignored) {}
            if (e.display != null && ctx != null) {
                try {
                    ItemStack out = e.display.result().resolveForFirstStack(ctx);
                    if (out != null && !out.isEmpty()) {
                        e.output = out;
                        e.outputName = out.getHoverName().getString();
                        Identifier oid = BuiltInRegistries.ITEM.getKey(out.getItem());
                        e.outputId = oid == null ? "" : oid.toString();
                    }
                } catch (Throwable ignored) {}
            }
            e.recipe = recipe; // ingredients are resolved later, only when the row is shown
            e.searchText = (e.id + " " + e.type + " " + e.outputName + " " + e.outputId).toLowerCase(Locale.ROOT);
            return e;
        }

        /** A recipe this game doesn't know (deleted by command on a server that sent no recipes). */
        static RecipeEntry unknown(String id) {
            RecipeEntry e = new RecipeEntry();
            e.id = id;
            int colon = id.indexOf(':');
            e.ns = colon > 0 ? id.substring(0, colon) : "minecraft";
            e.type = "?";
            e.searchText = id.toLowerCase(Locale.ROOT);
            return e;
        }
    }

    private static final class DeletedRecipe {
        final String id;
        final RecipeEntry entry;
        long at = System.currentTimeMillis();
        boolean restoring = false;

        DeletedRecipe(RecipeEntry entry) {
            this.id = entry.id;
            this.entry = entry;
        }
    }

    /** Space-separated terms; "@mod" terms filter by namespace, the rest must all appear in the text. */
    private record Query(List<String> mods, List<String> terms) {
        static Query parse(String raw) {
            List<String> mods = new ArrayList<>();
            List<String> terms = new ArrayList<>();
            for (String part : raw.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
                if (part.isEmpty()) continue;
                if (part.startsWith("@")) {
                    if (part.length() > 1) mods.add(part.substring(1));
                } else {
                    terms.add(part);
                }
            }
            return new Query(mods, terms);
        }

        boolean matches(String ns, String text) {
            for (String m : mods) if (!ns.contains(m)) return false;
            for (String t : terms) if (!text.contains(t)) return false;
            return true;
        }
    }

    /** Vanilla-style text box: black fill, grey outline (white when focused), white text. */
    private static final class TextField {
        final String placeholder;
        String text = "";
        boolean focused = false;
        int x, y, w, h;

        TextField(String placeholder) {
            this.placeholder = placeholder;
        }

        boolean contains(double mx, double my) {
            return in(mx, my, x, y, w, h);
        }

        void render(GuiGraphicsExtractor g, int x, int y, int w, int h, List<Hit> hits) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            g.fill(x, y, x + w, y + h, 0xFF000000);
            Ui.outline(g, x, y, w, h, focused ? Ui.WHITE : Ui.BTN_BORDER);
            int ty = y + (h - 8) / 2;
            if (text.isEmpty() && !focused) {
                Ui.draw(g, Ui.italic(Ui.clip(placeholder, w - 10)), x + 5, ty, Ui.DARK_GREY);
            } else {
                String shown = text;
                while (Ui.width(shown) > w - 12 && !shown.isEmpty()) shown = shown.substring(1);
                Ui.draw(g, shown, x + 5, ty, 0xFFE0E0E0);
                if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
                    int cx = x + 5 + Ui.width(shown);
                    g.fill(cx, ty - 1, cx + 1, ty + 9, 0xFFD0D0D0);
                }
            }
            hits.add(new Hit(x, y, w, h, () -> focused = true));
        }

        /** In-world look: the creative inventory's search box (Creative style) or a dark box (Config style). */
        void renderClassic(GuiGraphicsExtractor g, int x, int y, int w, int h, List<Hit> hits) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            if (!CFG_STYLE) {
                // creative search box: sunken grey box, white text, blinking "_" cursor
                g.fill(x, y, x + w, y + h, SLOT_FILL);
                g.fill(x, y, x + w - 1, y + 1, SLOT_DARK);
                g.fill(x, y, x + 1, y + h - 1, SLOT_DARK);
                g.fill(x + 1, y + h - 1, x + w, y + h, P_LIGHT);
                g.fill(x + w - 1, y + 1, x + w, y + h, P_LIGHT);
                int ty = y + (h - 8) / 2;
                if (text.isEmpty() && !focused) {
                    Ui.drawFlat(g, Ui.clip(placeholder, w - 8), x + 4, ty, 0xFFD0D0D0);
                } else {
                    String shown = text;
                    while (Ui.width(shown) > w - 14 && !shown.isEmpty()) shown = shown.substring(1);
                    Ui.draw(g, shown, x + 4, ty, 0xFFFFFFFF);
                    if (focused && (System.currentTimeMillis() / 300) % 2 == 0) {
                        Ui.draw(g, "_", x + 4 + Ui.width(shown), ty, 0xFFFFFFFF);
                    }
                }
                hits.add(new Hit(x, y, w, h, () -> focused = true));
                return;
            }
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, focused ? C_ACCENT : C_BORDER);
            g.fill(x, y, x + w, y + h, 0xFF0A0A0E);
            int ty = y + (h - 8) / 2;
            if (text.isEmpty() && !focused) {
                Ui.drawFlat(g, Ui.clip(placeholder, w - 8), x + 4, ty, 0xFF5A5A66);
            } else {
                String shown = text;
                while (Ui.width(shown) > w - 10 && !shown.isEmpty()) shown = shown.substring(1);
                Ui.drawFlat(g, shown, x + 4, ty, C_TEXT);
                if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
                    int cx = x + 4 + Ui.width(shown);
                    g.fill(cx, y + 3, cx + 1, y + h - 3, C_TEXT);
                }
            }
            hits.add(new Hit(x, y, w, h, () -> focused = true));
        }
    }
}
