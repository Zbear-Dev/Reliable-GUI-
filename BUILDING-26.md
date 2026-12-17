# Building Reliable GUI for Minecraft 26.x

One source tree builds all three versions. The only version-specific code is `Compat.java`:

| Minecraft | NeoForge (min) | Compat folder |
|---|---|---|
| 26.1.x | 26.1.2.76 | `compat/v2612` |
| 26.2.x | 26.2.0.64 | `compat/v262` |
| 26.3.x | 26.3.0.16-beta | `compat/v262` |

Compile `src/main/java` plus the matching compat folder against that version's NeoForge and
Reliable Remover / Reliable Recipes jars, then set `version` and the `neoforge` / `minecraft`
ranges in `src/main/resources/META-INF/neoforge.mods.toml` (it is set for 26.1.2 here).
