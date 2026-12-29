package mt.chat.utils;

import mt.chat.system.MonolithLoader;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class SpyManager {

    private final MonolithLoader loader;

    // Храним UUID игроков, у которых включен шпионаж
    private final Set<UUID> socialSpyActive = new HashSet<>();
    private final Set<UUID> commandSpyActive = new HashSet<>();

    public SpyManager(MonolithLoader loader) {
        this.loader = loader;
    }

    // --- Social Spy (Шпионаж за ЛС) ---

    public void toggleSocialSpy(Player player) {
        if (socialSpyActive.contains(player.getUniqueId())) {
            socialSpyActive.remove(player.getUniqueId());
            player.sendMessage(ColorUtils.colorize("<red>Social Spy выключен."));
        } else {
            socialSpyActive.add(player.getUniqueId());
            player.sendMessage(ColorUtils.colorize("<green>Social Spy включен. Вы видите чужие ЛС."));
        }
    }

    public void sendSocialSpyLog(Player sender, Player target, String message) {
        sendSocialSpyLog(sender.getName(), target.getName(), message, sender, target);
    }

    public void sendSocialSpyLog(String senderName, String targetName, String message, Player exclude1, Player exclude2) {
        String safeMessage = ColorUtils.escapeTags(message);
        String logMessage = "<dark_gray>[<red>Spy<dark_gray>] <gray>" + ColorUtils.escapeTags(senderName) + " -> " + ColorUtils.escapeTags(targetName) + ": <white>" + safeMessage;
        for (UUID uuid : socialSpyActive) {
            Player admin = Bukkit.getPlayer(uuid);
            // Отправляем лог админу, если он онлайн и не является ни отправителем, ни получателем
            if (admin != null && admin.isOnline() && !admin.equals(exclude1) && !admin.equals(exclude2)) {
                ColorUtils.send(admin, logMessage);
            }
        }
    }

    // --- Command Spy (Шпионаж за командами) ---

    public void toggleCommandSpy(Player player) {
        if (commandSpyActive.contains(player.getUniqueId())) {
            commandSpyActive.remove(player.getUniqueId());
            player.sendMessage(ColorUtils.colorize("<red>Command Spy выключен."));
        } else {
            commandSpyActive.add(player.getUniqueId());
            player.sendMessage(ColorUtils.colorize("<green>Command Spy включен. Вы видите вводимые команды."));
        }
    }

    public void sendCommandSpyLog(Player sender, String command) {
        String safeCommand = ColorUtils.escapeTags(command);
        String logMessage = "<dark_gray>[<yellow>Cmd<dark_gray>] <gray>" + ColorUtils.escapeTags(sender.getName()) + ": <white>" + safeCommand;
        for (UUID uuid : commandSpyActive) {
            Player admin = Bukkit.getPlayer(uuid);
            if (admin != null && admin.isOnline() && !admin.equals(sender)) {
                ColorUtils.send(admin, logMessage);
            }
        }
    }

    public void cleanup(UUID uuid) {
        socialSpyActive.remove(uuid);
        commandSpyActive.remove(uuid);
    }
}