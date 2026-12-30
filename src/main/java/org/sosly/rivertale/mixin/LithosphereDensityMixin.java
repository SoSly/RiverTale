package org.sosly.rivertale.mixin;

import java.util.Map;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.sosly.rivertale.lithosphere.SurfaceChannels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RegistryDataLoader.class)
public abstract class LithosphereDensityMixin {
    @Redirect(method = "loadContentsFromManager", at = @At(value = "INVOKE", target = "Lnet/minecraft/resources/FileToIdConverter;"
        + "listMatchingResources(Lnet/minecraft/server/packs/resources/ResourceManager;)Ljava/util/Map;"))
    private static Map<ResourceLocation, Resource> rivertaleAddFilledChannels(FileToIdConverter files, ResourceManager resources) {
        return SurfaceChannels.addFilledChannels(files.listMatchingResources(resources));
    }
}
