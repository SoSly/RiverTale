package org.sosly.rivertale.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.RandomState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.world.RiverShaping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CellReportCommandsTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void reportsTheReadyFeatureAndAllTags() throws Exception {
        CellPos pos = new CellPos(BlockPos.ZERO);
        Cell waterfall = new Cell(pos, Set.of()).withFeature(Feature.WATERFALL)
            .withAddedTags(Set.of(CellTag.SWALLET, CellTag.SUBTERRANEAN, CellTag.RESURGENCE));
        RiverRegion region = mock(RiverRegion.class);
        when(region.cells()).thenReturn(Map.of(pos, new CellData(waterfall, 100)));

        for (Command<CommandSourceStack> command : cellReports()) {
            assertReport(command, region, "Class: WATERFALL", "Tags: SWALLET, SUBTERRANEAN, RESURGENCE");
        }
    }

    @Test
    void reportsThePreclassifiedFeatureWhenNoSnapshotIsReady() throws Exception {
        for (Command<CommandSourceStack> command : cellReports()) {
            assertReport(command, null, "Class: SPRING", "Tags: (none)");
        }
    }

    private static List<Command<CommandSourceStack>> cellReports() {
        return List.of(DebugCommand.register().build().getCommand(), SampleCommand.register().build().getChild("cell").getCommand());
    }

    @SuppressWarnings("unchecked")
    private static void assertReport(Command<CommandSourceStack> command, RiverRegion region, String classLine, String tagsLine) throws Exception {
        CellPos pos = new CellPos(BlockPos.ZERO);
        Cell sampled = mock(Cell.class);
        when(sampled.feature()).thenReturn(Feature.SPRING);
        ServerPlayer player = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        when(player.blockPosition()).thenReturn(BlockPos.ZERO);
        RandomState state = player.serverLevel().getChunkSource().randomState();
        CommandSourceStack source = mock(CommandSourceStack.class);
        when(source.getPlayer()).thenReturn(player);
        CommandContext<CommandSourceStack> context = mock(CommandContext.class);
        when(context.getSource()).thenReturn(source);

        try (MockedStatic<RiverShaping> shaping = mockStatic(RiverShaping.class)) {
            shaping.when(() -> RiverShaping.preclassify(pos, state)).thenReturn(sampled);
            shaping.when(() -> RiverShaping.getReady(pos.getRegion(), state)).thenReturn(region);
            assertEquals(1, command.run(context));
        }
        ArgumentCaptor<Component> output = ArgumentCaptor.forClass(Component.class);
        verify(player, atLeastOnce()).sendSystemMessage(output.capture());
        List<String> lines = output.getAllValues().stream().map(Component::getString).map(String::trim).toList();
        assertTrue(lines.contains(classLine), lines.toString());
        assertTrue(lines.contains(tagsLine), lines.toString());
    }
}
