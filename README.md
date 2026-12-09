# RiverTale

![Minecraft 1.20.1](https://img.shields.io/badge/Minecraft-1.20.1-green.svg)
![Forge](https://img.shields.io/badge/Forge-47.1.100-blue.svg)
![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)
![Version](https://img.shields.io/badge/Version-0.1.0--alpha-red.svg)

RiverTale generates rivers that run from high ground into lakes and the ocean. It supports two Overworld terrain generators: **Lithosphere** and **ReTerraForged**. RiverTale does not replace either generator or bundle either mod.

## Setup

Use Minecraft **1.20.1**, Java **17**, and Forge **47.1 or newer, below 48**. Install the RiverTale JAR on the client and server, then choose one terrain setup:

- **[Lithosphere 1.8.2](https://modrinth.com/datapack/lithosphere/version/aatZx6pq):** Install `lithosphere-1.8.2.jar` and create a normal Overworld. If using the datapack edition instead, enable the pack when creating the world. RiverTale removes Lithosphere's native surface channels and paints its own rivers. No preset edits or ReTerraForged installation required.
- **[ReTerraForged `0.0.6-sosly-1.0.0`](libs/README.md):** Install the pinned Forge JAR on client and server. Create a ReTerraForged world with the default **MULTI_IMPROVED** continent generator and **River Count = 0**. The Fancy generator in this build ignores that setting.

In a vanilla Overworld, RiverTale's terrain shaping stays inactive. In a supported world, `/rivertale sample all` shows the terrain samples and feature classification at your position.

## Running from this checkout

| | Client | Dedicated server |
| --- | --- | --- |
| Lithosphere | `./gradlew runLithosphereClient` | `./gradlew runLithosphereServer` |
| ReTerraForged | `./gradlew runRtfClient` | `./gradlew runRtfServer` |

The launches use separate game directories and install their own terrain mod. The first Lithosphere launch downloads the pinned JAR from Modrinth. Build the distributable RiverTale JAR with `./gradlew build` (`gradlew.bat build` on Windows).

## License

RiverTale is licensed under the MIT License. See [LICENSE](LICENSE) for details. The ReTerraForged JAR is covered by its own [MIT license](libs/reterraforged-LICENSE.txt).
