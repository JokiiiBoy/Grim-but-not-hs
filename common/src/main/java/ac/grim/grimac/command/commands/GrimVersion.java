package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

public class GrimVersion implements BuildableCommand {

    // Grim's update server only knows the original, so there is no update check
    private static final String PAGE = "https://github.com/JokiiiBoy/Grim-but-not-hs";

    public static void sendVersion(Sender sender) {
        sender.sendMessage(Component.text()
                .append(Component.text("GrimBNHS Version: ").color(NamedTextColor.GRAY))
                .append(Component.text(GrimAPI.INSTANCE.getExternalAPI().getGrimVersion()).color(NamedTextColor.AQUA))
                .build());
    }

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grimbnhs", "grim", "grimac")
                        .literal("version")
                        .permission("grim.version")
                        .handler(this::handleVersion)
        );
    }

    private void handleVersion(@NotNull CommandContext<Sender> context) {
        sendVersion(context.sender());
        context.sender().sendMessage(Component.text(PAGE).color(NamedTextColor.GRAY).decorate(TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.openUrl(PAGE)));
    }
}
