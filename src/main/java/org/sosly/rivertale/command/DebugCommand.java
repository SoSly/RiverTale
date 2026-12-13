package org.sosly.rivertale.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.world.RiverShaping;

public class DebugCommand {

    public static LiteralArgumentBuilder<CommandSourceStack> register() {
        return Commands.literal("debug")
                .executes(DebugCommand::river);
    }

    private static int river(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }

        try {
            BlockPos pos = player.blockPosition();
            sendRiverDebugInfo(player, pos);
        } catch (Exception e) {
            RiverTale.LOGGER.error("Error executing debug river command", e);
            return 0;
        }

        return 1;
    }

    private static void sendRiverDebugInfo(ServerPlayer player, BlockPos pos) {
        CellPos cellPos = new CellPos(pos);
        RandomState state = player.serverLevel().getChunkSource().randomState();
        Cell cell = RiverShaping.preclassify(cellPos, state);
        RiverRegion region = RiverShaping.getReady(cellPos.getRegion(), state);
        Watershed watershed = region == null ? null : region.watershedAt(cellPos);
        CellData data = region == null ? null : region.cells().get(cellPos);
        Cell classified = data == null ? cell : data.cell();

        player.sendSystemMessage(Component.literal("=== River Debug at " + pos.getX() + ", " + pos.getZ() + " ==="));
        player.sendSystemMessage(Component.literal("Cell: " + cellPos));
        player.sendSystemMessage(Component.literal("Class: " + classified.feature().name()));
        player.sendSystemMessage(Component.literal("Tags: " + CellTag.format(classified.tags())));

        String flowStr = cell.flowDirections().isEmpty()
            ? FlowDirection.NONE.name()
            : cell.flowDirections().get(0).name();
        player.sendSystemMessage(Component.literal("Flow: " + flowStr));

        if (watershed == null) {
            player.sendSystemMessage(Component.literal("Watershed: (none)"));
            return;
        }

        CellPos downstreamPos = watershed.downstream(cellPos);
        Set<CellPos> upstreamSet = watershed.upstream(cellPos);

        player.sendSystemMessage(Component.literal("Downstream: " + downstreamPos));
        player.sendSystemMessage(Component.literal("Upstream: " + upstreamSet.size() + " cells"));
        for (CellPos upstream : upstreamSet) {
            player.sendSystemMessage(Component.literal("  - " + upstream));
        }
    }
}
