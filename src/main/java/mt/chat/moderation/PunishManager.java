package mt.chat.moderation;

import mt.chat.system.MonolithLoader;
import mt.chat.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class PunishManager {

    private final MonolithLoader loader;

    // Потокобезопасные коллекции для кэширования данных из БД (для онлайн-игроков)
    private final Map<UUID, Long> mutedPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> warnedPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, Long> bannedPlayers = new ConcurrentHashMap<>();

    public PunishManager(MonolithLoader loader) {
        this.loader = loader;
    }

    // =====================================
    // 0. АСИНХРОННЫЙ ПОИСК ИГРОКА (БЕЗ ЛАГОВ)
    // =====================================

    public void resolvePlayerAsync(String targetName, Consumer<OfflinePlayer> callback) {
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            callback.accept(online);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            @SuppressWarnings("deprecation")
            OfflinePlayer offline = Bukkit.getOfflinePlayer(targetName);
            callback.accept(offline);
        });
    }

    // =====================================
    // 1. МУТЫ (MUTES)
    // =====================================

    public void mutePlayer(UUID uuid, long durationMillis, String adminName, String reason) {
        long expires = (durationMillis == -1) ? -1L : System.currentTimeMillis() + durationMillis;
        // Обновляем кэш только если игрок онлайн, чтобы не копить оффлайн-записи
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            mutedPlayers.put(uuid, expires);
        }

        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            String sql = "REPLACE INTO chatmt_mutes (uuid, admin_name, reason, expires) VALUES (?, ?, ?, ?)";
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, adminName);
                ps.setString(3, reason);
                ps.setLong(4, expires);
                ps.executeUpdate();
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при сохранении мута в БД: " + e.getMessage());
            }
        });
    }

    // Легаси-метод для обратной совместимости с внешним API и старыми модулями
    public void mutePlayer(UUID uuid, long durationMillis) {
        String defaultReason = loader.getConfigManager().getMessages().getString("punishments.default-reason", "Нарушение правил");
        String consoleName = loader.getConfigManager().getMessages().getString("system.console-name", "Console");
        mutePlayer(uuid, durationMillis, consoleName, defaultReason);
    }

    public void unmutePlayer(UUID uuid) {
        mutedPlayers.remove(uuid);

        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            String sql = "DELETE FROM chatmt_mutes WHERE uuid = ?";
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при удалении мута из БД: " + e.getMessage());
            }
        });
    }

    /**
     * Снятие мута администратором по нику (работает и для оффлайн-игроков через БД)
     */
    public void unmutePlayer(CommandSender sender, String targetName) {
        resolvePlayerAsync(targetName, target -> Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            UUID targetUUID = target.getUniqueId();
            boolean hasActiveMute = false;

            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT expires FROM chatmt_mutes WHERE uuid = ?")) {
                ps.setString(1, targetUUID.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long expires = rs.getLong("expires");
                        hasActiveMute = (expires == -1 || expires > System.currentTimeMillis());
                    }
                }
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при проверке мута в БД: " + e.getMessage());
            }

            if (!hasActiveMute && isMuted(targetUUID)) {
                hasActiveMute = true;
            }

            final boolean found = hasActiveMute;
            if (!found) {
                Bukkit.getScheduler().runTask(loader.getPlugin(), () ->
                        ColorUtils.send(sender, "<red>Игрок " + ColorUtils.escapeTags(targetName) + " не находится в муте!")
                );
                return;
            }

            unmutePlayer(targetUUID);
            Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                ColorUtils.send(sender, "<green>Мут снят с " + ColorUtils.escapeTags(targetName));
                Player online = Bukkit.getPlayer(targetUUID);
                if (online != null && online.isOnline()) {
                    ColorUtils.send(online, "<green>Ваш мут был снят!");
                }
                loader.getLoggerMT().logPunish(sender.getName(), targetName, "UNMUTE", "Снятие наказания");
            });
        }));
    }

    public boolean isMuted(UUID uuid) {
        if (!mutedPlayers.containsKey(uuid)) return false;

        long unMuteTime = mutedPlayers.get(uuid);
        if (unMuteTime == -1) return true; // Перманент

        if (System.currentTimeMillis() >= unMuteTime) {
            unmutePlayer(uuid);
            return false;
        }
        return true;
    }

    // =====================================
    // 2. БАНЫ (BANS)
    // =====================================

    public void banPlayer(UUID uuid, long durationMillis, String adminName, String reason) {
        long expires = (durationMillis == -1) ? -1L : System.currentTimeMillis() + durationMillis;
        bannedPlayers.put(uuid, expires);

        // Если игрок онлайн, кикаем его моментально в основном потоке
        Player target = Bukkit.getPlayer(uuid);
        if (target != null && target.isOnline()) {
            Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                String rawMessage = loader.getConfigManager().getMessages().getString("punishments.ban-screen", "&cВы заблокированы!\n&7Истекает через: &e%time%");
                String kickMessage = rawMessage.replace("%time%", formatTime(expires));
                target.kickPlayer(ChatColor.translateAlternateColorCodes('&', kickMessage));
            });
        } else {
            // Не храним оффлайн-баны в памяти
            bannedPlayers.remove(uuid);
        }

        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            String sql = "REPLACE INTO chatmt_bans (uuid, admin_name, reason, expires) VALUES (?, ?, ?, ?)";
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, adminName);
                ps.setString(3, reason);
                ps.setLong(4, expires);
                ps.executeUpdate();
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при сохранении бана в БД: " + e.getMessage());
            }
        });
    }

    /**
     * Системное снятие бана по UUID (чистит кэш и удаляет из БД)
     */
    public void unbanPlayer(UUID uuid) {
        bannedPlayers.remove(uuid);

        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            String sql = "DELETE FROM chatmt_bans WHERE uuid = ?";
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при удалении бана из БД: " + e.getMessage());
            }
        });
    }

    /**
     * Снятие бана администратором по нику (проверяет БД напрямую, работает для оффлайн-игроков)
     */
    public void unbanPlayer(CommandSender sender, String targetName) {
        resolvePlayerAsync(targetName, target -> Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            UUID targetUUID = target.getUniqueId();
            boolean hasActiveBan = false;

            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT expires FROM chatmt_bans WHERE uuid = ?")) {
                ps.setString(1, targetUUID.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long expires = rs.getLong("expires");
                        hasActiveBan = (expires == -1 || expires > System.currentTimeMillis());
                        if (!hasActiveBan) {
                            // Просроченный бан сразу чистим
                            unbanPlayer(targetUUID);
                        }
                    }
                }
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при проверке бана в БД: " + e.getMessage());
            }

            if (!hasActiveBan && isBanned(targetUUID)) {
                hasActiveBan = true;
            }

            final boolean found = hasActiveBan;
            if (!found) {
                Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                    String notBannedMsg = loader.getConfigManager().getMessages().getString(
                            "punishments.not-banned",
                            "<red>Игрок <yellow>%player% <red>не находится в бане!"
                    );
                    sendConverted(sender, notBannedMsg.replace("%player%", ColorUtils.escapeTags(targetName)));
                });
                return;
            }

            unbanPlayer(targetUUID);
            Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                String unbanMsg = loader.getConfigManager().getMessages().getString(
                        "punishments.unban-success",
                        "<green>Игрок <white>%player% <green>был успешно разблокирован!"
                );
                sendConverted(sender, unbanMsg.replace("%player%", ColorUtils.escapeTags(targetName)));
                loader.getLoggerMT().logPunish(sender.getName(), targetName, "UNBAN", "Снятие блокировки");
            });
        }));
    }

    public boolean isBanned(UUID uuid) {
        if (!bannedPlayers.containsKey(uuid)) return false;

        long unBanTime = bannedPlayers.get(uuid);
        if (unBanTime == -1) return true;

        if (System.currentTimeMillis() >= unBanTime) {
            unbanPlayer(uuid);
            return false;
        }
        return true;
    }

    // =====================================
    // 3. ВАРНЫ (WARNS)
    // =====================================

    public void warnPlayer(UUID uuid, String targetName) {
        String defaultReason = loader.getConfigManager().getMessages().getString("punishments.default-reason", "Нарушение правил");
        warnPlayer(uuid, targetName, null, defaultReason);
    }

    public void warnPlayer(UUID uuid, String targetName, CommandSender sender, String reason) {
        int maxWarns = loader.getConfigManager().getConfig().getInt("punishments.warn-limit", 3);
        long warnMuteDurationMillis = loader.getConfigManager().getConfig().getLong("punishments.warn-mute-duration", 7200) * 1000L;

        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            int dbWarns = 0;
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT warn_count FROM chatmt_warns WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        dbWarns = rs.getInt("warn_count");
                    }
                }
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при чтении варнов из БД: " + e.getMessage());
                return;
            }

            int currentWarns = dbWarns + 1;

            if (currentWarns >= maxWarns) {
                // Лимит достигнут -> сбрасываем варны и выдаем системный мут
                warnedPlayers.remove(uuid);
                try (Connection conn = loader.getDatabaseManager().getConnection();
                     PreparedStatement ps = conn.prepareStatement("DELETE FROM chatmt_warns WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    loader.getLoggerMT().error("Ошибка при сбросе варнов в БД: " + e.getMessage());
                }

                Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                    mutePlayer(uuid, warnMuteDurationMillis, "System", "Достигнут лимит варнов (" + maxWarns + ")");
                    String limitMsg = loader.getConfigManager().getMessages().getString(
                            "punishments.warn-limit-reached",
                            "<dark_gray>[<red>!<dark_gray>] <white>%player% <gray>получил системный мут за превышение лимита предупреждений."
                    );
                    ColorUtils.broadcast(limitMsg.replace("%player%", ColorUtils.escapeTags(targetName)));
                    if (sender != null) {
                        loader.getLoggerMT().logPunish(sender.getName(), targetName, "WARN", reason);
                    }
                });
            } else {
                // Сохраняем новый варн в БД и обновляем кэш только для онлайн-игроков
                try (Connection conn = loader.getDatabaseManager().getConnection();
                     PreparedStatement ps = conn.prepareStatement("REPLACE INTO chatmt_warns (uuid, warn_count) VALUES (?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setInt(2, currentWarns);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    loader.getLoggerMT().error("Ошибка при сохранении варна в БД: " + e.getMessage());
                }

                final int finalWarns = currentWarns;
                Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                    Player online = Bukkit.getPlayer(uuid);
                    if (online != null && online.isOnline()) {
                        warnedPlayers.put(uuid, finalWarns);
                    }
                    String bcMsg = loader.getConfigManager().getMessages().getString(
                            "punishments.warn-broadcast",
                            "<dark_gray>[<red>!<dark_gray>] <white>%player% <gray>получил предупреждение (<red>%current%/%max%<gray>). Причина: <white>%reason%"
                    );
                    ColorUtils.broadcast(bcMsg
                            .replace("%player%", ColorUtils.escapeTags(targetName))
                            .replace("%reason%", ColorUtils.escapeTags(reason))
                            .replace("%current%", String.valueOf(finalWarns))
                            .replace("%max%", String.valueOf(maxWarns)));
                    if (sender != null) {
                        loader.getLoggerMT().logPunish(sender.getName(), targetName, "WARN", reason);
                    }
                });
            }
        });
    }

    public void unwarnPlayer(UUID uuid) {
        Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            int currentWarns = getWarnsFromDb(uuid);
            if (currentWarns <= 0) return;

            int newWarns = currentWarns - 1;
            saveWarnsToDb(uuid, newWarns);
        });
    }

    public void unwarnPlayer(CommandSender sender, String targetName) {
        resolvePlayerAsync(targetName, target -> Bukkit.getScheduler().runTaskAsynchronously(loader.getPlugin(), () -> {
            UUID targetUUID = target.getUniqueId();
            int currentWarns = getWarnsFromDb(targetUUID);

            if (currentWarns <= 0) {
                Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                    String noWarns = loader.getConfigManager().getMessages().getString("punishments.no-warns", "<red>У игрока <yellow>%player% <red>нет предупреждений!");
                    ColorUtils.send(sender, noWarns.replace("%player%", ColorUtils.escapeTags(targetName)));
                });
                return;
            }

            int remaining = currentWarns - 1;
            saveWarnsToDb(targetUUID, remaining);

            Bukkit.getScheduler().runTask(loader.getPlugin(), () -> {
                String successMsg = loader.getConfigManager().getMessages().getString("punishments.unwarn-success", "<green>Вы сняли предупреждение с <white>%player%<green>. Осталось варнов: <white>%warns%");
                ColorUtils.send(sender, successMsg
                        .replace("%player%", ColorUtils.escapeTags(targetName))
                        .replace("%warns%", String.valueOf(remaining)));
                loader.getLoggerMT().logPunish(sender.getName(), targetName, "UNWARN", "Снятие предупреждения");
            });
        }));
    }

    private int getWarnsFromDb(UUID uuid) {
        try (Connection conn = loader.getDatabaseManager().getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT warn_count FROM chatmt_warns WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("warn_count");
                }
            }
        } catch (SQLException e) {
            loader.getLoggerMT().error("Ошибка при чтении варнов из БД: " + e.getMessage());
        }
        return 0;
    }

    private void saveWarnsToDb(UUID uuid, int count) {
        if (count <= 0) {
            warnedPlayers.remove(uuid);
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("DELETE FROM chatmt_warns WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при удалении варна из БД: " + e.getMessage());
            }
        } else {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                warnedPlayers.put(uuid, count);
            }
            try (Connection conn = loader.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("REPLACE INTO chatmt_warns (uuid, warn_count) VALUES (?, ?)")) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, count);
                ps.executeUpdate();
            } catch (SQLException e) {
                loader.getLoggerMT().error("Ошибка при обновлении варна в БД: " + e.getMessage());
            }
        }
    }

    public int getWarns(UUID uuid) {
        return warnedPlayers.getOrDefault(uuid, 0);
    }

    // =====================================
    // 4. УТИЛИТЫ И ЗАГРУЗКА
    // =====================================

    private void sendConverted(CommandSender sender, String text) {
        ColorUtils.send(sender, text);
    }

    /**
     * Подгрузка наказаний из БД.
     * Вызывать строго асинхронно, например в AsyncPlayerPreLoginEvent!
     */
    public void loadPlayerPunishments(UUID uuid) {
        String muteSql = "SELECT expires FROM chatmt_mutes WHERE uuid = ?";
        String banSql = "SELECT expires FROM chatmt_bans WHERE uuid = ?";
        String warnSql = "SELECT warn_count FROM chatmt_warns WHERE uuid = ?";

        try (Connection conn = loader.getDatabaseManager().getConnection()) {

            try (PreparedStatement ps = conn.prepareStatement(muteSql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long expires = rs.getLong("expires");
                        if (expires == -1 || expires > System.currentTimeMillis()) {
                            mutedPlayers.put(uuid, expires);
                        } else {
                            unmutePlayer(uuid);
                        }
                    }
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(banSql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long expires = rs.getLong("expires");
                        if (expires == -1 || expires > System.currentTimeMillis()) {
                            bannedPlayers.put(uuid, expires);
                        } else {
                            unbanPlayer(uuid);
                        }
                    }
                }
            }

            try (PreparedStatement ps = conn.prepareStatement(warnSql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        warnedPlayers.put(uuid, rs.getInt("warn_count"));
                    }
                }
            }
        } catch (SQLException e) {
            loader.getLoggerMT().error("Не удалось загрузить наказания для " + uuid.toString());
        }
    }

    /**
     * Очистка кэша наказаний при выходе или отклоненном входе игрока
     */
    public void unloadPlayer(UUID uuid) {
        mutedPlayers.remove(uuid);
        warnedPlayers.remove(uuid);
        bannedPlayers.remove(uuid);
    }

    public String getMuteRemainingTime(UUID uuid) {
        if (!mutedPlayers.containsKey(uuid)) return "";
        return formatTime(mutedPlayers.get(uuid));
    }

    public String getBanRemainingTime(UUID uuid) {
        if (!bannedPlayers.containsKey(uuid)) return "";
        return formatTime(bannedPlayers.get(uuid));
    }

    private String formatTime(long expireTime) {
        if (expireTime == -1) {
            return loader.getConfigManager().getMessages().getString("time.permanent", "Навсегда");
        }

        long remainingMillis = expireTime - System.currentTimeMillis();
        if (remainingMillis <= 0) {
            return loader.getConfigManager().getMessages().getString("time.expired", "Истекло");
        }

        long seconds = (remainingMillis / 1000) % 60;
        long minutes = (remainingMillis / (1000 * 60)) % 60;
        long hours = (remainingMillis / (1000 * 60 * 60)) % 24;
        long days = (remainingMillis / (1000 * 60 * 60 * 24));

        if (days > 0) {
            String formatDays = loader.getConfigManager().getMessages().getString("time.format-days", "%d дн. %02d ч. %02d мин.");
            return String.format(formatDays, days, hours, minutes);
        }

        String formatHours = loader.getConfigManager().getMessages().getString("time.format-hours", "%02d ч. %02d мин. %02d сек.");
        return String.format(formatHours, hours, minutes, seconds);
    }
}