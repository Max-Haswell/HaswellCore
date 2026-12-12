![release](https://img.shields.io/github/v/release/Max-Haswell/Crucible-Haswell?label=release&style=flat-square)
![build](https://img.shields.io/github/actions/workflow/status/Max-Haswell/Crucible-Haswell/branch-build.yml?label=build&style=flat-square)
![HaswellCore](logo.png)

### Что такое HaswellCore?

**HaswellCore** — форк [Crucible](https://github.com/CrucibleMC/Crucible): серверная реализация
CraftBukkit и Forge для Minecraft 1.7.10, умеющая загружать моды Forge и плагины Bukkit
одновременно. Сам Crucible вырос из [Thermos](https://github.com/CyberdyneCC/Thermos), и мы
продолжаем эту линию: закрываем пробелы, оставшиеся после Crucible и Thermos, и расширяем
поддержку для тех, кто всё ещё использует 1.7.10 — поддержка давно сломанных модов и плагинов,
исправление серьёзных ошибок по мере их появления.

## Скачать последнюю сборку

Откройте [последний релиз HaswellCore (Latest)](https://github.com/Max-Haswell/HaswellCore/releases/latest).
В разделе **Assets** скачайте серверный `HaswellCore-1.7.10-vN.jar` и `HaswellCore-libraries.zip`
из того же релиза; распакуйте архив рядом с jar перед запуском. Ядро не скачивает и не
восстанавливает библиотеки автоматически.

При запуске сервер асинхронно проверяет страницу [GitHub Releases](https://github.com/Max-Haswell/HaswellCore/releases)
на наличие более новой стабильной версии HaswellCore и сообщает о ней в консоли; файлы не
скачиваются автоматически. Проверка включена по умолчанию и отключается ключом
`haswell.updates.enabled: false` в `HaswellCore.yml`.

**Важно:** общий архив библиотек содержит AuthLib, пропатченный для GravitLauncher. Запуск
распакованного архива без GravitLauncher / ServerWrapper не поддерживается и сейчас завершается
`NoClassDefFoundError: pro/gravit/utils/helper/LogHelper`. Это ограничение касается стандартного
архива во всех релизах.

Преимущества над Crucible:
+ Готовая работа с **GravitLauncher**: ядро само подключается к websocket-сервису лаунчера и
  проходит проверку сессии (LoaderFix вшит в ядро, отдельный мод не нужен), а проверки
  целостности библиотек сами понимают, что сервер запущен под ServerWrapper. Ядро настроено по
  умолчанию под **v5.4.5**, но ничто не мешает использовать и другую версию
  ([документация, RU](docs/gravitlauncher.ru.md))
+ Самовосстанавливающиеся записи MD5 библиотек: патчи лаунчера переживают перезапуски, лог чистый
+ Баннер версии ядра первой строкой лога — по присланному логу всегда видно, какая сборка дала ошибку
+ Тихий вход игрока: трассировка моста и полный список клиентских модов выключены по умолчанию
+ Каждый релиз содержит **обязательный архив библиотек** (`HaswellCore-libraries.zip`): распакуйте его
  рядом с серверным jar. При недостающих или повреждённых библиотеках запуск завершится с инструкцией,
  а сетевого скачивания из Maven не будет ([руководство, RU](docs/offline-libraries.ru.md))
+ Русский вывод консоли и комментарии конфигов, включаются флагом `-Dhaswellcore.language=ru`
  ([документация, RU](docs/localization.md))
+ HC-01…HC-10: fake-players по мирам, синтетические события с отдельной секцией Timings,
  API protection-зондов WorldGuard, диагностика событий, API мод-плагинов
+ Каждая правка — отдельный коммит, CI и релиз; ревью внешних агентов разбирается публично

Возможности (наследие Crucible/Thermos):
+ Работающие и стабильные сборки под все системы
+ Улучшения производительности
+ Обновлённые библиотеки для поддержки новых плагинов
* Реализован TimingsV2
* Поддержка Java 8–21 (с встроенной версией [lwjgl3ify](https://github.com/GTNewHorizons/lwjgl3ify))
+ Встроенная иконка по умолчанию `server-icon.png`; файл, положенный рядом с jar, всегда
  приоритетнее её
+ Бэкпортированные API Bukkit (часть API требует сопутствующий мод
  [NecroTempus](https://github.com/CrucibleMC/NecroTempus))
+ Все изменения — в журнале [релизов](https://github.com/Max-Haswell/Crucible-Haswell/releases)

## Проверенная совместимость

Что проверено на совместимость и стабильность с ядром HaswellCore. Список дополняется по
мере проверки работы модов и плагинов на ядре (полная таблица и описание статусов -
в [docs/compatibility.md](docs/compatibility.md)).

| Мод / плагин | Версия | Совместимость | Стабильность |
|---|---|---|---|
| [UniMixins](https://github.com/LegacyModdingMC/UniMixins) (`+unimixins-all`) | 0.3.2 | ✅ | ✅ |
| [GTNHLib](https://github.com/GTNewHorizons/GTNHLib) | 0.12.15 | ✅ | ✅ |
| [Hodgepodge](https://github.com/GTNewHorizons/Hodgepodge) | 2.8.20-GTNH | ✅ | ✅ |
| [NotEnoughItems (NEI)](https://github.com/GTNewHorizons/NotEnoughItems) | 2.9.27-GTNH | ✅ | ✅ |
| [CodeChickenCore](https://github.com/GTNewHorizons/CodeChickenCore) | 1.5.2-GTNH | ✅ | ✅ |
| [Waila](https://github.com/GTNewHorizons/waila) | 1.20.4-GTNH | ✅ | ✅ |
| [CraftTweaker](https://github.com/GTNewHorizons/CraftTweaker) | 3.5.0-GTNH | ✅ | ✅ |
| [Immersive Engineering](https://github.com/Max-Haswell/Immersive-Engineering) | 0.7.53 | ✅ | ✅ |
| [Industrial Craft 2](https://github.com/IndustrialCraftMC/IndustrialCraft2) | 2.2.882-experimental | ✅ | ✅ |
| [NuclearCraft](https://github.com/Max-Haswell/Nuclear-Craft/releases/tag/v1.9.13) | 1.9.13 | ✅ | ✅ |
| [Railcraft](https://github.com/GTNewHorizons/Railcraft) | 9.18.2-GTNH | ✅ | ✅ |
| [UniDict](https://github.com/WanionCane/UniDict) | 2.9.48 | ✅ | ✅ |
| [WanionLib](https://github.com/GTNewHorizons/WanionLib) | 1.11.0-GTNH | ✅ | ✅ |


## Требования к сборке
* JDK Java 8
* `JAVA_HOME`, определённый в системе

## Настройка рабочего окружения
* Получение проекта
  * Можно через IDE, либо из консоли:
    `git clone https://github.com/Max-Haswell/Crucible-Haswell.git`
* Создание workspace: `./gradlew setupHaswellCore`
* После правок базовых исходников — пересоздание патчей: `./gradlew genPatches`
* Сборка дистрибутивов: `./gradlew buildPackages`
  * Готовые пакеты и `libraries.zip` появятся в `build/distributions` (`HaswellCore-libraries.zip` в релизах)
* Обновление исходников
  * `git pull origin <ветка>`
  * Пересоздание workspace: `./gradlew clean setupHaswellCore`

## Документация

Точка входа для владельцу сервера — [docs/ru-wiki.md](docs/ru-wiki.md): установка, первый
запуск, конфиги, локализация, производительность, GravitLauncher, диагностики, бэкапы и
troubleshooting-чеклист. Подробные доки:

+ [GravitLauncher / ServerWrapper, офлайн-режим](docs/gravitlauncher.ru.md)
+ [Справочник HaswellCore.yml (ключи, типы, значения по умолчанию, EN/RU)](docs/config-reference.md)
+ [Обзор конфиг-файлов](docs/config-files.md)
+ [Локализация консоли и подавление шума](docs/localization.md)
+ [Производительность](docs/performance.md)
+ [GTNH-стек: UniMixins / GTNHLib / Hodgepodge](docs/mixins-gtnh.ru.md)
+ [Проверенная совместимость модов и плагинов](docs/compatibility.md)
+ [Офлайн-библиотеки](docs/offline-libraries.ru.md)
+ [ASM / StackMapTables / Mixin на Java 9+](docs/asm-frame-safety.ru.md)
+ [Roadmap и статусы](docs/roadmap.md) · [Улучшения поверх базы](docs/improvements.md)
+ [Портированные фиксы UltramineCore](docs/ultraminecore.ru.md) · [Upstream-PR Crucible](docs/upstream-crucible-prs.ru.md)
+ [Ревью форка EquilCraft/Crucible и переносимых улучшений](docs/equilcraft-crucible-review.ru.md)
+ [Ревью форка EarthQuestMc/Crucible и восстановления `/version <plugin>`](docs/earthquestmc-crucible-review.ru.md)
+ [Ревью форка KAMKEEL/Crucible и сборки офлайн-библиотек](docs/kamkeel-crucible-review.ru.md)
+ [Ревью форка RealSilverMoon/Crucible: world-save, команды и cache LRU](docs/realsilvermoon-crucible-review.ru.md)
+ [Ревью форка Huaxidesu/Crucible и fastutil для GTNH 2.9.0](docs/huaxidesu-crucible-review.ru.md)
+ [Сводка аудита 24 репозиториев Crucible](docs/crucible-forks-review-2026-12.ru.md)
+ [Ревью форка juanmuscaria/Crucible: Anti-Xray и NBT в ItemStack](docs/juanmuscaria-crucible-review.ru.md)
+ [Ревью EatCroissant/Crucible: Gradle retries уже реализованы](docs/eatcroissant-crucible-review.ru.md)
+ [Ревью MikaM06/NeutrionMC: порт 1.8.9 и FFPatcher](docs/mikam06-neutrionmc-review.ru.md)
+ [Ревью GribanovIvan/Crucible: Gradle retries, Java 25 исключена](docs/gribanovivan-crucible-review.ru.md)
+ [Ревью Dreamfinity/Crucible: повтор ветки old-dev](docs/dreamfinity-crucible-review.ru.md)
+ [Ревью brunoxkk0/Crucible: нет уникальных изменений](docs/brunoxkk0-crucible-review.ru.md)
+ [Ревью MrYulik/Crucible: нет уникальных изменений](docs/mryulik-crucible-review.ru.md)
+ [Ревью Crucible-RIME: RFB/JUL уже в HaswellCore](docs/qianmo0721-crucible-rime-review.ru.md)
+ [Ревью Scrik/Crucible: нет уникальных изменений](docs/scrik-crucible-review.ru.md)
+ [Ревью paulzzh/Crucible: условная совместимость с Java 24](docs/paulzzh-crucible-review.ru.md)
+ [Ревью tooluanton/Crucible: отключение ванильных команд](docs/tooluanton-crucible-review.ru.md)
+ [Ревью RubilaxXxx/Crucible: повтор ветки old-dev](docs/rubilaxxxx-crucible-review.ru.md)
+ [Ревью WhitemountMC/Crucible: нет уникальных изменений](docs/whitemountmc-crucible-review.ru.md)
+ [Ревью DeathRealms/Crucible: anvil hook и dispenser](docs/deathrealms-crucible-review.ru.md)
+ [Ревью Aaur1s/Crucible: нет уникальных коммитов](docs/aaur1s-crucible-review.ru.md)
+ [Ревью Nukepowered/Crucible: null-check MFR уже есть локально](docs/nukepowered-crucible-review.ru.md)
+ [Ревью BloodstormCore: крупная проектная переработка](docs/bloodstormteam-bloodstormcore-review.ru.md)
+ [Ревью AlexCatze/Crucible: `/restart` уже блокируется конфигом](docs/alexcatze-crucible-review.ru.md)
+ [Ревью DarkishXiaoA/Crucible: рискованная генерация чанков](docs/darkishxiaoa-crucible-review.ru.md)
+ [Ревью GedeonGrays/Crucible: обновление SnakeYAML](docs/gedeongrays-crucible-review.ru.md)
+ [Ревью Brokkonaut/Crucible: FIFO scheduler уже реализован](docs/brokkonaut-crucible-review.ru.md)
+ [Ревью imzixel/Crucible: только GitHub Actions](docs/imzixel-crucible-review.ru.md)
+ [Ревью xstmass/Crucible: старые изменения и дубликаты](docs/xstmass-crucible-review.ru.md)
+ [Ревью Fox2Code/Crucible: старые dev-изменения и дубликаты](docs/fox2code-crucible-review.ru.md)
+ [Ревью Ghostlyr/Crucible: обработка книг уже есть локально](docs/ghostlyr-crucible-review.ru.md)

## Полезные ссылки
+ [Документация HaswellCore](docs/gravitlauncher.ru.md) — запуск под GravitLauncher, офлайн-библиотеки,
  локализация консоли и политики ядра
+ [Моды на mixin (GTNH-стек)](docs/mixins-gtnh.ru.md) — правила установки UniMixins, GTNHLib,
  Hodgepodge и что смотреть в логе
+ [Проверенная совместимость](docs/compatibility.md) — список модов и плагинов, протестированных
  на ядре (совместимость и стабильность)
+ [Список изменений](https://github.com/Max-Haswell/Crucible-Haswell/releases) — changelog каждой сборки
+ [Сообщить об ошибке](https://github.com/Max-Haswell/Crucible-Haswell/issues) — баги и запросы фич

## Авторы и участники
* **Max-Haswell** — автор и владелец проекта.
* **Связь с Max-Haswell:** [max_haswell@vk.com](mailto:max_haswell@vk.com),
  [max_haswell@mail.ru](mailto:max_haswell@mail.ru), [m.haswell@yandex.ru](mailto:m.haswell@yandex.ru).
* **arena-agent** — агент Arena.ai, реализующий изменения HaswellCore под наблюдением автора.

## Благодарности
* [Crucible](https://github.com/CrucibleMC/Crucible) — проект, форк которого мы развиваем:
  спасибо авторам Crucible за базу, с которой буквально всё началось (Crucible, в свою очередь,
  — форк Thermos)
* [Thermos](https://github.com/CyberdyneCC/Thermos) — исходный проект
* [Spigot](https://hub.spigotmc.org/stash/projects/SPIGOT/repos/spigot/browse) — несколько улучшений над Bukkit
* [Paper](https://github.com/PaperMC/Paper) — несколько улучшений над Spigot
* [lwjgl3ify](https://github.com/GTNewHorizons/lwjgl3ify) — поддержка Java 9+

### JetBrains
[<img src="https://resources.jetbrains.com/storage/products/company/brand/logos/jb_beam.png" alt="Логотип JetBrains" width="100">](https://www.jetbrains.com)

За поддержку разработки HaswellCore предоставленным
[Open Source License](https://jb.gg/OpenSourceSupport).
