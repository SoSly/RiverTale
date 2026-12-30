package org.sosly.rivertale.command;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.sosly.rivertale.world.RiverShaping;

public class RiverTaleCommand {

    public static void onCommandRegister(CommandDispatcher<CommandSourceStack> dispatcher) {

        dispatcher.register(Commands.literal("rivertale")
            .executes(context -> {
                context.getSource().sendSuccess(() -> Component.literal(
                    "RiverTale terrain tools require a Lithosphere or ReTerraForged Overworld."
                ), false);
                return 1;
            })
            .then(BoundariesCommand.register().requires(RiverTaleCommand::supportsTerrain))
            .then(DebugCommand.register().requires(RiverTaleCommand::supportsTerrain))
            .then(MetricsCommand.register())
            .then(RebuildCommand.register())
            .then(RegionSetCommand.register().requires(RiverTaleCommand::supportsTerrain))
            .then(SampleCommand.register().requires(RiverTaleCommand::supportsTerrain))
            .then(VisCommand.register().requires(RiverTaleCommand::supportsTerrain))
        );
    }

    private static boolean supportsTerrain(CommandSourceStack source) {
        return RiverShaping.isActive(source.getLevel().getChunkSource().randomState());
    }
}
