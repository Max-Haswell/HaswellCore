# HaswellCore — русская вики (hub)

Единая точка входа для владельцу сервера на ядре HaswellCore (1.7.10, Forge + CraftBukkit).
Документ-навигация: каждый раздел даёт короткий practical-ответ и ссылается на подробный
док. Ядро — форк Crucible/Thermos; всё, что отличается от «голого» Spigot/Cauldron, описано
в [roadmap](roadmap.md) и [improvements](improvements.md).

## 1. Установка и первый запуск

1. Возьмите серверный jar из [релизов](https://github.com/Max-Haswell/Crucible-Haswell/releases)
   (`HaswellCore-1.7.10-vN.jar`). Для Java 9+ добавьте флаги из `java9args.txt` в релиза.
2. В каталоге сервера создайте `eula.txt` со строкой `eula=true`.
3. Запуск: `java -jar HaswellCore-1.7.10-vN.jar nogui` (или через обёртку — см. раздел 5).
4. Офлайн-библиотеки: если сервер не имеет доступа к репозиториям, распакуйте
   `HaswellCore-libraries.zip` рядом с jar — библиотеки подхватятся без скачивания.
   Подробности: [offline-libraries.ru.md](offline-libraries.ru.md).
5. Первый запуск генерирует `server.properties`, `spigot.yml`, `HaswellCore.yml`, каталоги
   `world*`, `logs/`, `crash-reports/`, `plugins/`.

## 2. Конфиги

- **`HaswellCore.yml`** — настройки HaswellCore (watchdog-дампы, affinity, GTNH-совместимость)
  и перенесённые живые параметры Spigot/Bukkit/Cauldron. Новый ключ имеет приоритет, старые файлы
  остаются fallback. Полный перечень и обзор: [config-reference.md](config-reference.md),
  [config-files.md](config-files.md).
- **`spigot.yml`** — legacy-источник и fallback для Spigot-настроек; после миграции смотрите
  одноимённые разделы `spigot.*` в `HaswellCore.yml`.
- **`server.properties`**, **`bukkit.yml`** — настройки мира/порта и legacy-fallback Bukkit;
  алиасы в `bukkit.yml` по-прежнему мигрируют отдельно в `commands.yml`.

Полный разбор полей: [config-files.md](config-files.md).

## 3. Консоль и локализация

Консоль сервера локализается в русский (log4j2-строки и баннеры). Флаг языка:
`-Dhaswellcore.language=ru`. Если какой-то мод/плагин спамит безобидными ERROR в консоль —
см. механизм подавления шума и как добавлять свои сообщения: [localization.md](localization.md).

## 4. Производительность

Базовые рычаги: `view-distance`, `spawn-limit`, тайминги (`/timings`), affinity-locking
(осторожно, в основном Unix). Замеры и рекомендации: [performance.md](performance.md).

## 5. GravitLauncher / ServerWrapper

Запуск под GravitLauncher ServerWrapper, офлайн-режим, обёртка и её особенности:
[gravitlauncher.ru.md](gravitlauncher.ru.md).

## 6. GTNH-стек (UniMixins / GTNHLib / Hodgepodge)

Правила установки mixin-стека, разбор каждого сообщения консоли и чеклист проверки лога:
[mixins-gtnh.ru.md](mixins-gtnh.ru.md). Таблица проверенных модов и их статусы:
[compatibility.md](compatibility.md).

## 7. Диагностика: логи и краш-репорты

- **`logs/latest.log`** — основной лог запуска/работы; ротируется (`latest-1.log`, …) при
  перезапуске. Начинайте разбор ошибки именно с него.
- **`crash-reports/crash-*.txt`** — отчёт при жёстком падении. Содержит секции HaswellCore:
  версия ядра, список плагинов с версиями, список FML-модов с версиями, **JVM**
  (java.version/vendor, имя VM, max/total/free память) и аргументы запуска JVM; значения
  аргументов с именами вроде `password`, `token` и `secret` редактируются эвристически.
  Это не гарантия полной очистки: перед отправкой отчёта проверьте его вручную. Виновник на
  модовом сервере почти всегда мод — смотрите секцию «Forge Mods» и ссылку на issue tracker.
- **Ротация `crash-reports/`**: на старте сервера хранится не более последних
  `cauldron_logging_maxCrashReports` (default 200; `0` - выключено) файлов `crash-*.txt`,
  самые старые удаляются (защита от забивания диска сервером в цикле крашей).
  Дампы `watchdog-*.txt` не удаляются.
- **`crash-reports/watchdog-threads-*.txt`** — полный дамп всех потоков при зависании тика
  (с v80). Появляется, только если сервер реально завис (тик не advancing за `timeout-time`).
  Прикладывайте его к баг-репорту.
- Вотчдог при зависании также пишет инфо о мирах/чанках/потоки в консоль и `latest.log`;
  опционально (конфиг) — дампы чанков/кучи в `crash-reports/`.

## 8. Бэкапы

Минимальный набор для полного бэкапа сервера (остановите сервер или используйте
`/save-off` + `/save-all` + `/save-on`, чтобы не словить partial-write):

- каталоги миров: `world/`, `world_nether/`, `world_the_end/` (и любые кастомные миры);
- `world*/playerdata/` (INVENTORY/ENDERCHEST игроков) и `world*/data/`;
- `world/level.dat`, `world/session.lock` не нужен для бэкапа;
- `plugins/` и их конфиги/БД, если есть;
- `crash-reports/` — только если разбираетесь с текущей проблемой.

Периодичность и автоматизацию задавайте внешним скриптом/планером; ядро бэкапы не делает.

## 9. Troubleshooting-чеклист

- **Сервер не стартует:** хвост `logs/latest.log`; самый свежий `crash-reports/crash-*.txt`
  (секции Forge Mods / JVM); таблица [compatibility.md](compatibility.md); правила GTNH-стека
  [mixins-gtnh.ru.md](mixins-gtnh.ru.md).
- **Сервер завис (тихий тик):** ищите `crash-reports/watchdog-threads-*.txt` и дамп в
  `latest.log`; проверьте моды, которые держат тик (см. compatibility/stability).
- **Шумный консоль/ложные ERROR:** [localization.md](localization.md) (подавление шума).
- **Java 9+ падает на загрузке классов:** флаги из `java9args.txt`; про StackMapTables/Mixin —
  [asm-frame-safety.ru.md](asm-frame-safety.ru.md).

## 10. Прочие документы

- [roadmap.md](roadmap.md) — план и статусы блоков (A–G).
- [improvements.md](improvements.md) — что уже улучшено поверх базы.
- [ultraminecore.ru.md](ultraminecore.ru.md) — портированные фиксы UltramineCore.
- [upstream-crucible-prs.ru.md](upstream-crucible-prs.ru.md) — upstream-PR Crucible.
- [HANDOFF-upstream-issues.md](HANDOFF-upstream-issues.md), [HANDOFF-eventhelper.md](HANDOFF-eventhelper.md) — черновики фиксов для апстрима.