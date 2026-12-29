<div align="center">

# 💬 ChatMT

**Модульное ядро чата, модерации, чат-игр, кросс-сервера и ИИ для серверов Minecraft**

*Разработано **MT Studio** • Поддержка Spigot / Paper / Purpur 1.16.5+*

[![Version](https://img.shields.io/badge/version-2.2.1-ff7e5f?style=for-the-badge)](https://github.com/Fil112/ChatMT/releases)
[![Java](https://img.shields.io/badge/Java-8%2B-007396?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net/)
[![API](https://img.shields.io/badge/Spigot%20API-1.16.5%2B-f5af19?style=for-the-badge)](https://www.spigotmc.org/)
[![MiniMessage](https://img.shields.io/badge/Adventure-MiniMessage-4facfe?style=for-the-badge)](https://docs.advntr.dev/minimessage/)
[![License](https://img.shields.io/badge/License-MT%20License-38ef7d?style=for-the-badge)](LICENSE.md)

[Особенности](#-возможности) •
[Установка](#-установка) •
[Команды и права](#-команды-и-права) •
[Конфигурация](#-конфигурация) •
[RoadMap](RoadMap.md)

</div>

---

## ✨ Возможности

| Модуль | Что умеет |
| :--- | :--- |
| 🎨 **MiniMessage & HEX** | Полноценные Adventure-компоненты (`BukkitAudiences`): RGB-градиенты, кликабельные ники, hover-подсказки и интерактивные ссылки с защитой от тег-инъекций. |
| 🌍 **Каналы и радиусы** | Локальный/глобальный чат (`!`), тематические ветки (`#торговля`, `#помощь`, `#staff`) с правами, алиасами и радиусом видимости. |
| 🛡️ **Умные фильтры** | Анти-спам, анти-капс (`lower` / `block`), анти-реклама с вайтлистом доменов и анти-мат с деобфускацией кириллицы/латиницы, гомоглифов и спецсимволов. |
| ⚖️ **Система наказаний** | `/ban`, `/unban`, `/mute`, `/unmute`, `/kick`, `/warn`, `/unwarn` с поддержкой времени (`30s`, `15m`, `1h`, `7d`, `2w`, `perm`), авто-мутом по лимиту варнов и асинхронным хранением в **SQLite / MySQL**. |
| 🖱️ **Hover-модерация** | Кликабельные кнопки `[М]` `[В]` `[К]` перед сообщениями игроков для персонала (`chatmt.admin.hover`). |
| ✉️ **ЛС и Игнор** | `/msg`, `/reply` с проверкой мута и кросс-серверной поддержкой, личный чёрный список `/ignore` (хранится в БД). |
| 🕵️ **Шпионаж** | Social Spy (ЛС) и Command Spy (команды) с автоматическим скрытием паролей от плагинов авторизации (`/login`, `/l`, `/register`, `/reg`). |
| 🔔 **Упоминания и AFK** | Подсветка `@Ник` с настраиваемым цветом, звуком (`sound`, `volume`, `pitch`) и авто-уведомлением об AFK. |
| 🎮 **Чат-игры** | Автоматические ивенты (математика и анаграммы) с наградами через консоль и защитой от двойной победы. |
| 🌐 **Кросс-сервер (BMT)** | Синхронизация глобального чата, `#staff` и личных сообщений через **BungeeCord / Velocity**. |
| 🤖 **Универсальный ИИ** | Поддержка **Google Gemini**, **OpenAI-compatible** (DeepSeek, Grok, OpenAI, OpenRouter), **Anthropic Claude** и локальных моделей (**Ollama / LM Studio**) без интернета. |
| ☠️ **Сообщения о смерти** | Кастомные MiniMessage-оповещения для PvP, мобов (включая снаряды) и окружения. |
| 📢 **Авто-объявления** | Периодическая рассылка интерактивных сообщений со ссылками и кликабельными командами + ручной `/broadcast`. |
| 📝 **Асинхронные логи** | Потокобезопасная запись в `logs/chat.log`, `private_messages.log`, `punishments.log`, `errors.log`, `system.log`. |

---

## 🚀 Установка

1. Скачайте последний `ChatMT-2.x.x.jar` (или соберите из исходников — см. ниже).
2. Поместите файл в папку `plugins/` вашего сервера (поддерживается Spigot / Paper / Purpur **1.16.5+**).
3. *(Опционально)* Установите **PlaceholderAPI** для плейсхолдеров (префиксы LuckPerms и т. д.).
4. Перезапустите сервер — плагин автоматически создаст `config.yml`, `language/ru.yml`, `language/en.yml` и базу `database.db`.
5. При необходимости настройте ИИ, БД и сеть в `plugins/ChatMT/config.yml`, затем выполните `/mt reload`.

<details>
<summary><b>🔨 Сборка из исходников</b></summary>

Требуется **JDK 8+** и **Maven 3.6+**:

```bash
git clone https://github.com/Fil112/ChatMT.git
cd ChatMT
mvn clean package -DskipTests
```

Собранный плагин появится в `target/ChatMT-2.2.1.jar`.

</details>

---

## 📜 Команды и права

### Основные команды

| Команда | Алиасы | Описание | Право |
| :--- | :--- | :--- | :--- |
| `/mt reload` | `chatmt`, `cmt` | Перезагрузка конфига, локалей, объявлений, игр, каналов и сети | `chatmt.admin` |
| `/mt spy <social/command>` | — | Переключить шпионаж за ЛС или командами | `chatmt.spy` |
| `/msg <игрок> <текст>` | `m`, `tell`, `whisper`, `w` | Личное сообщение (работает и через Bungee/Velocity) | *всем* |
| `/reply <текст>` | `r`, `respond` | Ответить на последнее ЛС | *всем* |
| `/ignore <игрок>` | — | Добавить/убрать игрока из личного игнора | *всем* |
| `/broadcast <текст>` | `bc`, `announce` | Объявление на весь сервер | `chatmt.admin.broadcast` |

### Модерация и наказания

| Команда | Использование | Описание | Право |
| :--- | :--- | :--- | :--- |
| `/kick` | `/kick <игрок> [причина]` | Кикнуть игрока с сервера | `chatmt.punish.kick` |
| `/ban` | `/ban <игрок> [время] [причина]` | Бан (временный или `perm`) | `chatmt.punish.ban` |
| `/unban` | `/unban <игрок>` | Снять блокировку (включая оффлайн) | `chatmt.punish.unban` |
| `/mute` | `/mute <игрок> [время] [причина]` | Мут (временный или `perm`) | `chatmt.punish.mute` |
| `/unmute` | `/unmute <игрок>` | Снять мут (включая оффлайн) | `chatmt.punish.unmute` |
| `/warn` | `/warn <игрок> [причина]` | Выдать предупреждение (при лимите — авто-мут) | `chatmt.punish.warn` |
| `/unwarn` | `/unwarn <игрок>` | Снять одно предупреждение | `chatmt.punish.unwarn` |

> **Формат времени:** `30s`, `15m`, `1h`, `7d`, `2w`, `perm` (или `-1`). Если время не указано — выдаётся перманентное наказание.

### Дополнительные права и обходы

- `chatmt.admin.hover` — отображение кнопок быстрой модерации `[М] [В] [К]`
- `chatmt.channel.staff` — доступ к каналу персонала (`#staff`)
- `chatmt.bypass.spam` — обход анти-спама
- `chatmt.bypass.caps` — обход анти-капса
- `chatmt.bypass.ads` — обход анти-рекламы
- `chatmt.bypass.swear` — обход анти-мата

---

## ⚙️ Конфигурация

После первого запуска в `plugins/ChatMT/` создаются:

- `config.yml` — язык, форматы чата, каналы, фильтры, ИИ-провайдеры, авто-объявления, чат-игры, лимиты варнов, Bungee/Velocity и MySQL/SQLite.
- `language/ru.yml` и `language/en.yml` — все сообщения плагина в формате MiniMessage.
- `logs/` — раздельные файлы логов чата, ЛС, наказаний и ошибок.

<details>
<summary><b>🤖 Примеры настройки ИИ-провайдеров</b></summary>

```yaml
ai:
  enabled: true
  trigger: "Бот,"
  provider: "gemini" # gemini | openai-compatible | local | claude
  system-prompt: "Ты дружелюбный ассистент на сервере Minecraft. Отвечай кратко."
  temperature: 0.7
  max-tokens: 250
```

- **Ollama (локально без интернета):** `provider: "local"`, `endpoint: "http://localhost:11434/v1/chat/completions"`, `api-key: ""`
- **LM Studio:** `provider: "local"`, `endpoint: "http://localhost:1234/v1/chat/completions"`, `api-key: ""`
- **DeepSeek / OpenAI / Grok:** `provider: "openai-compatible"` + нужный `endpoint`, `model` и `api-key`
- **Google Gemini:** `provider: "gemini"` + `ai.gemini.api-key` и `ai.gemini.model`
- **Anthropic Claude:** `provider: "claude"` + `ai.claude.api-key` и `ai.claude.model`

</details>

---

## 🗺️ Дорожная карта

Актуальный статус версий и планы на **v2.3.0** (10 новых языков, i18n-fallback, Crowdin, CommandMT Core, викторина, топ игр, приватные каналы) — в файле **[RoadMap.md](RoadMap.md)**.

---

## 🧩 Экосистема MT Studio

**ChatMT** входит в экосистему плагинов **MT Studio**:
- **AuthMT** — авторизация и безопасность
- **VaultMT** — экономика и транзакции
- **PackMT** — ресурспаки и визуал

---

## 📄 Лицензия

Распространяется по условиям [MT Software License Agreement](LICENSE.md).

<div align="center">
  <sub>Сделано с ❤️ командой <b>MT Studio</b></sub>
</div>
