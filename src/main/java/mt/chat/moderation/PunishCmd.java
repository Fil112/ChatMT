package mt.chat.moderation;

import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PunishCmd implements CommandExecutor {

    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)([smhdw])$", Pattern.CASE_INSENSITIVE);

    private final MonolithLoader loader;

    public PunishCmd(MonolithLoader loader) {
        this.loader = loader;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmdName = command.getName().toLowerCase();

        // Строгая проверка прав для конкретной команды наказания
        if (!sender.hasPermission("chatmt.punish." + cmdName)) {
            String noPerm = loader.getConfigManager().getMessages().getString("system.no-permission", "<red>У вас нет прав на эту команду!");
            ColorUtils.send(sender, noPerm);
            return true;
        }

        if (args.length < 1) {
            ColorUtils.send(sender, "<red>Использование: /" + cmdName + " <игрок> [время] [причина]");
            return true;
        }

        String targetName = args[0];
        String defaultReason = loader.getConfigManager().getMessages().getString("punishments.default-reason", "Нарушение правил");

        // --- Обработка UNBAN (асинхронно по БД) ---
        if (cmdName.equals("unban")) {
            loader.getPunishManager().unbanPlayer(sender, targetName);
            return true;
        }

        // --- Обработка UNMUTE (асинхронно по БД) ---
        if (cmdName.equals("unmute")) {
            loader.getPunishManager().unmutePlayer(sender, targetName);
            return true;
        }

        // --- Обработка UNWARN (асинхронно по БД) ---
        if (cmdName.equals("unwarn")) {
            loader.getPunishManager().unwarnPlayer(sender, targetName);
            return true;
        }

        // --- Обработка KICK ---
        if (cmdName.equals("kick")) {
            Player targetPlayer = Bukkit.getPlayer(targetName);
            if (targetPlayer == null || !targetPlayer.isOnline()) {
                String offlineMsg = loader.getConfigManager().getMessages().getString("system.player-offline", "<gray>Игрок не найден или оффлайн.");
                ColorUtils.send(sender, offlineMsg);
                return true;
            }

            String reason = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : defaultReason;
            String rawMessage = loader.getConfigManager().getMessages().getString("punishments.kick-screen", "<red>Вы были кикнуты!\n<gray>Причина: <white>%reason%");
            targetPlayer.kickPlayer(ColorUtils.colorize(rawMessage.replace("%reason%", ColorUtils.escapeTags(reason))));

            String bcMsg = loader.getConfigManager().getMessages().getString("punishments.kick-broadcast", "<dark_gray>[<red>!<dark_gray>] <white>%player% <gray>был кикнут. Причина: <white>%reason%");
            ColorUtils.broadcast(bcMsg
                    .replace("%player%", ColorUtils.escapeTags(targetName))
                    .replace("%reason%", ColorUtils.escapeTags(reason)));

            loader.getLoggerMT().logPunish(sender.getName(), targetName, "KICK", reason);
            return true;
        }

        // --- Обработка BAN (с поддержкой времени: 10s, 30m, 1h, 7d, 2w, perm) ---
        if (cmdName.equals("ban")) {
            long parsedDuration = args.length > 1 ? parseDuration(args[1]) : Long.MIN_VALUE;
            final long durationMillis;
            final String reason;
            if (parsedDuration != Long.MIN_VALUE) {
                durationMillis = parsedDuration;
                reason = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : defaultReason;
            } else {
                durationMillis = -1L;
                reason = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : defaultReason;
            }

            loader.getPunishManager().resolvePlayerAsync(targetName, offlineTarget -> {
                UUID targetUUID = offlineTarget.getUniqueId();
                Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                    loader.getPunishManager().banPlayer(targetUUID, durationMillis, sender.getName(), reason);

                    String bcMsg = loader.getConfigManager().getMessages().getString("punishments.ban-broadcast", "<dark_gray>[<red>!<dark_gray>] <white>%player% <gray>забанен. Причина: <white>%reason%");
                    ColorUtils.broadcast(bcMsg
                            .replace("%player%", ColorUtils.escapeTags(targetName))
                            .replace("%reason%", ColorUtils.escapeTags(reason)));

                    loader.getLoggerMT().logPunish(sender.getName(), targetName, "BAN", reason);
                });
            });
            return true;
        }

        // --- Обработка MUTE (с поддержкой времени: 10s, 30m, 1h, 7d, 2w, perm) ---
        if (cmdName.equals("mute")) {
            long parsedDuration = args.length > 1 ? parseDuration(args[1]) : Long.MIN_VALUE;
            final long durationMillis;
            final String reason;
            if (parsedDuration != Long.MIN_VALUE) {
                durationMillis = parsedDuration;
                reason = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : defaultReason;
            } else {
                durationMillis = -1L;
                reason = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : defaultReason;
            }

            loader.getPunishManager().resolvePlayerAsync(targetName, offlineTarget -> {
                if (offlineTarget == null || (!offlineTarget.hasPlayedBefore() && !offlineTarget.isOnline())) {
                    Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                        String notFound = loader.getConfigManager().getMessages().getString("system.player-not-found", "<gray>Игрок никогда не играл на сервере.");
                        ColorUtils.send(sender, notFound);
                    });
                    return;
                }

                UUID targetUUID = offlineTarget.getUniqueId();
                Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                    loader.getPunishManager().mutePlayer(targetUUID, durationMillis, sender.getName(), reason);

                    String bcMsg = loader.getConfigManager().getMessages().getString("punishments.mute-broadcast", "<dark_gray>[<red>!<dark_gray>] <white>%player% <gray>получил мут. Причина: <white>%reason%");
                    ColorUtils.broadcast(bcMsg
                            .replace("%player%", ColorUtils.escapeTags(targetName))
                            .replace("%reason%", ColorUtils.escapeTags(reason)));

                    loader.getLoggerMT().logPunish(sender.getName(), targetName, "MUTE", reason);
                });
            });
            return true;
        }

        // --- Обработка WARN (асинхронно по БД) ---
        if (cmdName.equals("warn")) {
            String reason = args.length > 1 ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)) : defaultReason;
            loader.getPunishManager().resolvePlayerAsync(targetName, offlineTarget ->
                    loader.getPunishManager().warnPlayer(offlineTarget.getUniqueId(), targetName, sender, reason)
            );
            return true;
        }

        return true;
    }

    /**
     * Парсит длительность вида 30s, 15m, 1h, 7d, 2w, perm/-1.
     * Возвращает Long.MIN_VALUE если строка не является временем.
     */
    private long parseDuration(String input) {
        if (input == null) return Long.MIN_VALUE;
        String lower = input.toLowerCase();
        if (lower.equals("perm") || lower.equals("permanent") || lower.equals("-1")) {
            return -1L;
        }

        Matcher matcher = DURATION_PATTERN.matcher(lower);
        if (!matcher.matches()) {
            return Long.MIN_VALUE;
        }

        long amount;
        try {
            amount = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
        if (amount <= 0) return Long.MIN_VALUE;

        String unit = matcher.group(2);
        switch (unit) {
            case "s":
                return amount * 1000L;
            case "m":
                return amount * 60_000L;
            case "h":
                return amount * 3_600_000L;
            case "d":
                return amount * 86_400_000L;
            case "w":
                return amount * 604_800_000L;
            default:
                return Long.MIN_VALUE;
        }
    }
}