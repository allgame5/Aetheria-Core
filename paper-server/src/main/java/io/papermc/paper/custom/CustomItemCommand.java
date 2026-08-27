package io.papermc.paper.custom;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Registers the {@code /givecustomitem <item>} command natively into the {@code Commands}
 * dispatcher.
 *
 * <p>The command is restricted to operators and inserts a configured custom item stack
 * directly into the executor's inventory without any Bukkit involvement.</p>
 */
public final class CustomItemCommand {

    private CustomItemCommand() {
    }

    /** Registers {@code /givecustomitem <item>} on the given dispatcher. */
    public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
        // Ensure the default custom items are registered before exposing the command.
        CustomItemManager.init();

        dispatcher.register(
            Commands.literal("givecustomitem")
                .requires(source -> source.getPlayer() != null && source.getBukkitSender().isOp())
                .then(
                    Commands.argument("item", StringArgumentType.word())
                        .executes(CustomItemCommand::execute)
                )
        );
    }

    private static int execute(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        final CommandSourceStack source = context.getSource();
        final ServerPlayer player = source.getPlayerOrException();

        final String id = StringArgumentType.getString(context, "item").toLowerCase(Locale.ROOT);
        final ItemStack stack = CustomItemManager.create(id);
        if (stack == null) {
            source.sendFailure(Component.literal("Unknown custom item: '" + id + "'."));
            return 0;
        }

        player.getInventory().add(stack);
        source.sendSuccess(() -> Component.literal("Given 1x ").append(stack.getDisplayName()), false);
        return 1;
    }
}