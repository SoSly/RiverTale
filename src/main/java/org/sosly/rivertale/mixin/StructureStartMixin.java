package org.sosly.rivertale.mixin;

import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.sosly.rivertale.world.RiverStructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkGenerator.class)
public abstract class StructureStartMixin {
    @Redirect(method = "tryGenerateStructure", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/structure/Structure;generate(Lnet/minecraft/core/RegistryAccess;"
            + "Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/level/biome/BiomeSource;"
            + "Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;"
            + "JLnet/minecraft/world/level/ChunkPos;ILnet/minecraft/world/level/LevelHeightAccessor;Ljava/util/function/Predicate;)"
            + "Lnet/minecraft/world/level/levelgen/structure/StructureStart;"))
    private StructureStart rivertaleKeepStructuresClearOfRivers(Structure structure, RegistryAccess registries, ChunkGenerator generator,
                                                                 BiomeSource biomes, RandomState state, StructureTemplateManager templates,
                                                                 long seed, ChunkPos pos, int references, LevelHeightAccessor height,
                                                                 Predicate<Holder<Biome>> validBiome) {
        StructureStart start = structure.generate(registries, generator, biomes, state, templates, seed, pos, references, height, validBiome);
        return generator instanceof NoiseBasedChunkGenerator noise
            ? RiverStructurePlacement.filter(start, noise, state, registries, height, templates) : start;
    }
}
