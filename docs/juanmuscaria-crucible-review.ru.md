# Ревью форка juanmuscaria/Crucible

Аудит выполнен 12 декабря 2026 года. Проверены ветки форка
[juanmuscaria/Crucible](https://github.com/juanmuscaria/Crucible) и их уникальные коммиты относительно
`CrucibleMC/Crucible:staging`. В форке 11 веток; его default — `reflux`, последний коммит которой
датирован 17 февраля 2023 года. Сам репозиторий обновлялся позднее в других ветках.

## Сравнение веток

Числа в таблице — «впереди / позади» относительно upstream `staging` на момент аудита.

| Ветка форка | Впереди / позади | Вывод |
|---|---:|---|
| `staging` | 0 / 160 | Уникальных коммитов нет |
| `better-block-snapshotting` | 0 / 51 | Изменение вошло в upstream PR [#174](https://github.com/CrucibleMC/Crucible/pull/174) |
| `crucibleGradle` | 0 / 138 | Изменение вошло в upstream PR [#142](https://github.com/CrucibleMC/Crucible/pull/142) |
| `dev` | 101 / 230 | Старая ветка с отдельными идеями; кандидаты разобраны ниже |
| `gradle-8` | 2 / 167 | Два уникальных коммита, но переход на Gradle 8 уже не нужен |
| `improved-logging` | 1 / 170 | PR [#126](https://github.com/CrucibleMC/Crucible/pull/126) уже в upstream; логирование есть в HaswellCore |
| `master` | 0 / 183 | Уникальных коммитов нет |
| `newJava` | 0 / 142 | Поддержка новых Java вошла в upstream PR [#140](https://github.com/CrucibleMC/Crucible/pull/140); Java 25 здесь не рассматривается и изменений на эту тему нет |
| `reflux` (default) | — | Compare API не находит общего предка с upstream |
| `oldCrucible` | — | Compare API не находит общего предка с upstream |
| `wiki` | — | Compare API не находит общего предка с upstream |

Для трёх последних веток нельзя надёжно вывести ahead/behind или список уникальных коммитов через
GitHub Compare; их содержимое не считается основанием для переноса. Кроме PR выше, upstream уже
включил PR [#129](https://github.com/CrucibleMC/Crucible/pull/129) (Gradle 8) и
[#130](https://github.com/CrucibleMC/Crucible/pull/130) (переименование Bukkit-пакета).

## Кандидат: закончить интеграцию Anti-Xray

В `HaswellCore` уже есть `org.spigotmc.AntiXray`, настройки в `SpigotWorldConfig` и методы
`obfuscate` / `updateNearbyBlocks`. Но поиск по исходникам и патчам не находит вызовов этих методов:
сама реализация фактически не подключена к отправке чанков и изменениям блоков.

В `dev` коммиты [`5780d999`](https://github.com/juanmuscaria/Crucible/commit/5780d999fd17),
[`0fa6c130`](https://github.com/juanmuscaria/Crucible/commit/0fa6c13031e8) и
[`1eee796e`](https://github.com/juanmuscaria/Crucible/commit/1eee796ec526) добавляют вызовы
обфускации bulk-пакета чанков и обновления соседних блоков, а также исправляют подбор блоков для
режима `engine-mode: 2`. Это релевантная и ещё не реализованная идея: текущий `AntiXray` при
`engineMode == 2` помечает `replaceBlocks` как скрываемые, а список блоков-замен строит из
`hiddenBlocks`; в коммите роли списков исправлены.

**Переносить следует только идею и после адаптации, не старый patch целиком.** Пакетирование чанков
в HaswellCore уже существенно переписано в `S21PacketChunkData.java.patch` и
`S26PacketMapChunkBulk.java.patch`. В форке вызов обфускации показан для `S26PacketMapChunkBulk`;
покрытие одиночной отправки чанка через `S21PacketChunkData` нужно проверить отдельно. Кроме того,
в изменении `ItemInWorldManager.java.patch` координата X для `updateNearbyBlocks` подставлена из
аргумента Y (`p_73079_2_` вместо `p_73079_1_`). Anti-Xray в форке сначала был влит, затем отменён
из-за предполагаемых void chunks и позже возвращён; это ещё один повод покрыть интеграцию тестами
для одиночной и bulk-отправки чанков, добычи/установки блоков, взрывов и падающих блоков.

**Оценка:** наиболее ценный кандидат, если Anti-Xray должен работать в HaswellCore. Полезный объём
— корректно подключить существующий механизм и исправить режим 2, а не переносить весь набор
старых правок.

## Условная идея: сохранять NBT модовых предметов в Bukkit YAML

Коммит [`8063c3dd`](https://github.com/juanmuscaria/Crucible/commit/8063c3ddb6a9) добавляет
опциональное поле `nbt` в `ItemStack.serialize()` и восстанавливает его при `deserialize()`, чтобы
Bukkit YAML-сериализация не теряла произвольные NBT-теги модовых предметов. Финальная версия `dev`
включает настройку по умолчанию, но комментарий самого форка предупреждает, что это может нарушить
совместимость с плагинами, ожидающими обычное Bukkit-десериализованное состояние предмета.

В HaswellCore уже есть `ItemUtil.getItemStackNBTAsString` / `setItemStackNBTFromString` и собственный
SNBT-сериализатор/парсер (`haswell_toString`, `HaswellCore_JsonToNBT`), но текущий
`bukkit/src/main/java/org/bukkit/inventory/ItemStack.java` не включает NBT в свою карту
`serialize()` и не читает его в `deserialize()`. Поэтому это не дубликат, а потенциальное небольшое
улучшение для серверов, где плагины сохраняют модовые предметы в конфигурации.

**Оценка:** опциональный кандидат по запросу совместимости. Если он понадобится, подключать через
отдельную настройку, оставленную выключенной по умолчанию, и проверить старые YAML, неизвестные
типы предметов, NBT с вложенными тегами и некорректные SNBT-строки. В текущем аудите код не менялся.

## Уже реализовано или не требует переноса

- **Логирование.** Ветка `improved-logging` содержит коммит
  [`10ca983c`](https://github.com/juanmuscaria/Crucible/commit/10ca983ceeddcc415e32911b13ed5de9b574c053), а upstream включил
  эту линию через PR [#126](https://github.com/CrucibleMC/Crucible/pull/126). В HaswellCore уже есть
  `HaswellCoreTracingLoggerOutputStream`, вывод caller-контекста и подключение через патч
  `DedicatedServer`.
- **Log4Shell и CVE-2021-35054.** Безопасная заглушка `JndiLookup` из
  [`ac4ba066`](https://github.com/juanmuscaria/Crucible/commit/ac4ba066d7d2) уже есть в HaswellCore;
  удаление миграции статистики с имени игрока на UUID из
  [`9c943d6a`](https://github.com/juanmuscaria/Crucible/commit/9c943d6a0532) уже присутствует в
  `patches/net/minecraft/server/management/ServerConfigurationManager.java.patch`.
- **Multi-release JAR.** Фильтрация `META-INF/versions` из
  [`2582d23a`](https://github.com/juanmuscaria/Crucible/commit/2582d23a42b7) уже есть в
  `JarDiscoverer.java.patch`, вместе с фильтрами для `module-info.class` и других несовместимых
  записей.
- **Загрузка чанков при росте травы.** Идея из `856e7d8d` уже реализована настройкой
  `haswell_noGrassChunkLoading` и проверкой `blockExists` в `BlockGrass.java.patch`.
- **Серверные иконки и reach при установке блока.** Настройка `haswell_unsafe` уже управляет
  проверкой размера иконки. Проверка расстояния до блока в `NetHandlerPlayServer.java.patch` уже
  использует `getBlockReachDistance()`.
- **NBT API и совместимость Recurrent Complex.** `merge(NBTTagCompound)` и SNBT-вывод уже есть в
  `NBTTagCompound.java.patch`. Стабилизация `RecurrentComplexTransformer` в коммитах
  [`46602e07`](https://github.com/juanmuscaria/Crucible/commit/46602e07de93) и `855c0871` решает
  несовместимость `jopt-simple` для `Strings.join(List, String)`; HaswellCore уже добавляет этот
  overload общим `JoptSimpleCompatTransformer`, поэтому точечный трансформер не нужен.
- **Сборка.** Ветка `gradle-8` содержит коммиты
  [`c634bd76`](https://github.com/juanmuscaria/Crucible/commit/c634bd769fce) и
  [`ce486956`](https://github.com/juanmuscaria/Crucible/commit/ce486956952c): переход на Gradle 8.0,
  CrucibleGradle и возврат упаковки `libraries.zip`. В HaswellCore wrapper уже на Gradle 8.14.3,
  используется собственный плагин `haswellcore`, а `packageLibraries` уже подключён к
  `buildPackages`. Текущая упаковка дополнительно включает MD5 sidecar-файлы и Gravit AuthLib, а
  workflow проверяют архив. Переносить сборочную систему форка не нужно.
- **Эксперименты с tile entities.** В `dev` есть крупная серия изменений `World` / `WorldServer` /
  `TileEntity`, включая `TileList` и тик-менеджер; часть связанных коммитов затем отменялась.
  HaswellCore уже имеет hashed-списки, tick limiter, timings и собственные правки обработки tile
  entities. Ввиду пересечения архитектур и объёма diff отдельный безопасный перенос не выделен.

## Итог

Из проверенных изменений не требуется переносить коммиты целиком. Реальный кандидат — подключение и
исправление уже имеющегося Anti-Xray; вторичная опция — NBT в Bukkit YAML-сериализации предметов,
если есть соответствующие запросы плагинов. Логирование, уязвимости, фильтр multi-release JAR,
рост травы, NBT merge, block reach и переход Gradle 8 уже закрыты текущим кодом либо upstream.

Gradle-сборка в этой среде не запускалась: в sandbox нет установленной Java. Сопоставление build
scripts выполнено статически; это не меняло Gradle-конфигурацию или Java-совместимость HaswellCore.
