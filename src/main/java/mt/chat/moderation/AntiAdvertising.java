package mt.chat.moderation;

import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AntiAdvertising {

    private final MonolithLoader loader;
    // Регулярка для отлова ссылок и IP-адресов. Ловит всё: от site.com до 192.168.0.1
    private final Pattern urlPattern = Pattern.compile("(?i)\\b((?:[a-z0-9-]+\\.)+[a-z]{2,}|(?:\\d{1,3}\\.){3}\\d{1,3})\\b");

    public AntiAdvertising(MonolithLoader loader) {
        this.loader = loader;
    }

    public boolean hasAds(Player player, String message) {
        // У админов и ютуберов иммунитет
        if (player.hasPermission("chatmt.bypass.ads")) return false;

        boolean enabled = loader.getConfigManager().getConfig().getBoolean("filters.advertising.enabled", true);
        if (!enabled) return false;

        List<String> whitelist = loader.getConfigManager().getConfig().getStringList("filters.advertising.whitelist");

        // 1. Проверяем каждый домен/IP в исходном сообщении (с заменой запятых на точки)
        if (containsBlockedDomain(message.replace(",", "."), whitelist)) {
            block(player);
            return true;
        }

        // 2. Проверяем схлопнутую строку (без пробелов) для защиты от обхода "e v i l . r u"
        //    Предварительно вырезаем явно разрешенные домены как отдельные токены, чтобы "vk.com evil.ru" не склеились
        String cleanedForNoSpaces = message.replace(",", ".");
        for (String allowed : whitelist) {
            if (allowed == null || allowed.trim().isEmpty()) continue;
            cleanedForNoSpaces = cleanedForNoSpaces.replaceAll("(?i)(^|\\s)(https?://)?(www\\.)?" + Pattern.quote(allowed.trim()) + "(/\\S*)?(?=\\s|$)", " ");
        }
        String noSpaces = cleanedForNoSpaces.replace(" ", "");
        if (containsBlockedDomain(noSpaces, whitelist)) {
            block(player);
            return true;
        }

        return false;
    }

    private boolean containsBlockedDomain(String input, List<String> whitelist) {
        Matcher matcher = urlPattern.matcher(input);
        while (matcher.find()) {
            String foundDomain = matcher.group(1).toLowerCase();
            if (foundDomain.startsWith("www.")) {
                foundDomain = foundDomain.substring(4);
            }
            if (!isWhitelisted(foundDomain, whitelist)) {
                return true;
            }
        }
        return false;
    }

    private boolean isWhitelisted(String foundDomain, List<String> whitelist) {
        for (String allowed : whitelist) {
            if (allowed == null || allowed.trim().isEmpty()) continue;
            String normalizedAllowed = allowed.trim().toLowerCase();
            if (normalizedAllowed.startsWith("www.")) {
                normalizedAllowed = normalizedAllowed.substring(4);
            }
            if (foundDomain.equals(normalizedAllowed) || foundDomain.endsWith("." + normalizedAllowed)) {
                return true;
            }
        }
        return false;
    }

    private void block(Player player) {
        String blockMsg = loader.getConfigManager().getMessages().getString("system.ad-blocked", "<red>Реклама на сервере запрещена!");
        ColorUtils.send(player, blockMsg);
    }
}