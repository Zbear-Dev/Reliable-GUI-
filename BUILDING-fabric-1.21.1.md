# Building Reliable GUI for Fabric 1.21.1

The source uses Mojang's official names for Minecraft code. Minecraft 1.21.1 Fabric mods must use Fabric's
intermediary names at runtime, so the compiled classes need remapping.

The usual way is Fabric Loom with Mojang mappings:

```groovy
dependencies {
    minecraft "com.mojang:minecraft:1.21.1"
    mappings loom.officialMojangMappings()
    modImplementation "net.fabricmc:fabric-loader:0.19.5"
    modImplementation "net.fabricmc.fabric-api:fabric-api:0.116.19+1.21.1"
    modImplementation "com.terraformersmc:modmenu:11.0.5"
    // Reliable Remover and Reliable Recipes (Fabric 1.21.1) as compile-time dependencies
}
```

The 1.0.0 jar was compiled with Mojang names and remapped with a custom tool using Mojang's client.txt and
Fabric's intermediary mappings for 1.21.1 (the mappings files themselves are not redistributed here).
