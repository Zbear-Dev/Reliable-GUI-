# Reliable GUI

An unofficial in-game GUI for [Reliable Remover](https://modrinth.com/mod/reliable-remover) and [Reliable Recipes](https://modrinth.com/mod/reliable-recipes) by [evanbones](https://modrinth.com/user/evanbones). Remove items, delete recipes and change both mods' settings without leaving the game or editing config files by hand.

Made with modpack creators in mind: easy to use and lightweight.

**NeoForge: 1.21.1, 26.1.2, 26.2, 26.3 · Fabric: 1.21.1, 26.1.2 · Client-side (optional on servers for 26.x)**

## Features

- **Items tab:** browse every item and remove or restore it with a click. Removed items are marked with a white X (or a corner badge, if you prefer).
- **Recipes tab:** browse recipes as a list or a 3x3 crafting grid, then delete or restore them (needs Dev Mode). Includes a "Deleted this session" list.
- **Settings tab:** switch Reliable Remover and Reliable Recipes config options on and off.
- **Two looks:** a creative-inventory style or a config-screen style.
- **Adjustable:** window size, item icon size, scroll speed, tab text or icons, grid lines, tooltips, and more.
- **Chat control:** optionally hide chat messages from all three mods.

## Opening the GUI

- Press **K** in a world (can be changed in Controls)
- Run `/reliablegui`
- **NeoForge:** click **Config** next to Reliable GUI, Reliable Remover or Reliable Recipes in the Mods list
- **Fabric:** click **Config** next to Reliable GUI in [Mod Menu](https://modrinth.com/mod/modmenu) (Reliable Remover and Reliable Recipes keep their own config screens there)

## Commands

| Command | Permission | Description |
|---|---|---|
| `/reliablegui` | None | Opens the in-world GUI on the last-used tab |
| `/reliablegui items` | None | Opens the GUI on the Items tab |
| `/reliablegui recipes` | None | Opens the GUI on the Recipes tab |
| `/reliablegui settings` | None | Opens the GUI on the Settings tab |
| `/reliablegui config` | None | Opens the config-screen version of the GUI |
| `/reliablegui remove item <id>` | Operator (level 2) | Removes an item from the game |
| `/reliablegui remove hand` | Operator (level 2) | Removes the item you're holding |
| `/reliablegui restore item <id>` | Operator (level 2) | Restores a removed item |
| `/reliablegui remove recipe <id>` | Operator (level 2) + Dev Mode | Deletes a recipe and saves a rule so it stays deleted |
| `/reliablegui restore recipe <id>` | Operator (level 2) | Restores a recipe deleted since the server last started |
| `/reliablegui list items` | None | Lists all removed items in chat |
| `/reliablegui list recipes` | None | Lists recipes deleted this session in chat |
| `/reliablegui help` | None | Shows all commands in chat |

Commands marked Operator need permission level 2 on the server. In single-player, this means having cheats enabled. Recipe deletion also needs Dev Mode on in Reliable Recipes, both on your game and in the server's config.

## Versions

### NeoForge

| Minecraft | NeoForge | Reliable Remover | Reliable Recipes | Download |
|---|---|---|---|---|
| 1.21.1 | 21.1.205 or newer | 3.10.0 or newer | 3.9.0 or newer | `reliable_gui-1.0.0_1.21.1-neoforge.jar` |
| 26.1.2 | 26.1.2.76 or newer | 3.10.1 or newer | 3.9.1 or newer | `reliable_gui-1.0.0_26.1.2-neoforge.jar` |
| 26.2 | 26.2.0.64 or newer | 3.10.1 or newer | 3.9.1 or newer | `reliable_gui-1.0.0_26.2-neoforge.jar` |
| 26.3 | 26.3.0.16-beta or newer | 3.10.1 or newer | 3.9.1 or newer | `reliable_gui-1.0.0_26.3-neoforge.jar` |

### Fabric

| Minecraft | Fabric Loader | Fabric API | Mod Menu | Reliable Remover | Reliable Recipes | Download |
|---|---|---|---|---|---|---|
| 1.21.1 | 0.19.5 or newer | any | 11.0.5 or newer | 3.10.1 or newer | 3.9.1 or newer | `reliable_gui-1.0.0_1.21.1-fabric.jar` |
| 26.1.2 | 0.19.5 or newer | any | 18.0.2 or newer | 3.10.1 or newer | 3.9.1 or newer | `reliable_gui-1.0.0_26.1.2-fabric.jar` |

## Requirements

### NeoForge

| Mod | Where |
|---|---|
| Reliable GUI | Client (on 26.x, optionally the server too; see below) |
| Reliable Recipes | Client and server |
| Reliable Remover | Client and server |

### Fabric

| Mod | Where |
|---|---|
| Fabric API | Client and server |
| Reliable GUI | Client (on 26.x, optionally the server too; see below) |
| Reliable Recipes | Client and server |
| Reliable Remover | Client and server |
| Mod Menu | Client |

Reliable GUI is a front end. It sends requests to Reliable Remover and Reliable Recipes, which do the actual work on the server. You can join servers that don't have Reliable GUI installed.

### Recipes in multiplayer (26.x)

Since Minecraft 1.21.2, servers no longer send the full recipe list to players. On 26.x:

- **Single-player:** the Recipes tab lists every recipe.
- **On a server:** the Recipes tab lists recipes only if Reliable GUI is also installed on the server. On NeoForge it asks NeoForge to send them; on Fabric it marks every recipe type for Fabric API's recipe sync (both the server and the player need it for that). Without it, the tab says the server sends no recipe list. Items, settings, and deleting recipes by command still work.

On 1.21.1 (NeoForge and Fabric), recipes are listed everywhere and Reliable GUI is never needed on the server.

On 26.x, items can only be listed once you're in a world (Minecraft loads item data with the world), so the Items tab is empty when the GUI is opened from the Mods list on the title screen.

## Installation

1. Install NeoForge, or Fabric Loader and Fabric API, for your Minecraft version.
2. Put Reliable Remover, Reliable Recipes and the matching Reliable GUI jar (NeoForge or Fabric) in your `mods` folder (and on 26.x servers, optionally in the server's `mods` folder too).
3. Launch the game and press **K** in a world.

Your Reliable GUI settings are saved in `config/reliable_gui.properties`.

## Building from source

This repository has no Gradle build files yet. To build, use the NeoForge MDK for your Minecraft version, copy the source into it, and add Reliable Remover and Reliable Recipes as compile-time dependencies.

- **NeoForge 1.21.1:** the 1.21.1 source (`src/main`).
- **NeoForge 26.x:** the 26.x source (`src/main` plus one `compat` folder). Use `compat/v2612` for 26.1.x and `compat/v262` for 26.2 and 26.3. See `BUILDING-26.md` for the details.
- **Fabric 26.1.2:** the Fabric 26.1.2 source, built against Minecraft's own (unobfuscated) names with the Fabric toolchain.
- **Fabric 1.21.1:** the Fabric 1.21.1 source uses Mojang's names; build it with Fabric Loom and `loom.officialMojangMappings()`. See `BUILDING-fabric-1.21.1.md`.

Each source zip contains the code for one loader and version range. The 26.x versions need Java 25 to run; the 1.21.1 versions need Java 21.

## License

The source code is licensed under the [MIT License](LICENSE).

The mod logo (`src/main/resources/reliable_gui.png`) contains Minecraft textures, © Mojang AB, and is **not** covered by the MIT License.

## Disclaimer

Reliable GUI is not affiliated with or endorsed by evanbones, Mojang or Microsoft. Reliable Remover and Reliable Recipes are separate projects under their own licenses; no code from them is included here.

Designed, directed and tested by Zbear. Code and in-game text were written with AI assistance.
