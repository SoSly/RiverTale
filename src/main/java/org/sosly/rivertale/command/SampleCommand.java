package org.sosly.rivertale.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.Sample;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionCache;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.world.RiverShaping;

public class SampleCommand {

    public static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("sample")
                .then(Commands.literal("all").executes(SampleCommand::all))
                .then(Commands.literal("chunk").executes(SampleCommand::chunk))
                .then(Commands.literal("cell").executes(SampleCommand::cell))
                .then(Commands.literal("region").executes(SampleCommand::region));
    }

    private static int all(CommandContext<CommandSourceStack> context) {
        return execute(context, Level.ALL);
    }

    private static int cell(CommandContext<CommandSourceStack> context) {
        return execute(context, Level.CELL);
    }

    private static int chunk(CommandContext<CommandSourceStack> context) {
        return execute(context, Level.CHUNK);
    }

    private static int region(CommandContext<CommandSourceStack> context) {
        return execute(context, Level.REGION);
    }

    private static int execute(CommandContext<CommandSourceStack> context, Level level) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }

        try {
            BlockPos pos = player.blockPosition();

            switch (level) {
                case CHUNK -> sendSampleInfo(player, pos);
                case CELL -> sendCellInfo(player, pos);
                case REGION -> sendRegionInfo(player, pos);
                default -> {
                    sendSampleInfo(player, pos);
                    sendCellInfo(player, pos);
                    sendRegionInfo(player, pos);
                }

            }
        } catch (Exception e) {
            RiverTale.LOGGER.error("Error executing sample command", e);
            return 0;
        }

        return 1;
    }

    private static void sendSampleInfo(ServerPlayer player, BlockPos pos) {
        ChunkPos chunk = new ChunkPos(pos);
        Sample sample = SampleCache.get().getOrCompute(chunk);
        int sampleX = chunk.getMiddleBlockX();
        int sampleZ = chunk.getMiddleBlockZ();
        int y = pos.getY();

        player.sendSystemMessage(withTeleport("Sample " + chunk, sampleX, y, sampleZ));
        player.sendSystemMessage(Component.literal("  ocean: " + sample.isOcean()));
        player.sendSystemMessage(Component.literal("  continents: " + format(sample.continents())));
        player.sendSystemMessage(Component.literal("  Estimated base terrain Y: " + sample.terrainHeight()));
        player.sendSystemMessage(Component.literal("  erosion: " + formatNullable(sample.erosion())));
        player.sendSystemMessage(Component.literal("  Source ridge signal: " + formatNullable(sample.ridges())));
        player.sendSystemMessage(Component.literal("  Folded ridge signal (diagnostic): " + (sample.ridges() != null ? format(sample.ridgesFolded()) : "null")));
        player.sendSystemMessage(Component.literal("  temperature: " + formatNullable(sample.temperature())));
        player.sendSystemMessage(Component.literal("  vegetation: " + formatNullable(sample.vegetation())));
    }

    private static void sendCellInfo(ServerPlayer player, BlockPos pos) {
        CellPos cellPos = new CellPos(pos);
        ServerChunkCache chunkSource = player.serverLevel().getChunkSource();
        RandomState state = chunkSource.randomState();
        Cell cell = RiverShaping.preclassify(cellPos, state);
        RiverRegion region = RiverShaping.getReady(cellPos.getRegion(), state);
        int seaLevel = RiverShaping.seaLevel(state).orElseGet(() -> chunkSource.getGenerator().getSeaLevel());
        CellData data = region == null ? null : region.cells().get(cellPos);
        Cell classified = data == null ? cell : data.cell();
        int y = pos.getY();

        player.sendSystemMessage(withTeleport("=== Cell at " + cellPos + " ===", cellPos.getMiddleBlockX(), y, cellPos.getMiddleBlockZ()));
        player.sendSystemMessage(Component.literal("  Samples: " + cell.samplePositions().size()));
        player.sendSystemMessage(Component.literal("  Average estimated base terrain Y: " + cell.averageEstimatedTerrainHeight()));
        player.sendSystemMessage(Component.literal("  Average continents: " + format(cell.averageContinents())));
        player.sendSystemMessage(Component.literal("  Class: " + classified.feature().name()));
        player.sendSystemMessage(Component.literal("  Tags: " + CellTag.format(classified.tags())));
        player.sendSystemMessage(Component.literal("  Flow directions: " + cell.flowDirections() + " (sorted by steepness)"));
        player.sendSystemMessage(Component.literal("  isOcean: " + cell.isOcean() + ", isBasin: " + cell.isBasin(seaLevel)));

        try {
            player.sendSystemMessage(Component.literal("  Average erosion: " + format(cell.averageErosion())));
            player.sendSystemMessage(Component.literal("  Average source ridge signal: " + format(cell.averageRidges())));
            player.sendSystemMessage(Component.literal("  Average temperature: " + format(cell.averageTemperature())));
            player.sendSystemMessage(Component.literal("  Average vegetation: " + format(cell.averageVegetation())));
        } catch (IllegalStateException e) {
            player.sendSystemMessage(Component.literal("  (no enriched sample data)"));
        }
    }

    private static void sendRegionInfo(ServerPlayer player, BlockPos pos) {
        RegionPos regionPos = new RegionPos(pos);
        Region region = RegionCache.get().getOrCompute(regionPos);

        Map<CellType, Integer> counts = countCellTypes(regionPos);

        player.sendSystemMessage(Component.literal("Region " + regionPos));
        player.sendSystemMessage(Component.literal("  type: " + region.type().name()));
        for (CellType type : CellType.values()) {
            int count = counts.getOrDefault(type, 0);
            player.sendSystemMessage(Component.literal("  " + type.name() + ": " + count));
        }
    }

    private static Map<CellType, Integer> countCellTypes(RegionPos regionPos) {
        Map<CellType, Integer> counts = new EnumMap<>(CellType.class);
        CellPos min = regionPos.getMinCell();
        int cells = CommonConfig.get().cellsPerRegion();
        CellCache cellCache = CellCache.get();

        for (int x = 0; x < cells; x++) {
            for (int z = 0; z < cells; z++) {
                Cell cell = cellCache.getOrCompute(new CellPos(min.x() + x, min.z() + z));
                CellType type = cell.feature().type;
                counts.merge(type, 1, Integer::sum);
            }
        }

        return counts;
    }

    private static String format(double value) {
        return String.format("%.3f", value);
    }

    private static String formatNullable(Double value) {
        return value != null ? String.format("%.3f", value) : "(not computed)";
    }

    private static MutableComponent withTeleport(String text, int x, int y, int z) {
        String command = "/tp @s " + x + " " + y + " " + z;
        return Component.literal(text)
            .withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private enum Level {
        ALL,
        CHUNK,
        CELL,
        REGION;
    }
}
