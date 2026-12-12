# Сводка аудита 24 репозиториев Crucible для HaswellCore

**Дата:** 2 декабря 2026 года. Проверены 13 форков из предыдущей партии и ещё 11 репозиториев.
Сравнивались уникальные коммиты относительно `CrucibleMC/Crucible:staging` и их применимость к
текущему HaswellCore. Для новых 11 репозиториев проверены 42 ветки; базовый HEAD upstream на момент
аудита — `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Результаты по первым 13 форкам

| Форк | Что может пригодиться | Вывод |
|---|---|---|
| [EatCroissant/Crucible](eatcroissant-crucible-review.ru.md) | Коммит `9985c735` добавляет Gradle HTTP timeouts/retries. | Уже есть в `gradle.properties`. Ветка `old-dev` повторяет HEAD `juanmuscaria/Crucible:dev`; новых улучшений нет. |
| [MikaM06/NeutrionMC](mikam06-neutrionmc-review.ru.md) | `d825485` устраняет катастрофический regex backtracking в ForgeGradle FFPatcher на больших исходниках 1.8.9. | Сам порт — Minecraft 1.8.9, к HaswellCore 1.7.10 неприменим. Regex можно отдельно адаптировать только при воспроизводимой проблеме на целевых исходниках. |
| [GribanovIvan/Crucible](gribanovivan-crucible-review.ru.md) | Ветка Gradle timeouts повторяет сетевые настройки. | Уже реализовано. Ветки по Java 25 не анализировались и не затрагивались. |
| [Dreamfinity/Crucible](dreamfinity-crucible-review.ru.md) | `old-dev` содержит кандидаты Anti-Xray и NBT для YAML-сериализации. | Это тот же HEAD `4eab54a382d5`, что у `juanmuscaria:dev`; оба кандидата уже разобраны в отдельном обзоре. Нового diff нет. |
| [brunoxkk0/Crucible](brunoxkk0-crucible-review.ru.md) | — | Уникальных коммитов впереди upstream нет; полезных изменений не найдено. |
| [MrYulik/Crucible](mryulik-crucible-review.ru.md) | — | Уникальных коммитов впереди upstream нет; полезных изменений не найдено. |
| [QianMo0721/Crucible-RIME](qianmo0721-crucible-rime-review.ru.md) | RFB/JUL и plugin-class-transform API в коммитах `6e9ee306` / `6b8dfdd5`. | Всё это уже есть в HaswellCore; версии RFB, ASM и Gradle здесь новее. Переносить нечего. |
| [Scrik/Crucible](scrik-crucible-review.ru.md) | — | `staging` и `master` совпадают и не имеют уникальных коммитов впереди upstream. |
| [paulzzh/Crucible](paulzzh-crucible-review.ru.md) | Коммиты `a8156b52` и `3c59b23e` — подготовка к Java 24 и удаление установки `FMLSecurityManager`. | Условный кандидат только при отдельном решении поддерживать Java 24: это меняет JVM flags и security-модель. Сейчас не переносить. Java 25 не затрагивалась. |
| [tooluanton/Crucible](tooluanton-crucible-review.ru.md) | `35cf0d3e` меняет команды, поле `status` и join/leave сообщения. | Отключение ванильных команд, непостоянный статус и пустые переводы не дают общего улучшения; не переносить. |
| [RubilaxXxx/Crucible](rubilaxxxx-crucible-review.ru.md) | `old-dev` повторяет Anti-Xray / YAML-NBT кандидаты. | Тот же HEAD `juanmuscaria:dev`; отдельного нового diff нет. В актуальной ветке полезных уникальных изменений не найдено. |
| [WhitemountMC/Crucible](whitemountmc-crucible-review.ru.md) | — | Уникальных коммитов впереди upstream нет; полезных изменений не найдено. |
| [DeathRealms/Crucible](deathrealms-crucible-review.ru.md) | Возможная идея — Bukkit hook для изменения результата наковальни. | `PrepareAnvilEvent` и другие типы, на которые ссылается коммит, отсутствуют в его дереве исходников; это не готовый backport. NBT и `findChunks` уже реализованы. Powered dispenser — отдельное изменение механики; регистрация NameTag вместо Bat проектно-специфична. |

## Результаты по новым 11 репозиториям

| Форк | Что может пригодиться | Вывод |
|---|---|---|
| [Aaur1s/Crucible](aaur1s-crucible-review.ru.md) | — | Единственная ветка `staging` отстаёт на 154 коммита; уникальных изменений впереди upstream нет. |
| [Nukepowered/Crucible](nukepowered-crucible-review.ru.md) | Null-check для fake-world MFR grinder. | Точный guard уже есть в `EntityLiving.java.patch`; дубликат. |
| [BloodstormTeam/BloodstormCore](bloodstormteam-bloodstormcore-review.ru.md) | Новая карта чанков и benchmark framework. | Это крупная перепаковка/переработка проекта; узкого проверенного улучшения для переноса нет. |
| [AlexCatze/Crucible](alexcatze-crucible-review.ru.md) | Настройка отключения `/restart`. | Общий `haswell.commands.unregister` уже позволяет блокировать `restart` или `spigot:restart`; отдельный флаг только меняет интерфейс и default. |
| [DarkishXiaoA/Crucible](darkishxiaoa-crucible-review.ru.md) | Null-guard для отсутствующего чанка в `World.getBlock`. | Возможная защита требует воспроизводимого случая; возврат воздуха может скрыть ошибку провайдера. Глобальная очередь генерации рискованна, WorldCapture проектно-специфичен, FIFO scheduler уже есть. |
| [GedeonGrays/Crucible](gedeongrays-crucible-review.ru.md) | Dependabot меняет SnakeYAML 1.9 на 1.32. | Это условный кандидат на отдельную проверку зависимостей: HaswellCore пока использует 1.9. JUnit bump — только test-зависимость старого Maven-модуля. |
| [Brokkonaut/Crucible](brokkonaut-crucible-review.ru.md) | FIFO-порядок sync-задач одного тика. | Точный tie-breaker по `taskId` уже реализован в локальном `CraftScheduler`. |
| [imzixel/Crucible](imzixel-crucible-review.ru.md) | — | Четыре уникальных коммита меняют только GitHub Actions; серверного diff нет. |
| [xstmass/Crucible](xstmass-crucible-review.ru.md) | Исправление `chunkGCGracePeriod`; старые Anti-Xray/NBT идеи. | Guard `canTileEntityTick` уже есть локально. Anti-Xray и NBT/YAML повторяют ранее разобранные условные кандидаты; security- и compatibility-фиксы из старой `dev` уже реализованы. |
| [Fox2Code/Crucible](fox2code-crucible-review.ru.md) | Anti-Xray, NBT/YAML, исправления старой dev-ветки. | Повтор прежних кандидатов; CVE, multi-release JAR, `JndiLookup`, NBT merge и прочие точечные фиксы уже есть локально. Master меняет CI/README, dev содержит проектно-специфичные эксперименты. |
| [Ghostlyr/Crucible](ghostlyr-crucible-review.ru.md) | Обработка writable/signed book. | После двух коммитов условия исправлены, но та же логика и Bukkit book event уже присутствуют в HaswellCore. |

## Итог

**Готового нового общего патча для переноса из этих 11 репозиториев не найдено.** Выводы, которые
стоит сохранить для возможных отдельных задач:

1. Интеграция Anti-Xray остаётся ранее выявленным кандидатом: механизм HaswellCore существует, но
   вызовы в отправку чанков и обновление блоков нужно адаптировать и покрыть тестами. Старые форки
   повторяют эту же идею, а их diff нельзя брать целиком.
2. SnakeYAML 1.9 в HaswellCore не обновлён. Версионный bump из Dependabot-ветки GedeonGrays можно
   рассмотреть отдельно после проверки всех конфигураций и сериализации; 1.32 не следует переносить
   вслепую из старого Maven-модуля.
3. Null-guard DarkishXiaoA в `World.getBlock` можно проверить только при воспроизводимом случае
   `null`-чанка. Асинхронную/отложенную архитектуру генерации из того же форка не рекомендую.
4. Ранее отмеченные условные идеи — FFPatcher regex MikaM06, NBT в Bukkit YAML, Java 24 для
   paulzzh, полноценный anvil event и отдельная опциональная механика DeathRealms — остаются
   самостоятельными задачами, а не готовыми переносами. Java 25 намеренно исключена.

Существующие незакоммиченные изменения сохранены. В рамках этой части аудита функциональный код не
менялся; добавлены обзоры и сводная документация.
