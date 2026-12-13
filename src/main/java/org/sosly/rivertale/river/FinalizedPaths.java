package org.sosly.rivertale.river;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.terrain.LakeFloodplain.Fill;

final class FinalizedPaths {
    private final ConcurrentMap<CellPos, Flowline> evidence = new ConcurrentHashMap<>();
    private final ConcurrentMap<Context, Geometry> finalized = new ConcurrentHashMap<>();

    Flowline confirm(CellPos source, Function<CellPos, Flowline> trace) {
        return evidence.computeIfAbsent(source, trace);
    }

    Geometry geometry(Context context) {
        return finalized.get(context);
    }

    void retain(Map<Context, Geometry> plans) {
        plans.forEach(finalized::putIfAbsent);
    }

    record Context(Map<CellPos, CellPos> links, ShoreOutlets outlets, List<Lake> lakes, Map<CellPos, Integer> surfaces,
                   Map<ChunkPos, List<Fill>> primaryWater) {}

    record Geometry(Watershed.Geometry reaches, Map<CellPos, CellData> classified) {
        Geometry {
            classified = Map.copyOf(classified);
        }
    }
}
