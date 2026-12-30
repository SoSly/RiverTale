package org.sosly.rivertale.river;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.annotation.Nullable;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.sosly.rivertale.core.RegionPos;

public final class RiverRegionFiles {
    private final Path directory;
    private final boolean writable;

    public RiverRegionFiles(Path directory, boolean writable) {
        this.directory = directory;
        this.writable = writable;
    }

    @Nullable
    RiverRegion load(RegionPos pos) {
        Path file = file(pos);
        try (var input = Files.newInputStream(file)) {
            return RiverRegionEncoding.decode(pos, NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap()));
        } catch (NoSuchFileException missing) {
            return null;
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Could not read saved river region " + file, failure);
        }
    }

    void save(RegionPos pos, RiverRegion snapshot) {
        if (!writable) {
            return;
        }
        Path target = file(pos);
        try {
            Files.createDirectories(directory);
            Path pending = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
            try {
                NbtIo.writeCompressed(RiverRegionEncoding.encode(snapshot), pending);
                Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Could not save river region " + target, failure);
        }
    }

    private Path file(RegionPos pos) {
        return directory.resolve("r." + pos.x() + "." + pos.z() + ".nbt");
    }
}
