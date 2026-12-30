# RiverTale

![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-green.svg)
![NeoForge](https://img.shields.io/badge/NeoForge-21.1.269-blue.svg)
![Fabric](https://img.shields.io/badge/Fabric-0.20.1-blue.svg)
![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)
![Version](https://img.shields.io/badge/Version-0.5.0--alpha-red.svg)

![RiverTale](src/main/resources/rivertale.png)

RiverTale generates rivers that run from high ground into lakes and the ocean. It works with vanilla terrain, Lithosphere, or ReTerraForged.

## Install RiverTale

Use **Minecraft Java Edition 1.21.1** and **Java 21**. Choose one loader:

| RiverTale JAR | Requirements |
| --- | --- |
| `neoforge` | NeoForge 21.1.269 or newer in the 21.1 series |
| `fabric` | Fabric Loader 0.20.1 or newer and [Fabric API](https://modrinth.com/mod/fabric-api) 0.116.19+1.21.1 or newer for Minecraft 1.21.1 |

Download the matching RiverTale JAR from [Modrinth](https://modrinth.com/mod/jZBl73kB/versions) or [CurseForge](https://www.curseforge.com/minecraft/mc-mods/rivertale/files) and put it in `mods`. For multiplayer, use the same loader, RiverTale JAR, and required mods on the server and each client.

## Create a new world

With RiverTale installed, create a new world using one of these terrain setups:

- **Vanilla Minecraft:** Use the default world type. No terrain mod or special settings are required.
- **[Lithosphere 1.8.2](https://modrinth.com/datapack/lithosphere/version/aatZx6pq):** Use the default world type with Lithosphere active when you create the world. No preset changes are required.
- **[ReTerraForged 0.0.47](https://github.com/Vladeezyy/reterraforged/releases/tag/v0.0.47-1.21.1):** Install its matching JAR. In ReTerraForged Settings, use the default `MULTI_IMPROVED` continent generator and set **Rivers → River Count** to **0** so only RiverTale creates rivers. For a dedicated server, extract the matching preset ZIP into `world/datapacks/reterraforged/` before first start. Set `rivers.riverCount` to `0` in `data/reterraforged/reterraforged/worldgen/preset/preset.json` inside that pack.

In a supported world, `/rivertale sample all` shows the terrain samples and feature classification at your position.

## Existing worlds

Installing RiverTale does not change terrain generation in worlds created without it. Existing terrain stays as it is, and newly explored areas still generate without RiverTale's rivers. To get RiverTale's rivers, create a new world with the mod installed.

## License

RiverTale is licensed under the MIT License. See [LICENSE](LICENSE) for details.
