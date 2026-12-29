package mt.chat.engine;

import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public class ChatGamesManager implements Listener {

    private final MonolithLoader loader;

    private BukkitTask gameTimerTask;
    private BukkitTask timeoutTask;

    // Потокобезопасное состояние текущей викторины
    private final AtomicBoolean isGameActive = new AtomicBoolean(false);
    private volatile String currentAnswer = "";
    private volatile long gameStartTime = 0L;

    public ChatGamesManager(MonolithLoader loader) {
        this.loader = loader;
        Bukkit.getPluginManager().registerEvents(this, loader.getPlugin());
    }

    public void start() {
        stop();

        boolean enabled = loader.getConfigManager().getConfig().getBoolean("games.enabled", true);
        if (!enabled) return;

        long intervalSeconds = loader.getConfigManager().getConfig().getLong("games.interval", 300);
        long intervalTicks = intervalSeconds * 20L;

        gameTimerTask = new BukkitRunnable() {
            @Override
            public void run() {
                startRandomGame();
            }
        }.runTaskTimer(loader.getPlugin(), intervalTicks, intervalTicks);
    }

    public void stop() {
        if (gameTimerTask != null && !gameTimerTask.isCancelled()) {
            gameTimerTask.cancel();
        }
        if (timeoutTask != null && !timeoutTask.isCancelled()) {
            timeoutTask.cancel();
        }
        isGameActive.set(false);
        currentAnswer = "";
    }

    /**
     * Запуск случайного события (Математика или Анаграмма)
     */
    public void startRandomGame() {
        int minPlayers = loader.getConfigManager().getConfig().getInt("games.min-players", 2);
        if (Bukkit.getOnlinePlayers().size() < minPlayers) {
            return;
        }

        if (isGameActive.get()) {
            return;
        }

        boolean playMath = ThreadLocalRandom.current().nextBoolean();
        if (playMath) {
            generateMathGame();
        } else {
            generateAnagramGame();
        }

        gameStartTime = System.currentTimeMillis();
        isGameActive.set(true);

        // Запускаем таймаут: если никто не ответит за указанное время
        long timeToAnswerSeconds = loader.getConfigManager().getConfig().getLong("games.time-to-answer", 30);
        timeoutTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (isGameActive.compareAndSet(true, false)) {
                    String answer = currentAnswer;
                    currentAnswer = "";
                    String timeoutMsg = loader.getConfigManager().getMessages().getString(
                            "games.timeout",
                            "<dark_gray>[<red>ИГРА<dark_gray>] <gray>Время вышло! Никто не дал верный ответ. Было загадано: <yellow>%answer%"
                    );
                    ColorUtils.broadcast(timeoutMsg.replace("%answer%", ColorUtils.escapeTags(answer)));
                }
            }
        }.runTaskLater(loader.getPlugin(), timeToAnswerSeconds * 20L);
    }

    private void generateMathGame() {
        int a = ThreadLocalRandom.current().nextInt(10, 100);
        int b = ThreadLocalRandom.current().nextInt(5, 50);
        int op = ThreadLocalRandom.current().nextInt(3); // 0: +, 1: -, 2: *

        String question;
        int result;

        switch (op) {
            case 0:
                result = a + b;
                question = a + " + " + b;
                break;
            case 1:
                result = a - b;
                question = a + " - " + b;
                break;
            case 2:
            default:
                int multA = ThreadLocalRandom.current().nextInt(3, 15);
                int multB = ThreadLocalRandom.current().nextInt(3, 12);
                result = multA * multB;
                question = multA + " * " + multB;
                break;
        }

        this.currentAnswer = String.valueOf(result);

        String msg = loader.getConfigManager().getMessages().getString(
                "games.math-question",
                "<dark_gray>[<gradient:#ffaa00:#ff5500>ИГРА</gradient><dark_gray>] <white>Решите пример: <yellow>%question% <gray>(напишите ответ в чат!)"
        );
        Bukkit.broadcastMessage(ColorUtils.colorize(msg.replace("%question%", question)));
    }

    private void generateAnagramGame() {
        List<String> words = loader.getConfigManager().getConfig().getStringList("games.words");
        if (words.isEmpty()) {
            words = Arrays.asList("алмаз", "эндермен", "крипер", "незерит", "верстак", "обсидиан");
        }

        String targetWord = words.get(ThreadLocalRandom.current().nextInt(words.size()));
        this.currentAnswer = targetWord.trim().toLowerCase();

        // Перемешиваем буквы (стараемся не оставить исходное слово неизменным)
        List<Character> letters = new ArrayList<Character>();
        for (char c : targetWord.toCharArray()) {
            letters.add(c);
        }
        String scrambledStr = targetWord;
        for (int attempt = 0; attempt < 10 && scrambledStr.equalsIgnoreCase(targetWord); attempt++) {
            Collections.shuffle(letters);
            StringBuilder sb = new StringBuilder();
            for (char c : letters) {
                sb.append(c);
            }
            scrambledStr = sb.toString();
        }

        String msg = loader.getConfigManager().getMessages().getString(
                "games.anagram-question",
                "<dark_gray>[<gradient:#ffaa00:#ff5500>ИГРА</gradient><dark_gray>] <white>Анаграмма: расшифруйте слово <yellow>%scrambled% <gray>(первый ответивший получит приз!)"
        );
        ColorUtils.broadcast(msg.replace("%scrambled%", ColorUtils.escapeTags(scrambledStr.toUpperCase())));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!isGameActive.get()) {
            return;
        }

        String expectedAnswer = currentAnswer;
        if (expectedAnswer.isEmpty()) {
            return;
        }

        Player player = event.getPlayer();
        if (loader.getPunishManager() != null && loader.getPunishManager().isMuted(player.getUniqueId())) {
            return;
        }

        String msg = event.getMessage().trim();

        // Проверяем точное совпадение ответа и атомарно завершаем игру (защита от двойной победы)
        if (msg.equalsIgnoreCase(expectedAnswer) && isGameActive.compareAndSet(true, false)) {
            currentAnswer = "";
            event.setCancelled(true);

            final Player winner = player;
            final String answer = expectedAnswer;

            if (timeoutTask != null && !timeoutTask.isCancelled()) {
                timeoutTask.cancel();
            }

            double duration = (System.currentTimeMillis() - gameStartTime) / 1000.0;
            String timeFormatted = String.format(Locale.US, "%.1f", duration);

            // Оповещаем весь сервер и выдаем награды в главном потоке
            List<String> commands = loader.getConfigManager().getConfig().getStringList("games.rewards");
            Bukkit.getScheduler().runTask(loader.getPlugin(), new Runnable() {
                @Override
                public void run() {
                    String winMsg = loader.getConfigManager().getMessages().getString(
                            "games.winner",
                            "<dark_gray>[<gradient:#00ff88:#00b4d8>ПОБЕДА</gradient><dark_gray>] <white>Игрок <yellow>%player% <white>первым ответил правильно: <green>%answer% <gray>(за %time% сек.)!"
                    );
                    winMsg = winMsg.replace("%player%", ColorUtils.escapeTags(winner.getName()))
                            .replace("%answer%", ColorUtils.escapeTags(answer))
                            .replace("%time%", timeFormatted);
                    ColorUtils.broadcast(winMsg);

                    for (String cmd : commands) {
                        String parsedCmd = cmd.replace("%player%", winner.getName());
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), parsedCmd);
                    }
                }
            });
        }
    }
}