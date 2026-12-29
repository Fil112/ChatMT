# Как внести вклад в ChatMT (Contributing)

Спасибо, что хотите помочь в развитии **ChatMT**!

## 🔧 Сборка проекта

Требования: **JDK 8+** и **Maven 3.6+**.

```bash
git clone https://github.com/Fil112/ChatMT.git
cd ChatMT
mvn clean package -DskipTests
```

Готовый JAR появится в `target/ChatMT-<version>.jar`.

## 🌿 Ветки и Pull Request

1. Создавайте ветку от `main`:
   - `feat/<название>` — новая функция
   - `fix/<название>` — исправление бага
   - `docs/<название>` — документация / README
   - `i18n/<язык>` — перевод локалей
2. Делайте небольшие, понятные коммиты.
3. Перед открытием PR убедитесь, что `mvn clean package -DskipTests` проходит без ошибок.
4. Заполните шаблон Pull Request.

## 📐 Правила кода

- Совместимость с **Java 8** и **Spigot API 1.16.5+**.
- Используйте `ColorUtils.send(...)` / `ColorUtils.broadcast(...)` для сообщений с MiniMessage (click/hover события).
- Всегда экранируйте пользовательский ввод через `ColorUtils.escapeTags(...)` перед подстановкой в MiniMessage.
- Не выполняйте запросы к БД, HTTP и `Bukkit.getOfflinePlayer(name)` в главном потоке сервера.
- При добавлении новых ключей локализации обновляйте одновременно `src/main/resources/language/ru.yml` и `en.yml`.
