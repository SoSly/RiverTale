# RiverTale

![Minecraft 1.20.1](https://img.shields.io/badge/Minecraft-1.20.1-green.svg)
![Forge](https://img.shields.io/badge/Forge-47.1.100-blue.svg)
![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)
![Version](https://img.shields.io/badge/Version-0.1.0--alpha-red.svg)

![RiverTale](https://raw.githubusercontent.com/SoSly/RiverTale/refs/heads/1.20.1/src/main/resources/rivertale.png)

RiverTale generates rivers that run from high ground into lakes and the ocean. It works with **vanilla Minecraft**, **Lithosphere**, and **ReTerraForged**. It doesn't bundle any terrain mods.

## Setup

Use Minecraft **1.20.1**, Java **17**, and Forge **47.1 or newer, below 48**. Install the RiverTale JAR on the client and server, then choose one terrain setup:

- **Vanilla Minecraft:** Create a normal Overworld with RiverTale installed. RiverTale replaces the native rivers; no other mod or special preset is required.
- **[Lithosphere 1.8.2](https://modrinth.com/datapack/lithosphere/version/aatZx6pq):** Install `lithosphere-1.8.2.jar` and create a normal Overworld. If using the datapack edition instead, enable the pack when creating the world. RiverTale removes Lithosphere's native surface channels and paints its own rivers. No preset edits or ReTerraForged installation required.
- **[ReTerraForged `0.0.6-sosly-1.0.0`](libs/README.md):** Install the pinned Forge JAR on client and server. Create a ReTerraForged world with the default **MULTI_IMPROVED** continent generator and **River Count = 0**. The Fancy generator in this build ignores that setting.

In a supported world, `/rivertale sample all` shows the terrain samples and feature classification at your position.

## Running from this checkout

| | Client | Dedicated server |
| --- | --- | --- |
| Vanilla Minecraft | `./gradlew runClient` | — |
| Lithosphere | `./gradlew runLithoClient` | `./gradlew runLithosphereServer` |
| ReTerraForged | `./gradlew runRtfClient` | `./gradlew runRtfServer` |

The clients use separate game directories. The vanilla client doesn't install a terrain mod. The first Lithosphere launch downloads the pinned JAR from Modrinth. Build the distributable RiverTale JAR with `./gradlew build` (`gradlew.bat build` on Windows).

## License

RiverTale is licensed under the MIT License. See [LICENSE](LICENSE) for details. The ReTerraForged JAR is covered by its own [MIT license](libs/reterraforged-LICENSE.txt).
