package mt.chat.utils;

import net.kyori.adventure.platform.bukkit.BukkitAudiences;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ColorUtils {

    // Инициализируем инструменты один раз, чтобы не нагружать память
    private static final MiniMessage miniMessage = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer legacySerializer = LegacyComponentSerializer.builder()
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat() // Важно для совместимости со Spigot
            .build();

    private static volatile BukkitAudiences audiences;

    public static void initAudiences(BukkitAudiences bukkitAudiences) {
        audiences = bukkitAudiences;
    }

    public static void closeAudiences() {
        if (audiences != null) {
            audiences.close();
            audiences = null;
        }
    }

    /**
     * Превращает MiniMessage формат в Component (сохраняя click/hover события).
     */
    public static Component parse(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return miniMessage.deserialize(text);
    }

    /**
     * Экранирует MiniMessage-теги в пользовательском тексте (защита от инъекций).
     */
    public static String escapeTags(String text) {
        if (text == null || text.isEmpty()) return "";
        return miniMessage.escapeTags(text);
    }

    /**
     * Экранирует одинарные кавычки и спецсимволы для использования внутри hover:show_text:'...'.
     */
    public static String escapeQuoted(String text) {
        if (text == null || text.isEmpty()) return "";
        return text.replace("\\", "\\\\").replace("'", "\\'");
    }

    /**
     * Отправляет Component с полной поддержкой click/hover событий через Adventure API.
     */
    public static void send(CommandSender sender, Component component) {
        if (sender == null || component == null) return;
        BukkitAudiences current = audiences;
        if (current != null) {
            current.sender(sender).sendMessage(component);
        } else {
            sender.sendMessage(legacySerializer.serialize(component));
        }
    }

    /**
     * Отправляет MiniMessage строку с сохранением click/hover событий.
     */
    public static void send(CommandSender sender, String miniMessageText) {
        send(sender, parse(miniMessageText));
    }

    /**
     * Отправляет Component всем онлайн-игрокам и в консоль.
     */
    public static void broadcast(Component component) {
        if (component == null) return;
        BukkitAudiences current = audiences;
        if (current != null) {
            current.all().sendMessage(component);
        } else {
            Bukkit.broadcastMessage(legacySerializer.serialize(component));
        }
    }

    /**
     * Отправляет MiniMessage строку всем онлайн-игрокам и в консоль.
     */
    public static void broadcast(String miniMessageText) {
        broadcast(parse(miniMessageText));
    }

    /**
     * Отправляет Component конкретному игроку.
     */
    public static void sendPlayer(Player player, Component component) {
        if (player == null || component == null) return;
        BukkitAudiences current = audiences;
        if (current != null) {
            current.player(player).sendMessage(component);
        } else {
            player.sendMessage(legacySerializer.serialize(component));
        }
    }

    /**
     * Превращает MiniMessage формат в стандартную legacy/HEX строку (для API Spigot, требующих String).
     */
    public static String colorize(String text) {
        if (text == null || text.isEmpty()) return "";

        Component component = miniMessage.deserialize(text);
        return legacySerializer.serialize(component);
    }
}