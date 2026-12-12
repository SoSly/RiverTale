package org.sosly.rivertale.client;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.client.RiverAudioMix.Layer;
import org.sosly.rivertale.client.RiverAudioMix.Target;
import org.sosly.rivertale.world.RiverCurrentStorage;

final class ClientRiverAudio {
    private static final int SCAN_INTERVAL = 4;

    private final Map<Layer, RiverSoundLoop> channels = new EnumMap<>(Layer.class);
    private final Map<BlockPos, RiverSoundLoop> waterfalls = new HashMap<>();
    @Nullable
    private ClientLevel level;
    private int ticksUntilScan;

    void tick(Minecraft minecraft) {
        SoundManager sounds = minecraft.getSoundManager();
        if (level != minecraft.level) {
            clear(sounds);
            level = minecraft.level;
        }
        if (level == null || minecraft.isPaused()) {
            return;
        }
        if (minecraft.options.getSoundSourceVolume(SoundSource.AMBIENT) == 0
            || minecraft.options.getSoundSourceVolume(SoundSource.MASTER) == 0) {
            clearLoops(sounds);
            return;
        }
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (!camera.isInitialized() || --ticksUntilScan > 0) {
            return;
        }
        ticksUntilScan = SCAN_INTERVAL;
        RiverAudioMix mix = scan(level, camera.getPosition());
        update(sounds, channels, mix.channel());
        update(sounds, waterfalls, mix.waterfalls());
    }

    void clear(SoundManager sounds) {
        clearLoops(sounds);
        level = null;
    }

    private void clearLoops(SoundManager sounds) {
        channels.values().forEach(sounds::stop);
        waterfalls.values().forEach(sounds::stop);
        channels.clear();
        waterfalls.clear();
        ticksUntilScan = 0;
    }

    private static RiverAudioMix scan(ClientLevel level, Vec3 listener) {
        RiverAudioMix mix = new RiverAudioMix(listener);
        int range = Layer.WATERFALL.range;
        int minX = SectionPos.blockToSectionCoord(Mth.floor(listener.x - range));
        int maxX = SectionPos.blockToSectionCoord(Mth.floor(listener.x + range));
        int minZ = SectionPos.blockToSectionCoord(Mth.floor(listener.z - range));
        int maxZ = SectionPos.blockToSectionCoord(Mth.floor(listener.z + range));
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                Predicate<BlockPos> isWater = pos -> chunk.getFluidState(pos).is(FluidTags.WATER);
                RiverCurrentStorage.get(chunk).sounds().forEach(chunk.getPos(),
                    (sx, sy, sz, kind, flow) -> mix.add(sx, sy, sz, kind, flow, isWater));
            }
        }
        return mix;
    }

    private static <K> void update(SoundManager sounds, Map<K, RiverSoundLoop> loops, Map<K, Target> targets) {
        loops.entrySet().removeIf(entry -> {
            RiverSoundLoop loop = entry.getValue();
            if (loop.isStopped() || !sounds.isActive(loop)) {
                return true;
            }
            loop.aimAt(targets.get(entry.getKey()));
            return false;
        });
        targets.forEach((key, target) -> {
            if (!loops.containsKey(key)) {
                RiverSoundLoop loop = new RiverSoundLoop(target);
                loops.put(key, loop);
                sounds.play(loop);
            }
        });
    }
}
