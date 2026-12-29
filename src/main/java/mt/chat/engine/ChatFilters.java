package mt.chat.engine;

import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChatFilters {

    private final MonolithLoader loader;
    // Потокобезопасная мапа: время последнего сообщения каждого игрока в миллисекундах
    private final Map<UUID, Long> lastMessageTime = new ConcurrentHashMap<>();

    public ChatFilters(MonolithLoader loader) {
        this.loader = loader;
    }

    public void cleanup(UUID uuid) {
        lastMessageTime.remove(uuid);
    }

    /**
     * Проверяет сообщение на спам.
     * @return true, если сообщение нужно заблокировать (спам), false - если всё ок.
     */
    public boolean isSpamming(Player player) {
        // У администрации (и тех, кому выдано право) кулдауна нет
        if (player.hasPermission("chatmt.bypass.spam")) return false;

        boolean enabled = loader.getConfigManager().getConfig().getBoolean("filters.spam.enabled", true);
        if (!enabled) return false;

        double delaySeconds = loader.getConfigManager().getConfig().getDouble("filters.spam.delay-seconds", 1.5);
        long delayMillis = (long) (delaySeconds * 1000);

        long currentTime = System.currentTimeMillis();
        long lastTime = lastMessageTime.getOrDefault(player.getUniqueId(), 0L);

        // Если прошло меньше времени, чем указано в конфиге - блокируем
        if (currentTime - lastTime < delayMillis) {
            String cooldownMsg = loader.getConfigManager().getMessages().getString("system.cooldown", "<red>Не пишите так часто!");
            player.sendMessage(ColorUtils.colorize(cooldownMsg));
            return true;
        }

        // Записываем новое время сообщения
        lastMessageTime.put(player.getUniqueId(), currentTime);
        return false;
    }

    /**
     * Проверяет, превышает ли сообщение лимит заглавных букв.
     */
    public boolean isTooMuchCaps(Player player, String message) {
        if (player.hasPermission("chatmt.bypass.caps")) return false;
        if (!loader.getConfigManager().getConfig().getBoolean("filters.caps.enabled", true)) return false;

        int minLength = loader.getConfigManager().getConfig().getInt("filters.caps.min-length", 5);
        int maxPercent = loader.getConfigManager().getConfig().getInt("filters.caps.max-percent", 70);

        if (message.length() < minLength) return false;

        int capsCount = 0;
        int letterCount = 0;

        for (char c : message.toCharArray()) {
            if (Character.isLetter(c)) {
                letterCount++;
                if (Character.isUpperCase(c)) {
                    capsCount++;
                }
            }
        }

        if (letterCount > 0) {
            int percent = (capsCount * 100) / letterCount;
            return percent >= maxPercent;
        }
        return false;
    }

    /**
     * Проверяет сообщение на обилие КАПСА и, при необходимости, понижает регистр.
     */
    public String applyAntiCaps(Player player, String message) {
        if (isTooMuchCaps(player, message)) {
            return message.toLowerCase();
        }
        return message;
    }
}