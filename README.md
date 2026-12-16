# Reliable GUI

An unofficial in-game GUI for [Reliable Remover](https://modrinth.com/mod/reliable-remover) and [Reliable Recipes](https://modrinth.com/mod/reliable-recipes) by [evanbones](https://modrinth.com/user/evanbones). Remove items, delete recipes and change both mods' settings without leaving the game or editing config files by hand.

Made with modpack creators in mind: easy to use and lightweight.

**Minecraft 1.21.1 · NeoForge · Client-side**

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
- Click **Config** next to Reliable GUI, Reliable Remover or Reliable Recipes in the Mods list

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

## Requirements

| Mod | Version | Where |
|---|---|---|
| Minecraft | 1.21.1 | Client and server |
| NeoForge | 21.1.205 or newer | Client and server |
| Reliable Remover | 3.10.0 or newer | Client and server |
| Reliable Recipes | 3.9.0 or newer | Client and server |
| Reliable GUI | — | Client only |

Reliable GUI is a front end only. It sends requests to Reliable Remover and Reliable Recipes, which do the actual work on the server. You can join servers that don't have Reliable GUI installed.

## Installation

1. Install NeoForge for Minecraft 1.21.1.
2. Put Reliable Remover, Reliable Recipes and Reliable GUI in your `mods` folder.
3. Launch the game and press **K** in a world.

Your Reliable GUI settings are saved in `config/reliable_gui.properties`.

## Building from source

This repository contains the mod's source code and resources (`src/main`) but no Gradle build files yet. To build it, use the NeoForge 1.21.1 MDK and copy `src/main` into it, then add Reliable Remover and Reliable Recipes as compile-time dependencies.

## License

The source code is licensed under the [MIT License](LICENSE).

The mod logo (`src/main/resources/reliable_gui.png`) contains Minecraft textures, © Mojang AB, and is **not** covered by the MIT License.

## Disclaimer

Reliable GUI is not affiliated with or endorsed by evanbones, Mojang or Microsoft. Reliable Remover and Reliable Recipes are separate projects under their own licenses; no code from them is included here.

Designed, directed and tested by Zbear. Code and in-game text were written with AI assistance.
