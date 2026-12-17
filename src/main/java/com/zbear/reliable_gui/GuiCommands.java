package com.zbear.reliable_gui;

import com.zbear.reliable_gui.screen.GuiPrefs;
import com.zbear.reliable_gui.screen.ReliableScreen;
import com.evandev.reliable_recipes.client.RecipeDeletionRequests;
import com.evandev.reliable_remover.client.ServerCommands;
import com.evandev.reliable_remover.config.RuleManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Client-side /reliablegui commands.
 *
 * <pre>
 * /reliablegui                          open the GUI (in-world look)
 * /reliablegui items|recipes|settings   open the GUI on that tab
 * /reliablegui config                   open the GUI in the Config-button look
 * /reliablegui remove item &lt;id&gt;         remove an item from the game
 * /reliablegui remove hand              remove the item in your main hand
 * /reliablegui remove recipe &lt;id&gt;       delete a recipe
 * /reliablegui restore item &lt;id&gt;        restore a removed item
 * /reliablegui restore recipe &lt;id&gt;      restore a recipe deleted this session
 * /reliablegui list items|recipes       list removed items / recipes deleted this session
 * /reliablegui help                     show this list
 * </pre>
 */
public final class GuiCommands {
    private GuiCommands() {}

    private static final SuggestionProvider<FabricClientCommandSource> ALL_ITEMS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), builder);

    private static final SuggestionProvider<FabricClientCommandSource> REMOVED_ITEMS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(parseAll(blacklist()), builder);

    private static final SuggestionProvider<FabricClientCommandSource> ALL_RECIPES = (ctx, builder) -> {
        List<ResourceLocation> ids = new ArrayList<>();
        RecipeManager rm = recipeManager();
        if (rm != null) {
            Collection<RecipeHolder<?>> recipes = rm.getRecipes();
            if (recipes != null) for (RecipeHolder<?> h : recipes) ids.add(h.id());
        }
        return SharedSuggestionProvider.suggestResource(ids, builder);
    };

    private static final SuggestionProvider<FabricClientCommandSource> DELETED_RECIPES = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(parseAll(ReliableScreen.deletedRecipeIds()), builder);

    static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommandManager.literal("reliablegui");
        root.executes(ctx -> open(true, null));
        root.then(ClientCommandManager.literal("items").executes(ctx -> open(true, "items")));
        root.then(ClientCommandManager.literal("recipes").executes(ctx -> open(true, "recipes")));
        root.then(ClientCommandManager.literal("settings").executes(ctx -> open(true, "settings")));
        root.then(ClientCommandManager.literal("config").executes(ctx -> open(false, null)));

        root.then(ClientCommandManager.literal("remove")
                .then(ClientCommandManager.literal("item")
                        .then(ClientCommandManager.argument("id", ResourceLocationArgument.id()).suggests(ALL_ITEMS)
                                .executes(ctx -> changeItem(ctx.getArgument("id", ResourceLocation.class), true))))
                .then(ClientCommandManager.literal("hand").executes(ctx -> removeHand()))
                .then(ClientCommandManager.literal("recipe")
                        .then(ClientCommandManager.argument("id", ResourceLocationArgument.id()).suggests(ALL_RECIPES)
                                .executes(ctx -> removeRecipe(ctx.getArgument("id", ResourceLocation.class))))));

        root.then(ClientCommandManager.literal("restore")
                .then(ClientCommandManager.literal("item")
                        .then(ClientCommandManager.argument("id", ResourceLocationArgument.id()).suggests(REMOVED_ITEMS)
                                .executes(ctx -> changeItem(ctx.getArgument("id", ResourceLocation.class), false))))
                .then(ClientCommandManager.literal("recipe")
                        .then(ClientCommandManager.argument("id", ResourceLocationArgument.id()).suggests(DELETED_RECIPES)
                                .executes(ctx -> restoreRecipe(ctx.getArgument("id", ResourceLocation.class))))));

        root.then(ClientCommandManager.literal("list")
                .then(ClientCommandManager.literal("items").executes(ctx -> listItems()))
                .then(ClientCommandManager.literal("recipes").executes(ctx -> listRecipes())));

        root.then(ClientCommandManager.literal("help").executes(ctx -> help()));

        dispatcher.register(root);
    }

    // ---------------------------------------------------------------- actions

    private static int open(boolean classic, String tab) {
        // The chat screen closes after the command runs, so open on the next tick.
        ReliableGuiClient.openLater(() -> new ReliableScreen(null, classic, tab));
        return 1;
    }

    private static int changeItem(ResourceLocation id, boolean remove) {
        String key = id.toString();
        if (remove && !BuiltInRegistries.ITEM.containsKey(id)) {
            error("Unknown item: " + key);
            return 0;
        }
        List<String> bl = blacklist();
        if (remove && bl.contains(key)) {
            info(key + " is already removed.", ChatFormatting.GRAY);
            return 0;
        }
        if (!remove && !bl.contains(key)) {
            error(key + " isn't on the removal list. (Items removed by rule files are changed in config/reliable_remover.)");
            return 0;
        }
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        boolean allowed;
        try {
            allowed = ServerCommands.canRemoveItems();
        } catch (Throwable t) {
            allowed = false;
        }
        if (conn == null || !allowed) {
            error("You need operator permission, and Reliable Remover on the server, to change items.");
            return 0;
        }
        GuiPrefs.noteGuiAction();
        conn.sendCommand((remove ? "rremover remove " : "rremover undo ") + key);
        info((remove ? "Removing " : "Restoring ") + key + "...", remove ? ChatFormatting.RED : ChatFormatting.GREEN);
        return 1;
    }

    private static int removeHand() {
        LocalPlayer player = Minecraft.getInstance().player;
        ItemStack stack = player == null ? ItemStack.EMPTY : player.getMainHandItem();
        if (stack.isEmpty()) {
            error("Your main hand is empty.");
            return 0;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return changeItem(id, true);
    }

    private static int removeRecipe(ResourceLocation id) {
        RecipeManager rm = recipeManager();
        if (rm == null) {
            error("Join a world to delete recipes.");
            return 0;
        }
        Optional<RecipeHolder<?>> holder = rm.byKey(id);
        if (holder.isEmpty()) {
            error("Unknown recipe: " + id);
            return 0;
        }
        boolean dev;
        try {
            dev = com.evandev.reliable_recipes.config.ModConfig.get().devMode;
        } catch (Throwable t) {
            dev = false;
        }
        if (!dev) {
            error("Dev Mode is off. Turn it on in /reliablegui settings to delete recipes.");
            return 0;
        }
        LocalPlayer self = Minecraft.getInstance().player;
        if (!GuiPrefs.chatMessages() && (self == null || !self.hasPermissions(2))) {
            return 0; // chat messages are off, and Reliable Recipes would only explain this in chat
        }
        GuiPrefs.noteGuiAction();
        boolean sent;
        try {
            sent = RecipeDeletionRequests.send(id);
        } catch (Throwable t) {
            sent = false;
        }
        if (!sent) return 0; // Reliable Recipes already explained why in chat
        ReliableScreen.noteRecipeDeleted(holder.get());
        info("Deleting recipe " + id + ". Undo with /reliablegui restore recipe " + id, ChatFormatting.RED);
        return 1;
    }

    private static int restoreRecipe(ResourceLocation id) {
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        if (conn == null) {
            error("Join a world to restore recipes.");
            return 0;
        }
        GuiPrefs.noteGuiAction();
        conn.sendCommand("rrecipes_undo " + id);
        ReliableScreen.noteRecipeRestoring(id.toString());
        info("Restoring recipe " + id + "...", ChatFormatting.GREEN);
        return 1;
    }

    private static int listItems() {
        List<String> bl = blacklist();
        if (bl.isEmpty()) {
            reply("No items are on the removal list.", ChatFormatting.GRAY);
        } else {
            reply(bl.size() + " removed item(s): " + joinLimited(bl), ChatFormatting.WHITE);
        }
        return bl.size();
    }

    private static int listRecipes() {
        List<String> ids = ReliableScreen.deletedRecipeIds();
        if (ids.isEmpty()) {
            reply("No recipes deleted this session.", ChatFormatting.GRAY);
        } else {
            reply(ids.size() + " recipe(s) deleted this session: " + joinLimited(ids), ChatFormatting.WHITE);
        }
        return ids.size();
    }

    private static int help() {
        String[] lines = {
                "/reliablegui  - open the GUI",
                "/reliablegui items | recipes | settings  - open on a tab",
                "/reliablegui config  - open in the Config-button look",
                "/reliablegui remove item <id>  - remove an item",
                "/reliablegui remove hand  - remove the item you're holding",
                "/reliablegui remove recipe <id>  - delete a recipe",
                "/reliablegui restore item <id>  - restore a removed item",
                "/reliablegui restore recipe <id>  - restore a recipe deleted this session",
                "/reliablegui list items | recipes  - list what's removed",
        };
        reply("Commands:", ChatFormatting.WHITE);
        for (String l : lines) send(Component.literal("  " + l).withStyle(ChatFormatting.GRAY));
        return 1;
    }

    // ---------------------------------------------------------------- helpers

    private static RecipeManager recipeManager() {
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        return conn == null ? null : conn.getRecipeManager();
    }

    private static List<String> blacklist() {
        try {
            List<String> list = Minecraft.getInstance().getConnection() != null
                    ? RuleManager.getBlacklistedItems()
                    : com.evandev.reliable_remover.config.ModConfig.get().blacklistedItems;
            return list == null ? List.of() : new ArrayList<>(list);
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static List<ResourceLocation> parseAll(List<String> ids) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String s : ids) {
            ResourceLocation rl = ResourceLocation.tryParse(s);
            if (rl != null) out.add(rl);
        }
        return out;
    }

    private static String joinLimited(List<String> ids) {
        int max = 40;
        String joined = String.join(", ", ids.subList(0, Math.min(max, ids.size())));
        return ids.size() > max ? joined + ", ... (" + (ids.size() - max) + " more)" : joined;
    }

    /** Output the player explicitly asked for (help, list); always shown. */
    private static void reply(String text, ChatFormatting color) {
        send(Component.literal("[Reliable GUI] ").withStyle(ChatFormatting.DARK_AQUA)
                .append(Component.literal(text).withStyle(color)));
    }

    /** Notices and errors; hidden when "Allow Chat Messages" is off. */
    private static void info(String text, ChatFormatting color) {
        if (!GuiPrefs.chatMessages()) return;
        send(Component.literal("[Reliable GUI] ").withStyle(ChatFormatting.DARK_AQUA)
                .append(Component.literal(text).withStyle(color)));
    }

    private static void error(String text) {
        info(text, ChatFormatting.RED);
    }

    private static void send(Component c) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.sendSystemMessage(c);
    }
}
