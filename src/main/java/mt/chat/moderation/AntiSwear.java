package mt.chat.moderation;

import mt.chat.system.MonolithLoader;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class AntiSwear {

    private final MonolithLoader loader;

    // Соответствие кириллических букв их латинским двойникам для regex-замены
    private static final Map<Character, String> HOMOGLYPHS = new HashMap<>();
    static {
        HOMOGLYPHS.put('а', "[аa]");
        HOMOGLYPHS.put('о', "[оo]");
        HOMOGLYPHS.put('е', "[еe]");
        HOMOGLYPHS.put('с', "[сc]");
        HOMOGLYPHS.put('р', "[рp]");
        HOMOGLYPHS.put('х', "[хx]");
        HOMOGLYPHS.put('у', "[уy]");
        HOMOGLYPHS.put('м', "[мm]");
        HOMOGLYPHS.put('т', "[тt]");
        HOMOGLYPHS.put('в', "[вb]");
        HOMOGLYPHS.put('к', "[кk]");
    }

    public AntiSwear(MonolithLoader loader) {
        this.loader = loader;
    }

    public boolean containsSwear(Player player, String message) {
        if (player.hasPermission("chatmt.bypass.swear")) return false;
        if (!loader.getConfigManager().getConfig().getBoolean("filters.swear.enabled", true)) return false;

        List<String> badWords = loader.getConfigManager().getConfig().getStringList("filters.swear.words");
        String normalizedCyrillic = normalizeCyrillic(message);
        String normalizedLatin = normalizeLatin(message);

        for (String word : badWords) {
            if (word == null || word.trim().isEmpty()) continue;
            if (hasCyrillic(word)) {
                String normWord = normalizeCyrillic(word);
                if (!normWord.isEmpty() && normalizedCyrillic.contains(normWord)) {
                    return true;
                }
            } else {
                String normWord = normalizeLatin(word);
                if (!normWord.isEmpty() && normalizedLatin.contains(normWord)) {
                    return true;
                }
            }
        }
        return false;
    }

    public String filterSwear(Player player, String message) {
        if (player.hasPermission("chatmt.bypass.swear")) return message;

        boolean enabled = loader.getConfigManager().getConfig().getBoolean("filters.swear.enabled", true);
        if (!enabled) return message;

        List<String> badWords = loader.getConfigManager().getConfig().getStringList("filters.swear.words");
        String replaceChar = loader.getConfigManager().getConfig().getString("filters.swear.replace-char", "*");
        if (replaceChar == null || replaceChar.isEmpty()) {
            replaceChar = "*";
        }

        String normalizedCyrillic = normalizeCyrillic(message);
        String normalizedLatin = normalizeLatin(message);
        String filteredMessage = message;

        for (String word : badWords) {
            if (word == null || word.trim().isEmpty()) continue;

            boolean isCyrillic = hasCyrillic(word);
            String normalizedWord = isCyrillic ? normalizeCyrillic(word) : normalizeLatin(word);
            if (normalizedWord.isEmpty()) continue;

            String targetNormalized = isCyrillic ? normalizedCyrillic : normalizedLatin;
            if (targetNormalized.contains(normalizedWord)) {
                StringBuilder replacement = new StringBuilder();
                for (int i = 0; i < word.length(); i++) {
                    replacement.append(replaceChar);
                }

                String regexPattern = buildRegexPattern(word, isCyrillic);
                filteredMessage = filteredMessage.replaceAll("(?iu)" + regexPattern, java.util.regex.Matcher.quoteReplacement(replacement.toString()));
            }
        }

        return filteredMessage;
    }

    private boolean hasCyrillic(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'а' && c <= 'я') || c == 'ё') {
                return true;
            }
        }
        return false;
    }

    /**
     * Нормализация для кириллических слов (с деобфускацией латинских двойников).
     */
    private String normalizeCyrillic(String text) {
        text = text.toLowerCase();
        text = text.replace('a', 'а').replace('o', 'о').replace('e', 'е')
                .replace('c', 'с').replace('p', 'р').replace('x', 'х')
                .replace('y', 'у').replace('m', 'м').replace('t', 'т')
                .replace('b', 'в').replace('k', 'к');
        text = text.replaceAll("[^а-яё]", "");
        text = text.replaceAll("(.)\\1+", "$1");
        return text;
    }

    /**
     * Нормализация для латинских слов.
     */
    private String normalizeLatin(String text) {
        text = text.toLowerCase();
        text = text.replaceAll("[^a-z]", "");
        text = text.replaceAll("(.)\\1+", "$1");
        return text;
    }

    /**
     * Строит безопасную регулярку для замены слова с обходами (символы, повторы, двойники).
     */
    private String buildRegexPattern(String word, boolean isCyrillic) {
        StringBuilder regex = new StringBuilder();
        char[] chars = word.toLowerCase().toCharArray();

        for (int i = 0; i < chars.length; i++) {
            char c = chars[i];
            if (isCyrillic && HOMOGLYPHS.containsKey(c)) {
                regex.append(HOMOGLYPHS.get(c));
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
            if (Character.isLetterOrDigit(c)) {
                regex.append("+");
            }

            if (i < chars.length - 1) {
                regex.append("[^а-яёa-z]*");
            }
        }
        return regex.toString();
    }
}