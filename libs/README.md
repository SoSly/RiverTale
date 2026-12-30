# Terrain compatibility checks

Gradle resolves the matching [ReTerraForged 0.0.47 release](https://github.com/Vladeezyy/reterraforged/releases/tag/v0.0.47-1.21.1) for each loader. No local JAR is needed. Fabric Loom remaps the Fabric build for development. Neither RiverTale JAR bundles a terrain generator.

Run the same seed-116 GameTests for both loaders, or prefix a task with `:neoforge:` or `:fabric:` to select one:

```sh
./gradlew runGameTestServer
./gradlew runGameTestServer -Pterrain=lithosphere
./gradlew runGameTestServer -Pterrain=rtf
```

The world for each run is recreated under the loader's `build/gametest-<terrain>/` directory. Lithosphere uses the pinned [1.8.2 mod](https://modrinth.com/datapack/lithosphere/version/aatZx6pq). The RTF test uses the release's server preset with `rivers.riverCount` set to zero. For manual checks, use the same `-Pterrain` selection with `runClient` or `runServer` and follow the [world setup instructions](../README.md#create-a-new-world).
