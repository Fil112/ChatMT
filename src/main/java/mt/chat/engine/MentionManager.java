package mt.chat.engine;

import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MentionManager implements Listener {

    private final MonolithLoader loader;

    // Тайминги последней активности игроков для встроенного детектора AFK
    private final Map<UUID, Long> lastActivity = new ConcurrentHashMap<>();

    public MentionManager(MonolithLoader loader) {
        this.loader = loader;
        // Регистрируем листенер активности прямо здесь
        Bukkit.getPluginManager().registerEvents(this, loader.getPlugin());
    }

    /**
     * Оставил для обратной совместимости, если где-то вызывается без sender
     */
    public String processMentions(String message) {
        return processMentions(null, message);
    }

    /**
     * Подсветка ника, звонкий звук и проверка на AFK
     */
    public String processMentions(Player sender, String message) {
        boolean enabled = loader.getConfigManager().getConfig().getBoolean("chat.mentions.enabled", true);
        if (!enabled) return message;

        // По умолчанию считаем игрока отошедшим через 3 минуты (180 сек)
        long afkTimeout = loader.getConfigManager().getConfig().getLong("chat.mentions.afk-seconds", 180) * 1000L;
        String mentionColor = loader.getConfigManager().getConfig().getString("chat.mentions.color", "<yellow><bold>");
        String soundName = loader.getConfigManager().getConfig().getString("chat.mentions.sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
        float volume = (float) loader.getConfigManager().getConfig().getDouble("chat.mentions.volume", 1.0);
        float pitch = (float) loader.getConfigManager().getConfig().getDouble("chat.mentions.pitch", 1.2);
        String processedMessage = message;

        for (Player target : Bukkit.getOnlinePlayers()) {
            String mentionTag = "@" + target.getName();
            Pattern pattern = Pattern.compile("(?i)(?<![a-zA-Z0-9_])" + Pattern.quote(mentionTag) + "(?![a-zA-Z0-9_])");
            Matcher matcher = pattern.matcher(processedMessage);

            // Если в сообщении тегнули игрока
            if (matcher.find()) {
                // Красим тег цветом из config.yml
                processedMessage = matcher.replaceAll(Matcher.quoteReplacement(mentionColor + mentionTag + "<reset><white>"));

                // Воспроизводим звук из config.yml (если не пустой)
                if (soundName != null && !soundName.trim().isEmpty()) {
                    try {
                        Sound sound = Sound.valueOf(soundName.trim().toUpperCase());
                        target.playSound(target.getLocation(), sound, volume, pitch);
                    } catch (IllegalArgumentException e) {
                        try {
                            target.playSound(target.getLocation(), Sound.valueOf("ORB_PICKUP"), volume, pitch);
                        } catch (Exception ignored) {}
                    }
                }

                // Проверяем AFK (не спамим, если игрок тегнул сам себя)
                if (sender != null && !sender.equals(target)) {
                    long lastActive = lastActivity.getOrDefault(target.getUniqueId(), System.currentTimeMillis());
                    if (System.currentTimeMillis() - lastActive > afkTimeout) {
                        String afkNotice = loader.getConfigManager().getMessages().getString("system.afk-notice");
                        if (afkNotice == null || afkNotice.isEmpty()) {
                            afkNotice = loader.getConfigManager().getMessages().getString(
                                    "formats.afk-notice",
                                    "<dark_gray>[<yellow>!<dark_gray>] <gray>Игрок <yellow>%target% <gray>отошел от клавиатуры (AFK)."
                            );
                        }
                        ColorUtils.send(sender, afkNotice.replace("%target%", ColorUtils.escapeTags(target.getName())));
                    }
                }
            }
        }

        return processedMessage;
    }

    // ==========================================
    // --- Отслеживание активности для AFK ---
    // ==========================================

    private void updateActivity(UUID uuid) {
        lastActivity.put(uuid, System.currentTimeMillis());
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        updateActivity(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        updateActivity(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        // Оптимизация: не триггерим при обычном повороте камеры, только при шагах между блоками
        if (event.getFrom().getBlockX() != event.getTo().getBlockX() ||
                event.getFrom().getBlockZ() != event.getTo().getBlockZ() ||
                event.getFrom().getBlockY() != event.getTo().getBlockY()) {
            updateActivity(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastActivity.remove(event.getPlayer().getUniqueId());
    }
}