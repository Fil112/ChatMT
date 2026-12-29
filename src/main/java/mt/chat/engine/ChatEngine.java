package mt.chat.engine;

import me.clip.placeholderapi.PlaceholderAPI;
import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerChatEvent;

public class ChatEngine {

    private final MonolithLoader loader;
    private final MiniMessage miniMessage;

    public ChatEngine(MonolithLoader loader) {
        this.loader = loader;
        this.miniMessage = MiniMessage.miniMessage();
    }

    public void processChat(AsyncPlayerChatEvent event) {
        Player sender = event.getPlayer();
        String originalMessage = event.getMessage();

        event.setCancelled(true);

        // 1. Проверка тематических веток (#торговля, #help, #staff)
        if (loader.getChannelManager() != null) {
            ChatChannel channel = loader.getChannelManager().findChannel(originalMessage);
            if (channel != null) {
                handleChannelMessage(sender, channel, originalMessage);
                return;
            }
        }

        // 2. Локальный / Глобальный чат
        int localRadius = loader.getConfigManager().getConfig().getInt("chat.local-radius", 100);
        String globalPrefix = loader.getConfigManager().getConfig().getString("chat.global-prefix", "!");

        boolean isGlobal = false;
        String formatPath = "formats.local";
        String finalMessage = originalMessage;

        if (localRadius == -1) {
            isGlobal = true;
            formatPath = "formats.global";
        } else if (originalMessage.startsWith(globalPrefix)) {
            isGlobal = true;
            formatPath = "formats.global";
            finalMessage = originalMessage.substring(globalPrefix.length()).trim();

            if (finalMessage.isEmpty()) return;
        }

        String configFormatPath = isGlobal ? "chat.format.global" : "chat.format.local";
        String configFormat = loader.getConfigManager().getConfig().getString(configFormatPath);
        String format;
        if (configFormat != null && !configFormat.trim().isEmpty()) {
            format = configFormat;
        } else {
            format = loader.getConfigManager().getMessages().getString(formatPath, "<gray>%player_name% <dark_gray>» <white><message>");
        }
        scheduleDispatch(sender, originalMessage, finalMessage, format, isGlobal, localRadius, "[Chat]");
    }

    private void handleChannelMessage(Player sender, ChatChannel channel, String rawMessage) {
        if (channel.getPermission() != null && !channel.getPermission().isEmpty()) {
            if (!sender.hasPermission(channel.getPermission())) {
                String noPermMsg = loader.getConfigManager().getMessages().getString(
                        "channels.no-permission",
                        "<red>У вас нет доступа к этому каналу чата!"
                );
                ColorUtils.send(sender, noPermMsg);
                return;
            }
        }

        String messageContent = channel.extractMessage(rawMessage);
        if (messageContent.isEmpty()) {
            return;
        }

        boolean isGlobal = (channel.getRadius() <= 0);
        scheduleDispatch(sender, rawMessage, messageContent, channel.getFormat(), isGlobal, channel.getRadius(), "[" + channel.getId() + "]");

        // Отправка в сеть BMT для персонала (чистый текст без тегов упоминаний)
        if (channel.getId().equalsIgnoreCase("staff") && loader.getNetworkManager() != null && loader.getNetworkManager().isSyncStaff()) {
            loader.getNetworkManager().sendStaffChat(sender.getName(), messageContent);
        }
    }

    /**
     * Переносит работу с PlaceholderAPI, getWorld().getPlayers(), distance() и playSound()
     * в главный поток сервера для полной потокобезопасности.
     */
    private void scheduleDispatch(Player sender, String originalRaw, String rawTextToSend, String formatTemplate, boolean isGlobal, int radius, String logPrefix) {
        if (Bukkit.isPrimaryThread()) {
            dispatchMessage(sender, originalRaw, rawTextToSend, formatTemplate, isGlobal, radius, logPrefix);
        } else {
            Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                if (!sender.isOnline()) return;
                dispatchMessage(sender, originalRaw, rawTextToSend, formatTemplate, isGlobal, radius, logPrefix);
            });
        }
    }

    private void dispatchMessage(Player sender, String originalRaw, String rawTextToSend, String formatTemplate, boolean isGlobal, int radius, String logPrefix) {
        String hoverText = ColorUtils.escapeQuoted(loader.getConfigManager().getMessages().getString(
                "formats.chat-hover",
                "<gray>Нажмите, чтобы написать в ЛС"
        ));
        String safeSenderName = ColorUtils.escapeTags(sender.getName());
        String interactiveName = "<click:suggest_command:'/msg " + ColorUtils.escapeQuoted(sender.getName()) + " '>" +
                "<hover:show_text:'" + hoverText + "'>" +
                safeSenderName +
                "</hover></click>";

        String format = formatTemplate
                .replace("%player_name%", interactiveName)
                .replace("%player%", interactiveName);

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            format = PlaceholderAPI.setPlaceholders(sender, format);
        }

        // Экранируем MiniMessage-теги в тексте игрока ПЕРЕД обработкой упоминаний
        String escapedText = ColorUtils.escapeTags(rawTextToSend);
        String displayText = escapedText;

        if (loader.getMentionManager() != null) {
            displayText = loader.getMentionManager().processMentions(sender, escapedText);
        }

        format = format.replace("<message>", displayText).replace("%message%", displayText);

        // Отправляем настоящие Component через BukkitAudiences, чтобы работали click/hover события
        Component readyComponent = miniMessage.deserialize(format);

        boolean hoverEnabled = loader.getConfigManager().getConfig().getBoolean("chat.hover-moderation.enabled", true);
        Component staffComponent = readyComponent;
        if (hoverEnabled) {
            String staffFormat = getHoverModeration(sender.getName()) + format;
            staffComponent = miniMessage.deserialize(staffFormat);
        }

        if (isGlobal) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.equals(sender) || !loader.getIgnoreManager().isIgnored(p.getUniqueId(), sender.getUniqueId())) {
                    if (hoverEnabled && p.hasPermission("chatmt.admin.hover") && !p.equals(sender)) {
                        ColorUtils.sendPlayer(p, staffComponent);
                    } else {
                        ColorUtils.sendPlayer(p, readyComponent);
                    }
                }
            }
            ColorUtils.send(Bukkit.getConsoleSender(), Component.text(logPrefix + " ").append(readyComponent));

            // В сеть отправляем чистый глобальный чат без тегов упоминаний
            if (logPrefix.equals("[Chat]") && loader.getNetworkManager() != null && loader.getNetworkManager().isSyncGlobal()) {
                loader.getNetworkManager().sendGlobalChat(sender.getName(), rawTextToSend);
            }
        } else {
            int receiversCount = 0;
            Location senderLoc = sender.getLocation();
            for (Player p : sender.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(senderLoc) <= (double) radius * radius) {
                    if (p.equals(sender) || !loader.getIgnoreManager().isIgnored(p.getUniqueId(), sender.getUniqueId())) {
                        if (hoverEnabled && p.hasPermission("chatmt.admin.hover") && !p.equals(sender)) {
                            ColorUtils.sendPlayer(p, staffComponent);
                        } else {
                            ColorUtils.sendPlayer(p, readyComponent);
                        }
                        receiversCount++;
                    }
                }
            }

            ColorUtils.send(Bukkit.getConsoleSender(), Component.text(logPrefix + " [Local] ").append(readyComponent));

            if (receiversCount == 1) {
                String globalPrefix = loader.getConfigManager().getConfig().getString("chat.global-prefix", "!");
                String nobodyMsg = loader.getConfigManager().getMessages().getString(
                        "system.nobody-heard",
                        "<gray>[<red>!<gray>] <red>Вас никто не услышал... Напишите <yellow>%prefix% <red>перед сообщением для глобального чата."
                );
                ColorUtils.send(sender, nobodyMsg.replace("%prefix%", ColorUtils.escapeTags(globalPrefix)));
            }
        }

        if (loader.getLoggerMT() != null) {
            loader.getLoggerMT().logChat(sender.getName(), originalRaw, isGlobal);
        }
    }

    private String getHoverModeration(String targetName) {
        String muteHover = ColorUtils.escapeQuoted(loader.getConfigManager().getMessages().getString("punishments.hover-mute", "<red>Нажмите, чтобы выдать мут"));
        String warnHover = ColorUtils.escapeQuoted(loader.getConfigManager().getMessages().getString("punishments.hover-warn", "<yellow>Нажмите, чтобы выдать варн"));
        String kickHover = ColorUtils.escapeQuoted(loader.getConfigManager().getMessages().getString("punishments.hover-kick", "<dark_red>Нажмите, чтобы кикнуть"));
        String quotedTarget = ColorUtils.escapeQuoted(targetName);

        String muteBtn = "<click:suggest_command:'/mute " + quotedTarget + " 1h '><hover:show_text:'" + muteHover + "'><dark_gray>[<red>М<dark_gray>]</hover></click>";
        String warnBtn = "<click:suggest_command:'/warn " + quotedTarget + " '><hover:show_text:'" + warnHover + "'><dark_gray>[<yellow>В<dark_gray>]</hover></click>";
        String kickBtn = "<click:suggest_command:'/kick " + quotedTarget + " '><hover:show_text:'" + kickHover + "'><dark_gray>[<dark_red>К<dark_gray>]</hover></click>";

        return muteBtn + " " + warnBtn + " " + kickBtn + " ";
    }
}