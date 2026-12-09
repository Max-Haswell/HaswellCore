# HaswellCore — дорожная карта v12+ (большой список)

Продолжение [improvements.md](improvements.md): то, что вошло в v11, там и отмечено.
Здесь — новые предложения на v12+, сгруппированные по блокам. Ограничения соблюдаем
всегда: Java 8 у игроков, GravitLauncher v5.4.5, сценарий «скачал лаунчер — играешь»,
совместимость существующих миров, RFB/launchwrapper — на hold до отдельного решения.

Метки: Effort — XS/S/M/L; Risk — вероятность сломать существующие сервера/миры.

## История релизов и сводный статус

- v16: CI-проверка полноты офлайн-архива (каждый jar парен `.md5`-сайдкаром).
- v18: полное переименование ядра Haswell -> HaswellCore: баннер и `/version`, имя jar
  (`HaswellCore-1.7.10-vN.jar`), тогдашний формат тегов релизов (`haswellcore-vN`, нумерация
  продолжалась со старых `haswell-vN`; позднее теги перенесены на `vN`),
  пакет `io.github.haswellcore`, путь словарей `assets/haswellcore/lang`,
  команда `/haswellcore` (алиас `haswell` сохранён), конфиг `HaswellCore.yml` (старый
  `Haswell.yml` автоматически копируется), ключи `haswellcore.*` в `inject.properties`
  (старые `haswell.*` зеркалируются), права `haswellcore.*` с legacy-fallback на `haswell.*`.
  Имена ключей `haswell_*` внутри `HaswellCore.yml` намеренно сохранены: их переименование
  сбросило бы настройки существующих серверов.
- v17: `permissions.yml` больше не создаётся (ядро читает его только если админ сам его
  положил); snooper (`PlayerUsageSnooper`) отключён в коде, новые `server.properties`
  генерируются без ключа `snooper-enabled` (C.8); значения `messages:` в `spigot.yml`
  локализованы через `HaswellCoreLang.pick()` при `haswellcore.language=ru`; добавлено 50 пар
  комментариев HaswellCore.yml (итого 120, все 106 строк `@Comment` покрыты); консольный
  разделитель сокращён до `[время] [УРОВЕНЬ] сообщение` (без двоеточия).
- v15: локализация всех бутстрап-строк `[HaswellCore]`, короткие строки бан-листов вместо
  stacktrace, встроенная иконка `server-icon.png`, офлайн-архив библиотек в каждом релизе.
- v14: короткая консоль (цвет только на LEVEL), полная строка `[время] [поток/уровень]
  [логгер]` осталась в `logs/latest.log`/`logs/fml-*.log`; починены правила netty/mods/
  dimension/icon и `{0}`-плейсхолдер через мост JUL.
- v15: локализованы все бутстрап-строки `[HaswellCore]` (установка библиотек, счётчик
  загрузки, результат установки, диагностика, предупреждения `.md5`, отложенные библиотеки,
  lwjgl3ify); `Failed to load user/ip banlist / operators / white-list` при первом запуске
  — одна короткая переводимая строка вместо полного стека `FileNotFoundException`
  (`haswell_logging_reduceSpam` скрывает их полностью); встроенная 64×64 иконка
  `server-icon.png` (свой файл рядом с jar всегда в приоритете); в каждом релизе офлайн-архив
  библиотек (с v19 — `HaswellCore-libraries.zip`, стабильное имя; все библиотеки + `.md5`, распаковывается
  рядом с jar); починено срезание TracingPrintStream-декорации в коротком консольном
  формате и порядок поиска разделителя.
- Текущее состояние приоритетов: A.2 подтверждён зелёным CI; B.2 реализован в этом срезе;
  C.1 закрыт (v80), C.2 завершён в v95, C.4 проверен smoke-тестом и описан в
  `docs/performance.md`. A.3 проверяет русские строки реального запуска и после баннера
  вызывает `/haswellcore` и `/timings`, подтверждая регистрацию обеих команд без запуска
  таймингового экспорта. В B.7 остались NBT-пункты #071/#073: нужен отдельный ограничитель
  с проверкой совместимости модовых миров; TPS-пункты списка C ждут профиля по C.7. Теги
  релизов A.1 перенесены на `v1`–`v113` без пересоздания релизов и повторной загрузки ассетов;
  каждому номеру соответствует прежний коммит, страницы релизов и вложения сохранены.

## Блок A. Релизы, CI и «последний сверху»

### A.1. Порядок тегов + миграция старых релизов
Теги нумерованных релизов v1–v113 приведены к единому формату `vN`; каждый новый ref
указывает на прежний коммит, а GitHub-релизы и assets сохранены без пересоздания и повторной
загрузки. Старые нумерованные refs с префиксами `HaswellCore-v`, `haswellcore-v` и
`haswell-v` заменены на `vN`. `branch-build.yml` назначает следующий номер по `vN`; оба
workflow используют этот формат для поиска предыдущего релиза и changelog. В JAR при этом
сохраняется совместимая строка `haswellcore-vN`. Staging-пререлиз по-прежнему использует
`staging-<sha>`.

### A.2. Смоук-тест на Windows-раннере
Пользователь хостит на Windows 11: проверить в CI именно там — JANSI/цвет консоли,
кодовая страница (cp866/cp1251), affinity locking, поведение `start.bat`, путь с
пробелами и кириллицей. Отдельный job `windows-latest` с тем же смоук-тестом.
Effort: S · Risk: нет.
**Реализация:** `windows-smoke` запускает собранный Linux-артефакт под JDK 8 на
`windows-latest`; в двух отдельных каталогах с пробелами и кириллицей вызывает настоящий
`scripts/start.bat`, проверяет русскую строку после round-trip через cp1251 и cp866,
наличие Windows-класса JANSI, default-off affinity и успешную загрузку с affinity opt-in
(успешный захват либо диагностируемый fallback). Релиз блокируется, пока Windows job не
пройдёт. Hosted runner не является интерактивным Windows 11: здесь проверяется наличие
Windows-класса в JANSI 1.18 и сохраняются предупреждения о невозможности подключиться к
перенаправленной консоли, но не визуальный рендер ANSI в реальном окне; ServerWrapper
пользователя тоже не запускается этим прямым `start.bat` smoke-тестом.
**CI-подтверждение:** run 47472325556 (`c5f1640`) прошёл `build`, `windows-smoke` и `release`.

### A.3. RU-смоук-тест локализации
Третий прогон с `-Dhaswellcore.language=ru` + grep по русским строкам (баннер, регистрация
команды `haswellcore`). Защитит локализацию v11 от регрессий (правила, экранирование
Properties, кодировки). Effort: XS · Risk: нет.
**Реализация:** Linux RU smoke запускает реальный сервер, проверяет перевод строки
`Preparing level`, баннера `Done`, bootstrap self-check и file-only диагностику. После
баннера подаёт в консоль команду `haswellcore` и проверяет usage-строку `haswellcore mods`;
это отличает зарегистрированную команду от ответа «неизвестная команда».

### A.4. Матрица JVM: 8 / 11 / 17
`Lwjgl3ifyGlue` уже расширяет enum-ы под новые JVM, nashorn подключается отложенно
с Java 11. Добавить в CI прогон смоук-теста на Java 11 и 17 (не блокирующий релиз,
отдельный job) и профили JVM в `docs/performance.md`. Effort: S · Risk: нет.

### A.5. Починка кэша сборки (остаток п. 5.2 improvements.md)
`DeterministicDecompileTask` объявляет патчи `@Internal` — из-за этого build-cache
рискует устаревшими исходниками. Сначала объявить патчи `@InputFiles`, затем
`org.gradle.caching=true` и кэш `build-cache-1` в actions/cache. Эффект: декомпиляция
не пересобирается на каждый push. Effort: S · Risk: средний (проверить на чистом кэше).

### A.6. Dependabot для actions и gradle wrapper
`.github/dependabot.yml`: еженедельные PR на обновления actions (checkout@v6 и т.д.)
и gradle-wrapper. Effort: XS · Risk: нет.
**Статус:** Dependabot запускается по понедельникам (UTC) для GitHub Actions и Gradle;
лимит — 5 открытых PR на экосистему. Заголовки/коммиты обновлений начинаются с `ci`
(со scope), чтобы попадать в changelog-группу CI.

### A.7. Русские PR-шаблоны и чек-лист
`.github/PULL_REQUEST_TEMPLATE.md`: что изменено, как проверено (смоук-тест),
затронутые конфиги/миры, скриншот консоли для UI-правок. Effort: XS · Risk: нет.
**Статус:** русский шаблон добавлен; требует префикс в заголовке PR и каждом попадающем
в релиз коммите (`feat:`/`fix:`/`docs:`/`ci:`), описание проверки и отметку об изменениях
конфигов/мира.

## Блок B. Конфигурации

### B.1. Завершение миграции конфигов (остаток п. 1.1)
Перенести живые настройки из `spigot.yml`, `bukkit.yml` и `cauldron.yml` в `HaswellCore.yml`;
`entities.yml`/`tileentities.yml` остаются данными маппинга id миров и не мигрируют.
Легаси-файлы и ключи сохраняются для fallback и совместимости; удалять их чтение в этой задаче
нельзя. Effort: M · Risk: низкий (новые ключи имеют приоритет, legacy остаётся fallback).

**Статус:** реализовано. Новые разделы `spigot.*`, `bukkit.*`, `cauldron.legacy.*` заполняются
только там, где ключ отсутствует, и затем имеют приоритет над legacy-файлами; старые файлы/ключи
сохраняются. Из файла Bukkit не копируются `aliases`, `settings.spawn-radius` (отдельная
миграция) и неиспользуемый `chunk-gc.enabled`; из Cauldron пропускается неиспользуемый
`remap-plugin-file`. Добавлен CI self-test миграции. Полный Gradle/Java build и изолированный
серверный smoke с реальными мирами в этой среде пока не подтверждены.

### B.2. Автогенерация справочника конфигов
Gradle-задача, которая проходит по `@Comment`/`@Comments` в `HaswellCoreConfigs.java`
и печатает `docs/config-reference.md`: ключ, тип, значение по умолчанию, описание (EN) и
RU-перевод из `comments.properties`. Обновляется в CI при каждом изменении аннотаций —
документация конфига не отстаёт от кода. Effort: S · Risk: нет.
**Статус:** `./gradlew generateConfigReference` строит документ; `checkConfigReference` и
unit-тесты генератора выполняются в CI. Генерация проверяет соответствие ключей, типов,
инициализаторов, описаний и русских переводов. При реализации добавлены девять отсутствовавших
пар EN/RU для новых `@Comment`-описаний.

### B.3. Валидация диапазонов значений
Расширение unknown-key-предупреждения (v11): для int/enum ключей — проверка границ
(например `view-distance` 2..32) с понятным сообщением «значение X вне диапазона [a..b],
взят default». Effort: S · Risk: нет.

### B.4. Горячий перезапуск безопасных ключей
`/haswellcore reload` — перечитать `HaswellCore.yml` без рестарта для безопасной группы ключей
(логирование, тайминги, tab-list ping); опасные (тики, чанки) по-прежнему с рестартом
и предупреждением в лог. Effort: S · Risk: средний.

### B.5. Версия конфига
Ключ `config-version` в `HaswellCore.yml` + миграции старых файлов при смене схемы
(например после B.1). Effort: S · Risk: низкий.

### B.6. Бэкпорт выбранных настроек из 1.12.2+ (по запросу владельца)
Перенести полезные ключи более новых версий, адаптировав их под 1.7.10. Кандидаты (обсудить,
какие нужны): `prevent-proxy-connections` (Bungee-модерн), `spawn-protection`-подобные
ограничения зоны спавна для модов, per-world лимиты сущностей, `sync-chunk-writes`-аналог
(синхронная запись чанков на медленных дисках), расширенный `view-distance`-контроль для
Forge-модов. Каждый ключ — отдельная проверка на реальном мире; ничего вслепую не включаем.
Effort: L · Risk: средний (зависит от ключа).

### B.7. перенос фиксов из UltramineCore-2.0 (анализ готов)
Разбор платного UltramineCore-2.0 (LuxinfineTeam, 199 фиксов) - в
[ultraminecore.ru.md](ultraminecore.ru.md). К переносу отобрано ~30 пунктов: быстрые фиксы
(log4j2 Log4j2Plugins.dat, ReusableDeflaterOutputStream, NPE, атомарные сейвы, spam-фильтр),
краш-защита (лимиты NBT/AABB, отрицательная Y, дюпы) и TPS-блок (SpawnerAnimals, pathfinder,
выгрузка чанков) - последний только после замеров (C.7). Отклонено: zstd-сеть (нужен мод на
клиенте), FastUtils и обновления библиотек (frozen-политика), OptiFine (клиент). Решение владельца (2026-12-03): переносить список A+B+C. Партия 1 начата: пункт 161
(спам «Fixed id mismatch» гейтится `haswell_logging_reduceSpam`, правка в committed-
источнике `forge/fml/.../GameData.java`, релиз v19).

### B.7.1. Партия 2 (v24-v26): срез 1 списка A - портировано, в релизе v26
- **#183** `ItemStack#toString` NPE - хунк в `patches/net/minecraft/item/ItemStack.java.patch`:
  стек из битого NBT с null-предметом больше не роняет toString (печатает `null` вместо
  NullPointerException в краш-репортах и логах плагинов).
- **#180** Атомарные сейвы - `forge/src/.../ForgeChunkManager.java` (forcedchunks.dat пишется
  через `CompressedStreamTools.safeWrite`: tmp-файл + rename) и `forge/src/.../config/Configuration.java`
  (все FML/модовые конфиги пишутся в `.tmp` и атомарно подменяются; если старый файл занят на
  Windows - обе копии остаются до следующего сейва, конфиг не теряется).
- **#149** Лимит query-пинга - хунк в `patches/net/minecraft/server/MinecraftServer.java.patch`:
  список сервера в пинге показывает всех онлайн-игроков (лимита в 12 больше нет), и срезок
  списка защищён от «игрок вышел между счётом и выборкой» - ванильный тик на этом мог упасть.
- **#124** `EntityPlayerMP.getRenderDistance()` NPE - **не применимо**: геттера нет в ванильном
  1.7.10 (сверено с декомпилированной базой MCP и с 1.8), NPE был в собственном
  ChunkSendManager Ultramine; в нашем коде нет ни вызова, ни потребителя.

Источники для патчей по vanilla-классам (отдельный CI-workflow не понадобился): публичное
зеркало `BrutalCatW/ultramine_core_master_branch_brutalcat` (ветка master - UltramineCore с
декомпилированными net.minecraft) и чистая база MCP `TheLethalHamster/Radium`
(`src/minecraft/...`, без спигот-маркеров). Номера строк референсных файлов ItemStack /
ForgeChunkManager / Configuration совпадают с нашей базой строка-в-строку (сверено по якорям
существующих патчей). Workflow `dump-sources.yml` из v23 удалён как нерабочий (GitHub не
регистрает workflow_dispatch-файлы вне дефолтной ветки; референсы надёжнее).

Замечание по гигиене: `patches/net/minecraftforge/common/ForgeChunkManager.java.patch`
(хунки Ticket/activity) - мёртвый файл: `forge/src` внедряется в дерево исходников уже
после применения корневых патчей и перекрывает одноимённые классы (ProcessSrcJarTask,
«overwrite duplicates»). Живые источники ForgeChunkManager и Configuration -
`forge/src/main/java/...`; правки по ним вносим напрямую, без патч-файлов.

### B.7.2. Партия 3 (v28): срез 2 списка A - портировано/закрыто
- **#145** Проверка сохранения листвы (формулировка в чейнджлоге UC была неточной - фактически
  фикс декея): ванильный скан 32×32×32 с багованным распространением расстояний (729 block-lookup
  + ~131k чтений на тик каждой листвы) заменён на ограниченный BFS `HaswellLeaves.canLeavesStay`
  (глубина 4, окно 16×16×16, мемоизация). Новые файлы: `src/main/java/io/github/haswellcore/util/
  HaswellLeaves.java` (порт LeavesPathFinder из зеркала UC) + хунк в
  `patches/net/minecraft/block/BlockLeaves.java.patch`. BlockLeaves2 (джунгли) наследует
  исправленный updateTick. Базовый текст для хунка восстановлен из закомментированного
  ванильного блока в зеркале UC (локальные имена l1/i2/j2/k2/b0/b1/j1/k1 сходятся с контекстом
  Forge-патча - авторитетным источником имён базовой линии).
- **#105** (частично) ранний выход из `EntityLiving.despawnEntity()`: Forge-событие деспавна не
  сбрасывается для мобов с `canDespawn()=false` (животные, големы, конвертирующиеся зомби - это
  ванильные оверрайд-значения). Оверрайд chicken-jockey пропущен (семантика `func_152116_bZ()`
  не восстанавливается по зеркалу; край редкий).
- **#177** Переиспользование Deflater при записи чанков: `ThreadLocal<Deflater>` в
  `RegionFile.getChunkDataOutputStream` (reset вместо аллокации нового нативного дефлятора на
  каждый чанк - автосейв на медленных дисках больше не гоняет сотни ~300 КБ zlib-объектов/мин).
  Класс `ReusableDeflaterOutputStream` из платной UC в публичном зеркале отсутствует - реализация
  своя, эквивалентная по цели.
- **#136** (прицельно) удалена директива `packages=` из обоих log4j2.xml (скан `net.minecraft`,
  `com.mojang`, `com.mojang.util` - @Plugin-классов там нет; в закреплённом log4j2 2.0-beta9
  механизма Log4j2Plugins.dat нет, так что «перевод на dat» невозможен без смены версии -
  frozen-политика). Вендорный ConsoleAppender лежит в пакете самого log4j и обнаруживается без
  директивы (смоук v22+ это подтвердил).
- **#133/138** Имена потокам: `HaswellCore Library Loader - %d` (daemon) в LibraryManager и
  `HaswellCore Restart Hook` в RestartCommand. Остальные потоки уже именованы.
  Ограничение: LibraryManager работает на bootstrap-класспатче ДО загрузки libraries/ (включая
  Guava), поэтому ThreadFactory там пишется вручную; ссылка на `com.google.common.*` в этом
  классе уронила первый сборочный прогон v28 (NoClassDefFoundError на старте, smoke-тест).
- **#144** не применим: `TileEntitySkull.canUpdate()=false` уже есть в базе (Cauldron-патч).
- **#099** не применим: `Entity.isCreatureType` в базе уже классов-проверка (CraftBukkit-наследие),
  ванильный `countEntities(Class)` - `isInstance`; кешировать нечего.
- **#083** не применим: FastTCP в нашем стеке нет.
- **#100** отложен до решения владельца (мини-фича: система границ UC = их конфиг + класс +
  телепорт; нужен формат конфига и текст сообщения RU/EN).

Источники срезa 2: публичное зеркало UC (мастер) как источник фактических диффов + чистая база
Radium (MCP-имена) для сверки ванильного поведения (canDespawn-оверрайд-значения, структура
despawnEntity/updateTick, countEntities). Пайплайн применения патчей подтверждён по
HaswellCoreDevPlugin: decompile(FernFlower+MCP+astyle) → forge-патчи (SRG, maxFuzz=2) →
remap(SRG→MCP) → корневые патчи (MCP, maxFuzz=2) - ContextualPatch ищет контекст с фаззом,
номера строк в @@ не критичны.

Дальше: **#100** (решение владельца) и список B (краш-защита, средний риск). Effort: по пунктам ·
Risk: низкий (A), средний (B/C).

### B.7.3. Партия 4 (v29): срез 1 списка B - краш-защита
- **#081** портировано: guard-секция «chunkCheck» в `World.updateEntityWithOptionalForce` -
  X/Z NaN или |координата| > 500000 - сущность удаляется (`setDead` + `FMLLog.severe`),
  Y/pitch/yaw сохраняют ванильное восстановление. Ваниль восстанавливала только NaN/Infinite,
  поэтому конечная, но чудовищная координата (1e300 из motion-вектора мода) добивала
  chunk-lookup (floor_double зажимает в int-границы, chunk-координата уходит в мусор).
  Хунк в `patches/net/minecraft/world/World.java.patch` между существующими `-2048` и `-2134`;
  `FMLLog` в базовом World.java уже импортирован (Forge-патч). Значение 500000 - из
  `WorldConstants.MAX_BLOCK_COORD` зеркала UC.

**Важное открытие о зеркале**: публичное зеркало BrutalCatW/ultramine_core (master)
оказалось **1.8-базированным** в части `net/minecraft` (BlockOldLog/BlockNewLog,
onDeathUpdate, getGameRuleBooleanValue, blockRegistry.getObject в Blocks.java). Классы
`org/ultramine` - надёжный источник логики UC, но ванильные участки надо маппить на базу
1.7.10 (Radium + контексты наших патчей). Срез 2 списка A это не затронул: алгоритм
листьев - чистая логика (не зависит от версии), а canDespawn/despawnEntity сверены с
ванильной базой 1.7.10 (Radium) и подтверждены успешной сборкой.

Триаж списка B (пункты 14-21, детали в ultraminecore.ru.md):
- **#071/073** (NBT): точный clean.jar baseline проверен (SHA-256 `NBTSizeTracker.java`:
  `fa28e0f50a35bab5f46c975924569bebd7cb0312cf5fb88568a1cae523d6c935`). Трекер уже
  проходит через NBT-парсер, но singleton `field_152451_a` отключает учёт; дисковая цепочка
  `AnvilChunkLoader.loadChunk__Async` → `CompressedStreamTools.read` поэтому без лимита.
  Отдельный сетевой лимит 2 МиБ в `PacketBuffer` этим не затронут. Публичный
  `func_152456_a(DataInput, NBTSizeTracker)` позволяет ограничить только чтение
  region-файла чанка, не меняя глобальный singleton. **Лимит пока не вводить**: перед ним
  нужно исправить переполнение `8 * j` / `32 * j` до cast в `NBTTagByteArray`/`NBTTagIntArray`
  (иначе большие массивы обходят счётчик), определить обработку RuntimeException на границе
  загрузки чанка и выбрать порог с проверкой на modded worlds; счётчик оценивает выделения,
  а не точный heap size. Проверка глубины 512 уже есть в `NBTTagCompound`/`NBTTagList`.
- **#086, #095, #178, #171, #187/196/197** - в зеркале следа нет: авторить заново по своим
  baseline-ам (следующие срезы).
- **#182** - `onDeathUpdate` в зеркале = ванильная структура 1.8.9, а не фикс UC; дифф
  UC-1.7.10 не восстанавливается - авторить заново с осторожностью.

### B.7.4. Партия 5 (v30): change request EventHelper (этап 1) + чистка консоли и релиза
Полный текст запроса от агента EventHelper сохранён в `docs/haswellcore-change-request.md`
(HC-01…HC-10). Этот срез закрывает этап 1 (fake players) и пользовательские правки консоли/релиза.
- **HC-01** `FakePlayerFactory.get()`: кэш переведён на пару (dimensionId, имя профиля) -
  поиск O(1) вместо линейного перебора; по одному FakePlayer на мир (гонки мутации
  `fake.worldObj` между измерениями устранены); профиль с null UUID нормализуется **до**
  создания фейка детерминированным UUID (`nameUUIDFromBytes("FakePlayer:"+name)`) -
  `getUniqueID()` больше не null, владельцы в NBT стабильны между перезапусками; `fakePlayers`
  остался public (теперь ConcurrentHashMap) для совместимости с `CraftOfflinePlayer.getPlayer()`,
  добавлены `getFakePlayers()` и `getOrCreate(WorldServer, String)`. Патч
  `patches/net/minecraftforge/common/util/FakePlayerFactory.java.patch` переписан целиком
  (генерация из точных байтов базы + round-trip проверка).
- **HC-02** `CraftServer.unloadWorld`: явный `FakePlayerFactory.unloadWorld(handle)` после
  `WorldEvent.Unload`. Тезис запроса «никогда не вызывается» для нашего дерева не подтвердился:
  `ForgeInternalHandler.onDimensionUnload` (региструется через `ForgeModContainer`) уже чистит
  кэш по этому событию; явный вызов - страховка, чтобы очистка не зависела от регистрации.
  После HC-01 `unloadWorld` удаляет весь бакет по `dimensionId` (O(1)).
- **HC-03** `ExplosionEvent`: фейк взрывателя берётся по миру через локальную переменную;
  `exploder_fake` оставлен public, но `@Deprecated` (обновляется только для совместимости с
  модами); `exploder_profile` - с детерминированным UUID вместо null.
- **Консоль**: из обоих `log4j2.xml` (основного и FML) удалены мёртвые `<Queue>`-аппендеры -
  в log4j2 2.0-beta9 нет плагина Queue, и каждая загрузка конфига писала
  `Error processing element Queue: CLASS_NOT_FOUND` + `Unable to locate appender
  TerminalConsole/ServerGuiConsole`. Вывод не потерялся (Root покрывает FmlSysOut).
- **Локализация**: в оба каталога (ru/en) добавлено по 7 правил: «Stopping server»,
  «Saving players», «Saving worlds», «Saving chunks for level '...'/'...'»,
  «Unloading dimension %d», «Injecting existing block and item data...» и вещание
  «CONSOLE: Stopping the server..» (команда /stop).
- **Тело релиза**: из `branch-build.yml` убраны разделы «Что изменилось с прошлого релиза»
  (чейнджлог), «Русская консоль и русские конфиги» и абзац про авто-сборку/смоук-тесты;
  оставлены технический заголовок (версия/ветка/коммит/jar/SHA-256/архив библиотек) и
  раздел офлайн-запуска.
- **#100 (границы мира)**: отклонено навсегда - сервер уже работает на отдельном плагине
  `WorldBorder.jar` (решение владельца, 2026-12-03). Изменений в коде нет.
- Следующий срез списка B: #086/#095/#178/#171/#187/#196/#197 - авторить заново по своим
  baseline-ам; этапы 2-4 change request (HC-04…HC-10) - следующими пушами.

### B.7.5. Партия 6 (v31-v34): change request EventHelper (этап 2) + формат тела релиза v32/v33
- **HC-04** `RegisteredListener.callEvent`: первым делом `if (!plugin.isEnabled()) return;` -
  новый патч `patches/org/bukkit/plugin/RegisteredListener.java.patch`. Normalный путь Bukkit
  (`fireEvent`) уже пропускал отключённые плагины, но guard закрывает прямой вызов `callEvent`
  у модов с собственным списком листенеров (EventHelper): после /reload хендлеры мёртвого
  плагина не вызываются и не держат старый PluginClassLoader. `TimedRegisteredListener`
  покрыт автоматически (все ветки зовут `super.callEvent`).
- **HC-05** `HaswellCoreAPI`: null-safe мосты NMS→Bukkit без рефлексии (работают на Java 9+) -
  `toBukkitWorld` (через пропатченный `World#getWorld()`, корректно для кастомных измерений
  и `useWorldRealNames=false`), `toBukkitEntity`, `toBukkitPlayer`, `toBukkitItemStack`
  (зеркало `CraftItemStack`), `isPrimaryThread`. Публичный контракт - сигнатуры не меняются.
- **HC-07** `SimplePluginManager.fireEvent`: первая строка зовёт
  `HaswellCoreEventDiagnostics.checkSyncCallFromWorkerThread` - для синхронных событий с
  не-главного потока не более одного предупреждения на класс события в 10 секунд (имя потока +
  короткий стек вызова на виновный мод). Конфиг `haswell.events.warnAsyncCalls` (по умолчанию
  true). Поведение рассылки не меняется, вся обёртка защищена try/catch.
- **HC-06** мод-плагины: новый класс `io.github.haswellcore.api.HaswellCoreModPlugin` -
  готовая реализация `Plugin` + stub-`PluginLoader` (включение/выключение с
  `PluginEnableEvent`/`PluginDisableEvent` в том же порядке, что `JavaPluginLoader`; скан
  `@EventHandler`-методов; per-plugin `config.yml` в `plugins/<Name>/`; `PluginLogger`;
  видимость в `/plugins`). `injectModPlugin` теперь synchronized и отклоняет дубликат имени
  (повторная регистрация того же инстанса - no-op); добавлен `uninjectModPlugin(Plugin)` -
  полный Bukkit-клиенап (disable → задачи/сервисы/слушатели/каналы → удаление из реестра;
  не-инъецированные плагины не трогаются). `HaswellCoreAPI.registerModPlugin` идемпотентен,
  при конфликте имени кидает понятный `IllegalArgumentException`, зовёт `onLoad()` перед
  включением; в API добавлен `uninjectModPlugin`.
- **Тело релиза v32** (решение владельца): убран технический header (версия/ветка/коммит/jar/
  SHA-256 - GitHub сам показывает тег, коммит и ассеты); возвращён раздел «Русская консоль
  и русские конфиги» (дословно из тела до v30; абзац про авто-сборку/смоук-тесты не возвращён -
  он был удалён по просьбе владельца ранее, возвращается одной строкой по запросу); добавлен
  раздел «Внесённые изменения» - помастатно по коммитам с кликабельными короткими хешами
  (лимит 60 + compare-ссылка на остаток). Тело релиза v31 поправлено постфактум под новый формат;
  в v33 по просьбе владельца тогда была возвращена строка «Автоматическая сборка ядра HaswellCore.»
  в начало тела; позднее по его запросу строка удалена из описаний релизов и шаблона публикации.
- **HC-08** (v33) synthetic-события: в `org.bukkit.event.Event` (новый патч) поле
  `synthetic` + `isSynthetic()`/`setSynthetic()` (по умолчанию false - старое поведение не
  меняется); `HaswellCoreAPI.callSyntheticEvent(Event)` помечает событие и диспатчит его
  обычным `callEvent`; `TimedEventExecutor.execute` исключает зонды из Timings плагина:
  по умолчанию synthetic-события не измеряются вовсе, при
  `haswell.events.timeSynthetic=true` получают отдельную секцию
  `Event (synthetic): ...`. Проверки модов «можно ли это?» больше не засоряют Timings-
  отчёты WorldGuard/GPP (десятки тысяч зондов в секунду).
- **HC-09** (v34) дешёвая фильтрация слушателей: в `RegisteredListener` поле
  `eventClass` (заполняется при регистрации; null для ручных регистраций) и метод
  `accepts(Event)` - моды могут бесплатно отфильтровать слушателей, не полагаясь на
  внутренности executor'а. Новый 6-аргументный конструктор (старый 5-аргументный
  делегирует с null - полная обратная совместимость), то же в `TimedRegisteredListener`;
  все места регистрации (SimplePluginManager.registerEvent,
  JavaPluginLoader.createRegisteredListeners, ModPluginLoader) передают класс события.
  При неизвестном классе `accepts` возвращает true (фильтровать наружу нельзя -
  авторитетную проверку по-прежнему делает executor).
- Осталось по change request: HC-10 - реализован в B.7.6 (v35).

### B.7.6. Партия 7 (v35): change request EventHelper (этап 3) - HC-10, финал
- **HC-10** (v35) единый API проверок привата: новый класс
  `io.github.haswellcore.api.HaswellCoreProtection` - `canBreak` / `canPlace` /
  `canInteract` / `canDamage` (сигнатуры из change request, публичный контракт,
  не меняются). **Область: только WorldGuard 6.1** (решение владельца 2026-12-03:
  GriefPreventionPlus не устанавливается, вне задачи). Мост - только рефлексия,
  без compile-зависимости ядра от WG: ядро строит внутренние delegate-события WG
  (`com.sk89q.worldguard.bukkit.event.block.{BreakBlock,PlaceBlock,UseBlock}Event`,
  `event.entity.DamageEntityEvent`) с `Cause.create(player)` и **доставляет их
  напрямую слушателям WG** (RegisteredListener.getListener() из
  `HandlerList#getHandlers()`), минуя `callEvent` - публичные Bukkit-события модам
  не диспатчатся, зонд не виден анти-вачам/логгерам; вердикт читается как
  `isCancelled()` (DENY). Deny-сообщения WG сам гасит для silent-проверок.
  Fail-open: WG не загружен / API не совпал / исключение в рантайме - проверка
  возвращает «разрешено» + одно предупреждение в лог. API по умолчанию выключен:
  `haswell.protection.enabled=false`; кэш на один тик (~50 мс, TTL ограничивает
  устаревание по построению - отдельная инвалидация при изменении регионов не
  нужна): `haswell.protection.cache=false`. Потоковый контракт: только primary
  thread (WG не синхронизирован; HC-07 диагностика не триггерится - это не
  Bukkit-событие).
- Change request EventHelper (HC-01…HC-10) - **закрыт полностью**.

### B.7.7. Партия 8 (v41): срез 3 списка B - #086 + #171
- **#086** Краши на отрицательной Y. База впервые - **точный clean.jar из CI**
  (workflow-шаги «Upload remapped-clean base sources» + гейт-аннотации
  `.base-extract-request`; gzip+чанки 3800 под лимит GitHub 4096 симв./аннотацию,
  sha256 сверен). Thermos-базовые World-аксессоры (getBlock/setBlock/
  getBlockMetadata/getTileEntity/...) уже прикрыты гейтами, но Y проскакивала в обход
  World: `World.setTileEntity/removeTileEntity` отдают сырой Y в Chunk, CraftBukkit/
  моды/Forge могут дергать Chunk и напрямую. `Chunk` индексирует `storageArrays[16]`
  значением `y>>4` без нижней границы - AIOOBE (`storageArrays[-1]` при y<0,
  `[16]` при y>=256). Закрыто в единственной точке - превращении Y в индекс
  секции: `getBlock` (p_2>=0, иначе air - семантика World.getBlock),
  `getBlockMetadata` (y<0 -> 0), `func_150807_a`/`setBlockMetadata` (вне [0,256)
  -> false). TileEntity-методы (func_150806_e/func_150812_a) защищены автоматически
  через исправленные геттеры; removeTileEntity - только map-операции.
- **#171** Понятный кик вместо «ошибки разрыва канала».
  `kickPlayerFromServer(throwable.getMessage())` (обработка книги/торговли,
  CraftBukkit) при NPE получает null -> `ChatComponentText(null)` -> битый
  S40PacketDisconnect, канал рвётся - клиент видит техническую ошибку разрыва.
  В `kickPlayerFromServer`, после блока PlayerKickEvent (плагинам по-прежнему
  видна исходная причина - их поведение не меняется), пустая/null-причина
  заменяется на «Внутренняя ошибка сервера. Обратитесь к администрации.»;
  литерал - `\uXXXX`-escape'ы (кодировка-независимость для рекомпиляции NMS;
  `\u` в комментариях недопустимо - javac обрабатывает unicode-escape'ы до
  лексера).
- Верификация: round-trip `diff(старый патч, новый)` = ровно guard-правки;
  check-patches 408 файлов / 1706 хунков / 0 проблем; CI-ран 47088844444 -
  зелёный (применение патчей + компиляция + смоук-тест).

### B.7.8. Тест под ServerWrapper (v43): единая консоль JUL + диагностика
Владелец тестировал HaswellCore под GravitLauncher ServerWrapper v5.4.5 (батник:
`-cp ServerWrapper.jar;HaswellCore-1.7.10-v36.jar`, точка входа
`pro.gravit.launcher.server.ServerWrapper`). Сервер поднялся (RFB, FML, WorldEdit/
WorldGuard, 5.2с), но лог вскрыл четыре места - по итогам:
- **«Сползшие» строки** — ServerWrapper инициализирует JUL раньше ядра, поэтому
  `java.util.logging.manager` (читается один раз при инициализации LogManager) не успевает:
  логгеры Bukkit/SpigotConfig/WorldGuard/нашей диагностики печатали через дефолтный root
  ConsoleHandler - SimpleFormatter, две строки на запись, stderr, дата в локали (`дек 03,
  2026 8:30:43 PM ...`). Фикс: `ensureJulBridgeFallback()` в бутстрапе - если активный
  LogManager не наш JulLogManager, дефолтный root ConsoleHandler (только его, свои handler'ы
  обёртки не трогаем) заменяется на `JulToLog4jHandler`: пересылка JUL-записей в log4j2 -
  одна строка `[HH:mm:ss] [LEVEL]` как у остальной консоли + попадание в `logs/latest.log`.
- **Предупреждения HC-07 на каждый пинг сервера** — `ServerListPingEvent` ваниль 1.7.10
  диспатчит из Netty-потока намеренно, предупреждение о нём чистый шум; занесён в whitelist
  диагностики (`instanceof` - экземпляр является анонимным NMS-подклассом
  `NetHandlerStatusServer$1ServerListPingEvent`).
- **`authlib from not found`** — сломанная формулировка + узкий пробник (искался только
  `Yggdrasil.class`, а обёртки несут частичный authlib). Теперь считается любая запись из
  `com/mojang/authlib/`, формулировки: `authlib not found` / `authlib from X.jar`.
- **`Failed to verify username!`** — НЕ баг ядра: в тестовой сборке не действовала замена
  AuthLib GravitLauncher (в bat не было authlib-jar лаунчера первым в classpath - вариант A
  из [gravitlauncher.ru.md](gravitlauncher.ru.md), либо `installAuthlib` +
  `haswellcore.libraryIntegrity=warn` - вариант B). Прочие «ошибки» лога - внешние:
  SLF4J NOP-предупреждения - собственные shaded-зависимости ServerWrapper (безвредны),
  `Plugin LWC not found!` / `Hooked 1 protection plugin(s)` - строки мода EventHelper
  (LWC просто не установлен), предупреждение WorldEdit - адаптер плагина.

### B.7.9. Авторизация Gravit на HaswellCore: до спавна (v43 + LoaderFix)
Продолжение теста из B.7.8 с авторизацией GravitLauncher:
- **Дыра в доках закрыта** (gravitlauncher.ru.md/.md): в релизных артефактах ServerWrapper
  отдельного authlib-джарника нет - замена берётся из установки GravitLauncher той же
  версии (libraries лаунчера); authlib 1.5.21 = лаунчер 5.3.5, для ServerWrapper 5.4.5
  нужен authlib из 5.4.5. Добавлен раздел «почему одного authlib мало»: серверный
  authlib дергает пайплайн `pro.gravit.launcher.request.*` и websocket-сервис, живущие
  внутри ServerWrapper; community-мод LoaderFix (exclusion `pro.gravit.*`/log4j в
  родительский загрузчик + прокси `StdWebSocketService`) обеспечивает эту склейку.
- **Результат v43 + LoaderFix**: LaunchServer вернул UUID игрока, FML-хендшейк и
  спавн прошли - авторизация на нашем ядре WORKS (утверждение «так не связать»
  опровергнуто практикой). Осталась клиентская ошибка декодирования пакета
  (`Packet was larger than I expected, found 160 bytes extra whilst reading packet 53`)
  - к авторизации отношения не имеет; подозреваемые в серверном логе: дублирующий
  MixinTweaker (`+unimixins-all-...jar` + GTNHLib) и `[ERROR] MixinBootstrap.doInit()
  called during a tweak constructor!`, ошибка gtnhlib «Unable to find team for player».
  Изоляция - бинарным поиском по mods/.
- **Hodgepodge** - клиентский мод; в mods/ сервера роняет запуск (наблюдение владельца) -
  держать только на клиенте.

### B.7.10. Клиентский authlib 1.5.21 против log4j2 2.0-beta9 - краш на старте
Продолжение B.7.9. Проверка владельца: серверная установка (LaunchServer) authlib не
содержит - он есть только в клиентской; формулировки в gravitlauncher.ru.md/.md
исправлены. `installAuthlib` с клиентским authlib-1.5.21.jar роняет сервер:
`NoSuchMethodError: org.apache.logging.log4j.Logger.debug(String, Object)` в
`YggdrasilAuthenticationService.<init>` <- `MinecraftServer.<init>` - клиентская сборка
скомпилирована против нового log4j2, ядро закрепляет 2.0-beta9. Проверенно рабочий
authlib - из установки лаунчера 5.3.5 (с ним вход доходит до спавна, B.7.9). Заодно
задокументировано: вариант A (authlib первым в `-cp`) в серверный classloader не
попадает - ServerWrapper строит его из своей конфигурации и libraries/; рабочий путь -
`installAuthlib` (вариант B) + склейка LoaderFix. **Кандидат в отдельный срез:**
обновление log4j2 с 2.0-beta9 (риск: интеграция FML/RFB и наш vendored
ConsoleAppender) - только с отдельной верификацией сборки.

### B.7.11. LoaderFix - вшивание в ядро (исключения + прокси) и чистка логов
Продолжение B.7.9/B.7.10. Пожелание владельца: LoaderFix не должен «болтаться»
отдельным модом в `mods/` - вшить его в ядро; заодно убрать замечание
«Missing @MCVersion: pro.haswell.loaderfix.LoaderFixCore».
- **Сделано (часть 1).** Исключения `pro.gravit.*` и `org.apache.logging.log4j.*`
  в родительский загрузчик переехали в ядро: класс
  `io.github.haswellcore.bootstrap.HaswellCoreLoaderFix`, вызывается из
  `HaswellCoremodHook.coremodHandleLaunch` (патч Cauldron уже зовёт его с живым
  LaunchClassLoader - ни новых патчей, ни кор-мода, ни @MCVersion). Исключения
  регистрируются только когда ServerWrapper найден в родительском classpath, а
  log4j2 - только если он там действительно есть (исключение без класса у
  родителя дал бы ClassNotFoundException вместо унии логгеров). Ключ конфига
  `haswell_loaderfix_enabled` (по умолчанию true). Предупреждение
  «Missing @MCVersion» исчезнет вместе с jar'ом LoaderFix - убирать его из
  `mods/` можно после проверки входа без него.
- **Сделано (часть 2).** Прокси снят с .class-файлов LoaderFix-1.0.0.jar
  (`LoaderFixCore`, `$1`, `$Bridge` - владелец прислал их текстом; логика
  восстановлена дизассемблированием байткода и перенесена один-в-один): через
  две секунды после стартового хука демон сверяет `pro.gravit.launcher.request.Request`
  (и запасной `pro.gravit.launcher.base.request.Request`) в системном и игровом
  загрузчиках; если классы различаются - в игровую копию ставится прокси-
  `InvocationHandler` (`Bridge`), который форвардит вызовы в живое соединение
  ServerWrapper, конвертируя аргументы и результат между загрузчиками (массивы,
  enum, Map/List, по полям; инстансы - через конструктор или `Unsafe.allocateInstance`).
  LoaderFix-1.0.0.jar можно убирать из `mods/`; предупреждение «Missing @MCVersion»
  уходит вместе с ним. Строки лога ядра - `[HaswellCore] LoaderFix:`.
- **Попутно (пожелания владельца).** Строка FML «Attempting connection with
  missing mods [HaswellCore, EventHelper] (CLIENT)» больше не спамит: при
  пустой разнице она молчит, иначе понижена в fine (`Loader.checkRemoteModList`;
  хендшейк не тронут, сообщение для перевода сохранено). Предупреждение HC-07
  про `PlayerRegisterChannelEvent` из потока Netty IO добавлено в белый список
  диагностик - CraftBukkit 1.7.10 штатно запускает его из этого потока при
  регистрации канала на логине (`CraftPlayer.addChannel`).
- **Вшивание authlib в ядро - ответ владельцу.** Механически возможно
  (`com.mojang.` уже делегируется родителю; HaswellCore.jar в classpath серверного
  JVM), но: форк authlib закрыт и отсутствует в публичных maven; закреплённая
  версия рассинхронизируется с версией лаунчера (проверенный - из 5.3.5, 1.5.21
  несовместим с log4j2 2.0-beta9, B.7.10); `installAuthlib` чинит ещё и
  hash/list-файлы обёртки. Рекомендация - оставить разовый `installAuthlib`;
  кандидат в будущий срез: вшивание локально переданного `authlib.jar` на этапе
  сборки (`-PauthlibJar=...`) без бинарника в git. Подробно - в
  gravitlauncher.ru.md/.md.

### B.7.12. Партия 9 (v71): #091 + #113 (load-side) из «добавков 2026-12-04»
Продолжение B.7 - пункты из доборного разбора (ultraminecore.ru.md, «Добавок от
2026-12-04»). База #091 получена из гейта `.base-extract-request` (раунд 1:
EventBus/Loader/Chunk - sha256 сверен, аннотации восстановлены полностью).
- **#091** modid в исключениях-event-шины. Механизм UC в публичном зеркале
  (BrutalCatW, master, 2026-03): `ASMEventHandler.getOwner()` -> `owner.getModId()`
  + `EventBus.postWithProfile(profiler, event)` - секции профайлера по modid на
  TickEvent.ServerTickEvent / WorldEvent.Save / PlayerEvent.SaveToFile. Наш срез
  повторяет формулировку чейнджлога («в стектрейсах исключений»): в
  `EventBus.handleException` после дампа листенеров логируется владелец падающего
  (`Failing listener #N belongs to mod <modid> (<name>)`) через reverse-map
  `listeners`->`listenerOwners` (обе карты уже есть в базе, weakKeys/weakValues).
  Только путь исключения, control flow не тронут - `post()` пропагировает throwable
  как раньше. Отложено: посеймовая атрибуция фреймов и per-mod секции профайлера
  (postWithProfile-аналог) - туда же, где C.7/Timings.
- **#113** (load-side) «Wrong Chunk Location». В зеркале следа нет (та же история,
  что у #086/#095/#178) - авторили заново. Что выяснилось из базы и зеркала:
  ванильный `Chunk.addEntity` при несовпадении позиции только варнит; Cauldron
  и UC (`setDead + return` в addEntity) - убивают сущность; `loadEntities` в
  AnvilChunkLoader добавляет сущность в чанк файла **вслепую**, поэтому битая
  привязка переживает любой цикл save/load. Фикс: `haswell_placementTarget` -
  сущность кладётся в чанк её фактической позиции, если тот загружен
  (`World.getChunkIfLoaded` - уже есть в нашем дереве, World.java.patch), иначе
  fallback в исходный чанк = прежнее поведение (сущность не теряется никогда).
  Побочный эффект: Cauldron-килл больше не срабатывает для исправимых случаев.
  Save-side половина («при сохранении мира» в формулировке UC) ждёт базу
  AnvilChunkLoader - запрошена раундом 2 `.base-extract-request` (вместе с
  Entity.java; лимит ~10 notice-аннотаций на check-run выведен эмпирически:
  раунд 1 отдал только первые 10 из 14).
- Верификация: check-patches 408 файлов / 1707 хунков / 0 проблем; оба патча
  прогнаны локально `git apply -p3` против восстановленной из CI базы
  (EventBus - полностью; ACL - только арифметика хунков, базы ещё нет).
  Ожидание: CI v71 зелёный -> гейт раунда 2 отдаёт базы -> save-side фикс
  отдельным коммитом (v72).
- **Итог раунда 1 (v71):** CI-ран 47321517721 зелёный (контекст-патчер принял
  оба патча с фаззом, сборка + смоук-тесты прошли), релиз `v71`.
  Гейт раунда 1 отдал EventBus/Loader/Chunk с совпавшим sha256; раунд 2
  (AnvilChunkLoader + Entity, 8 аннотаций) - тоже полностью, sha256 сверен.
  Эмпирика лимита аннотаций: раунд 1 отдал только 10 из 14 (лимит ~10 notice
  на check-run), раунд 2 - все 8; бюджет запроса <= 9 чанков признан безопасным.
- **#113 (save-side), добор в v72.** База AnvilChunkLoader (раунд 2 гейта): цикл
  сущностей в `writeChunkToNBT` (базовые строки 331-361) пишет сущности чанка
  вслепую через `writeToNBTOptional` (проверки позиции нет). Фикс - диагностика,
  не поведение: счётчик `haswell_misplaced` + одна агрегированная строка
  `logger.warn("Wrong chunk location on save: chunk (x, z) is writing N
  entity(ies) that belong to other chunks: ...")` на сейв чанка (список
  ограничен 256 символами - анти-спам). Пропускать чужие сущности при записи
  ОТКАЗАЛЬНО: окно потери, если истинный чанк не засейвится (краш между сейвами
  A и B). Связка load-side (v71) + save-side (v72): привязки чинятся при загрузке,
  остаточные runtime-смещения видны в логе - данные для семьи Crucible
  #40/#60/#134. `.base-extract-request` удалён (базы обеих rounds получены).
  Верификация: хунк собран программно из байтов базы (0 context-mismatch),
  check-patches 408/1708/0, полное применение `patch -F5` к реальной базе
  (18/18 хунков, скобки сбалансированы,placement подтверждён).

### B.7.13. Партия 10 (срез в v75+v76): остаток списка B - #095 + #178 + #182 + #187 (и вердикты по #196/#197)
Финальный срез списка B (ultraminecore.ru.md, пункты 17/18/20/21). Базы получены
гейтом `.base-extract-request` в три раунда (раунд 1: ServerConfigurationManager +
ChunkProviderServer - 5 аннотаций; раунд 2: EntityLivingBase + EntityItemFrame +
ChunkIOExecutor - 7 аннотаций; раунд 3: ChunkIOProvider - 1 аннотация; все sha256
сверены, потерянных кусков нет). Зеркало UC не дало ничего ни по одному пункту -
всё авторено заново по базам и патчам самого дерева. Версии: срез ушёл в v75
(#095/#178/#182/#187) и v76 (#197); промежуточные v73/v74 - запросы баз.
- **#095** Рассинхрон итераторов по synchronized-коллекциям. Полный аудит
  synchronized-коллекций дерева: `NetworkSystem.networkManagers` (итерация уже под
  `synchronized`), `DedicatedServer.pendingCommandList` (итератора нет -
  isEmpty/remove(0)), `ServerConfigurationManager.playerEntityList` (уже
  `SnapshotIteratingArrayList` - HaswellCore), `HashedArrayList` (мёртвый код).
  Единственный незащищённый итератор: `WorldServer.reevaluate()` - for-each по
  `pendingTickListEntriesHashSet` (`Collections.synchronizedSet`, сделана таковой
  самим деревом) без мьютекса -> CME, если другой поток ставит block-update
  во время обхода (метод вызывается из `tickUpdates` под `CauldronCommand.debug`).
  Обёрнут в `synchronized (set)`. TreeSet не тронут: у TreeMap-итератора нет
  modCount-проверки, а мьютекс у мьютирующих сторон всё равно не удерживается -
  «полезный lock» дал бы только ложное чувство защиты.
- **#178** Повторный вход с одного аккаунта. В дереве уже есть CraftBukkit-
  `processLogin` (кикает старых одноимённых), но он смотрит только в
  `playerEntityList` - уже вошедших. Два гонящихся логина одного аккаунта оба
  проходят `attemptLogin` (список ещё пуст) и оба входят -> два EntityPlayerMP на
  аккаунт. Фикс - реестр логинов в процессе: в SCM `ConcurrentHashMap`
  name(lowercase)->ts; `attemptLogin` делает `putIfAbsent`, второй логин в пределах
  15 с кикается («You logged in from another location» - то же сообщение, что в
  processLogin); записи старше 15 с считаются протухшими (клиент умер между
  attempt и join) и перезаписываются - после краша никто не блокируется надолго;
  `playerLoggedIn` снимает запись при полном входе. Все три точки - существующие
  хунки патча (surgery '+'-строк), тест полного применения к базе: exit 0, без
  .rej, скобки 253/253, маркеры 4/4.
- **#182** «Полумёртвые» мобы. Ванильный конвейер смерти срабатывает только на
  точном равенстве `deathTime == 20` (`onDeathUpdate`), а `readEntityFromNBT`
  читает `DeathTime` как есть: моб, засейвленный посреди анимации смерти (краш/
  рестарт внутри 20-тиков), грузится с `deathTime >= 20`, равенство больше никогда
  не наступает -> вечная заморозка на 0 HP, убить нельзя. Фикс - кламп на загрузке:
  `Math.min(getShort("DeathTime"), 19)`, анимация проигрывается один раз. Балансер
  ентитей UC в нашем дереве отсутствует, поэтому путь загрузки - единственный
  источник полумёртвых. Применение: без fuzz, скобки 395/395.
- **#187** Дюп через рамки. В 1.7.10 рамки - `EntityItemFrame extends EntityHanging`
  (не TE!): `func_146065_b` читает отображаемый предмет из DataWatcher и дропает
  копию, а очистка осталась у вызывающего (`attackEntityFrom`), а `onBroken` не
  чистит вовсе -> два триггера в один тик (ЛКМ + поршень) = два дропа одного
  предмета. Референс найден на GitHub (GTNewHorizons/Hodgepodge,
  `MixinEntityItemFrame_FixDupe` - стоит и в стеке пользователя): тот же приём -
  очистка сразу после чтения. Наш порт: `setDisplayedItem(null)` немедленно после
  чтения (`!isRemote`; локальная копия уже в дропе - ничего не теряется),
  идемпотентен с миксином Hodgepodge (ядро должно быть самодостаточным).
  Применение: наш хунк fuzz 1 (якорь уникален - позиция гарантирована), fuzz 3
  хвостового хунка - предсуществующий (тот же в версии HEAD), скобки 39/39.
- **#196** Двойная популяция чанков - **вердикт «кода не нужно» (анализ)**.
  `AsynchronousExecutor` (взят с GitHub из CrucibleMC/Crucible - тот же Forge, что
  в базе): `add()` дедуплицирует задачи по `(world, x, z)` (`tasks.get(parameter)`),
  `getSkipQueue` ждёт уже стоящую задачу (`task.get()`), а не грузит заново;
  очередь - только для уже сгенерированных чанков; путь генерации
  (`originalLoadChunk`) - серверный поток. Двойная популяция структурно
  исключена; фикс UC - для их off-heap chunk-движка (#173/#177). Гард
  `loadingChunks` остаётся диагностическим предупреждением.
- **#197** NPE очереди загрузки чанков - **портировано в v73 (усиление)**. UC разделил свою
  многопоточную очередь по мирам; очередь Forge - единый статический
  `AsynchronousExecutor`, но каждая задача несёт свои `(world, provider, loader)`.
  Остаточный риск: задача для мира W отрабатывает стадии 2/3 после выгрузки W -
  `finish()` без `try/catch`, NPE уходит прямо в поток сервера. Разделение
  per-world executor ОТКЛОНЕНО: core-потоки пула живут вечно, ключ World -
  сильная ссылка -> утечки потоков/памяти при выгрузках измерений. Вместо него -
  гард живости мира в `ChunkIOProvider` (после `loadEntities`, до остальной
  работы стадии): `queuedChunk.world == null || isRemote` -> `return`. База
  получена раундом 3 гейта (ChunkIOProvider, sha256 сверен; поле `nbytes` в
  аннотации оказалось числом сжатых, а не исходных байт - на целостность не
  влияет). Верификация: собственный 0-fuzz аплицатор и `patch -F5` дают
  идентичный файл, применение exit 0, скобки 16/16.
- Верификация: check-patches 408/1710/0; применение SCM к базе - exit 0, маркеры
  4/4, скобки 253/253; ELB/EIF - exit 0, области прочитаны глазами; WorldServer -
  surgery только '+'-строк (контекст не тронут -> применение гарантировано),
  дельта скобок +1/+1.

## Блок C. Рантайм и производительность

### C.1. Оживить WatchdogThread
Класс `org.spigotmc.WatchdogThread` в сборке никогда не запускается (проверено в v11).
Включить: таймаут из `spigot.yml` (default 60 с), дамп всех потоков в `crash-reports/`
при зависании тика, опциональный рестарт (`watchdog.restart: false` по умолчанию).
Это главный инструмент диагностики «сервер висит» на продакшене. **Приоритет.**
Effort: S · Risk: средний (рестарт по умолчанию выключен).

**Статус (v80):** закрыта. Уточнение: `WatchdogThread` на самом деле **запускается** -
привязан через `SpigotConfig.init()` -> `WatchdogThread.doStart(timeout, restartOnCrash)`, а
`WatchdogThread.tick()` вызывается каждый тик сервера (`MinecraftServer`), поэтому отметка
«никогда не запускается (проверено в v11)» устарела. Таймаут по умолчанию - **90 с**
(`settings.timeout-time`, а не 60), предупреждение на 1/3 таймаута. При зависании в консоль
и `latest.log` уже пишутся инфо о мирах, текущий пакет/игрок, стек серверного потока и
**полный дамп всех потоков** (`dumpAllThreads`); опционально - дампы чанков/кучи в
`crash-reports/`. Аврорестарт - `settings.restart-on-crash`: по умолчанию **false** с v81
(запрос владельца: при зависании вотчдог по-прежнему пишет все дампы, но не перезапускает
сервер; включаешь явным `true`). Скрипт рестарта - `settings.restart-script` (на Windows
дефолтный `./start.sh` не подходит - укажи свой ServerWrapper/bat). Заодно в сообщении о
зависании мёртвая ссылка на трекер Thermos заменена на issues HaswellCore. Это изменение
закрывает основную цель C.1, которой не хватало: новый
конфиг `cauldron_logging_dumpThreadsOnDeadlock` (по умолчанию **true**) пишет полный дамп
потоков ещё и в отдельный файл `crash-reports/watchdog-threads-<timestamp>-server.txt`,
который переживает ротацию `latest.log` (перезаписывается при рестарте) и удобен для
приложения к баг-репорту. Запись обёрнута в `try/catch(Throwable)` и идёт до рестарта, так
что сбой записи (нет каталога/места на диске) не мешает авто-рестарту.

### C.2. Crash-репорты по-человечески
`CraftCrashReport` + патч `CrashReport.java` уже есть: добавить брендинг HaswellCore,
список модов/плагинов и их версии, JVM/ОС/флаги, ротацию файлов, ссылку на трекер
вместо мёртвых ссылок Thermos. Effort: S · Risk: нет.
**Статус (v79):** закрыта самая ценная часть. В патч `CrashReport.java` (секции, которые
реально печатаются через `addCrashSectionCallable`) добавлена секция **«Forge Mods»** -
список FML-модов с версиями через `Loader.instance().getModList()` (тот же проверенный
паттерн, что у `/haswellcore mods` в `HaswellCoreCommand.getModList`), обёрнут в
`try/catch(Throwable)`: если краш happened до инициализации Loader, секция деградирует
в однострочку «unavailable», а не роняет сам отчёт. На модовом сервере виновник почти
всегда мод, а прежние секции перечисляли только Bukkit-плагины. Заодно секции
«Plugins»/«Disabled Plugins» теперь показывают версии (`name@version`) и исправлен баг
двойного разделителя-запятой, когда в списке встречался выключенный плагин.
Ротация файлов crash-report закрыта в v84: конфиг `cauldron_logging_maxCrashReports`
(default 200, ≤0 - выключено) - на старте сервера подрезает самые старые `crash-*.txt`
до лимита; дампы `watchdog-*.txt` не трогаются. Ссылка на трекер закрыта
в v81: мёртвая ссылка Thermos была в сообщении вотчдога о зависании (заменена на
issues HaswellCore), в краш-пути её не оказалось. JVM-секция добавлена в v82:
java.version/vendor, java.vm.name/version и max/total/free память одной строкой,
обёрнута в try/catch(Throwable) - как остальные секции, при сбое деградирует в
«unavailable: ...» и не ломает отчёт.
**Дополнение (v95):** в crash-report добавлена секция JVM Arguments и ссылка на актуальный
HaswellCore issue tracker. JVM-флаги проходят через `JvmArgumentRedactor`: значения
с чувствительными маркерами (`password`, `token`, `secret`, `auth` и др.) скрываются;
эвристика не является абсолютной гарантией, поэтому отчёт всё равно нужно проверить
перед публикацией. JVM/OS-секция, плагины/моды с версиями и ротация теперь покрывают
запланированный C.2.

### C.3. Оптимизации чанков и сущностей
Исследование + замеры: range активации сущностей, троттлинг chunk-генерации,
кэш I/O регионов. Любой патч — только с замерами до/после в `docs/performance.md`.
Effort: M · Risk: средний.

### C.4. Timings: команда и документация
Проверить доступность команды таймингов в сборке (класс `co.aikar.timings` есть),
добавить RU-раздел в `docs/performance.md` с примером разбора paste-отчёта.
Effort: XS · Risk: нет.
**Реализация:** `/timings` регистрируется в `SimpleCommandMap` как
`co.aikar.timings.TimingsCommand`. Linux RU smoke запускает команду после старта и
проверяет заголовок `Timings V.2`, не включая сбор и не отправляя paste. В `docs/performance.md`
добавлены последовательность сбора, ограничения метрик и пример расчёта по `count` /
`totalTime`; отдельно предупреждается, что текущий экспортёр отправляет чувствительные
поля на внешний endpoint по незашифрованному HTTP.

### C.5. Affinity locking: маска ядер и Windows
Сейчас `affinityLocking` захватывает одно ядро через OpenHFT. Добавить конфиг
маски/списка ядер и заметку про Windows (OpenHFT affinity в основном Unix;
для Windows — `start /affinity` или taskset-аналог). Effort: S · Risk: низкий.

### C.6. Опциональная bStats
Заменить удалённый мёртвый Metrics (v11) на opt-in bStats: по умолчанию выключено,
включается ключом в `HaswellCore.yml`. Статистика без слежки. Effort: S · Risk: нет.

## 

### C.7. Направление оптимизации сервера (ждёт решения владельца)
Владелец хочет «оптимизировать настройки сервера», но пока не определился с направлением.
Предлагаемые трассы после замера реального мира (timings + профиль): (1) TPS-стабильность
(chunk/entity-оптимизации из C.3), (2) память (метаспейс/GC-флаги в `start.bat`), (3) трафик
(`maxChunkSendsPerTick`/`chunkCompressionLevel` из HaswellCore.yml). Начинать с профиля, а не
с гадания: сначала `/timings paste`, потом точечные ключи под узкое место.

### C.8. Snooper: физическое удаление ключа из старых server.properties
С v17 поток `PlayerUsageSnooper` отключён в коде, а новые `server.properties` генерируются
без ключа `snooper-enabled`. Для УЖЕ существующих файлов ключ остаётся (инертный): его
удаление требует проверенного хунка против ванильного `PropertyManager.setupDefaults`,
которого нет в локальных патчах — сделать отдельной пилотной правкой с проверкой в CI.

Блок D. Эксплуатация и бэкапы

### D.1. Бэкапы по расписанию + restore
К скриптам v11 (`scripts/backup-world.sh/.bat`) добавить: `restore-world.sh` (с
проверкой архива и бэкапом текущего мира перед заменой) и примеры cron/Планировщика
Windows. Effort: S · Risk: нет.

### D.2. Docker-образ
`docker/Dockerfile`: Java 8 (temurin), том для `/data`, healthcheck по баннеру «Done»,
entrypoint с `nogui`. Для хостингов без Windows и для локальных экспериментов.
Effort: S · Risk: низкий.

### D.3. Готовые стартовые скрипты
`start.bat`/`start.sh` в репозитории с правильным порядком classpath под GravitLauncher
(authlib первым, затем server jar, затем ServerWrapper) и `-Dhaswellcore.language`,
чтобы админу не надо было собирать команду руками из docs. Effort: XS · Risk: нет.

### D.4. Мониторинг-хуки
Раз в N минут логировать TPS/память/онлайн в отдельный файл + опциональный webhook
(PingMC-совместимый формат) для внешних мониторингов. Effort: S · Risk: нет.

## Блок E. Безопасность и совместимость

### E.1. Расследование вход-потока
Жёсткого rate-limiting на неудачные auth-проверки в 1.7.10 нет. Задача: аудит
`NetworkManager`/authlib-пути, опциональный лог IP и лимит подключений на IP
(патч-кандидат, сначала исследование и документ). Effort: S · Risk: средний.

### E.2. BungeeCord: аудит и документация
В дереве есть `net.md_5.bungee.api` и упоминание bungeecord-адресов в таймингах.
Задача: проверить рабочий путь ip-forward, написать RU-раздел в docs, вынести
ключи в `HaswellCore.yml` (сейчас спрятаны в legacy-настройках). Effort: S · Risk: низкий.

### E.3. Лицензионный аудит
Файл `THIRD_PARTY_LICENSES`: GPL-заголовки Forge/Thermos/Crucible, лицензии
зависимостей (jline 2.6, JANSI, OpenHFT, gson, netty…). Юридическая чистота
форка и честная атрибуция. Effort: S · Risk: нет.

### E.4. RFB / launchwrapper — на hold
Обновления загрузочных библиотек не выполняются без отдельного согласования
(авторизация GravitLauncher v5.4.5). Пункт остаётся в списке только как напоминание.

## Блок F. Код и сборка

### F.1. Тестовые моды и плагин для CI (остаток п. 6.4)
Каталог `mods-test/`: 2–3 простых мода + тестовый плагин; CI собирает сервер с ними
и гоняет смоук-тест (загрузка модов, `/haswellcore`, команды). Ловит регрессии FML-слоя,
которые «голый» смоук не видит. Effort: M · Risk: нет.

### F.2. Lint и чистка deprecated
Включить `-Xlint:deprecation,unchecked` в cauldron-сборке, разобрать отчёты точечно
(jline 2.6 легаси, но живой — не трогать). Effort: S · Risk: нет.
**Статус (v85):** флаги включены только в генерируемом проекте `:eclipse:cauldron`; lint-отчёт —
10 deprecation, 0 unchecked. Это legacy API: FML `ProgressManager`/`ProgressBar`, Bukkit
`CreatureType`/`Fish`/`Door`, старое событие чата и painting-события для совместимости.
Вызовы оставлены намеренно; jline 2.6 не менялся, `-Werror` и blanket-suppressions не добавлялись.
CI печатает полный список предупреждений. Отдельно Actions сообщает о принудительном переходе
нескольких Node 20 actions на Node 24 — это предупреждение рантайма Actions, не javac.

### F.3. Чистка buildSrc
Удалить мёртвые задачи/классы (часть уже удалена при ребрендинге), убрать дубли
констант путей, зафиксировать версии ForgeGradle-плагина в version catalog.
Effort: S · Risk: низкий.
**Результат:** удалён `MakeTrueSources` (не зарегистрирован и не вызывался; поиск по
репозиторию находил только его декларацию) и 33 неиспользуемые константы путей из
`DevConstants` (ни одна ссылка не осталась); среди оставшихся 54 значений дубликатов нет.
Версия ForgeGradle `1.2-1.1.1` теперь закреплена в `gradle/libs.versions.toml`, импортируется
в buildSrc; лишняя root buildscript-зависимость с версией `1.2-1.1.0` удалена.

### F.4. Консоль: история и completion
jline уже подключён: добавить сохранение истории команд между сессиями и tab-completion
для `/haswellcore`-подкоманд. Effort: XS · Risk: нет.

## Блок G. Документация и сообщество

### G.1. Русская вики владельца сервера
Собрать `docs/ru-wiki.md` (или разделы): установка, первый запуск, конфиги,
локализация, производительность, GravitLauncher, бэкапы, troubleshooting — ссылки
на существующие доки + недостающие разделы. Effort: S · Risk: нет.
**Статус (v83):** закрыта. `docs/ru-wiki.md` собран как hub: 10 разделов (установка,
конфиги, консоль/локализация, производительность, GravitLauncher, GTNH-стек, диагностика
логов/крашей, бэкапы, troubleshooting-чеклист, прочие доки); каждый раздел - короткий ответ
+ ссылка на подробный док; недостающие разделы (бэкапы, чеклист) написаны с нуля.

### G.2. Структурированный changelog релизов
Текущий авто-чейнджлог — список коммитов. Добавить группировку по префиксам
(feat/fix/docs/ci) в тело релиза на русском; префиксы зашить в чек-лист PR (A.7).
Effort: XS · Risk: нет.
**Статус:** `scripts/generate-release-changelog.py` группирует коммиты в релизе по типу
(`feat` — новые возможности, `fix` — исправления, `docs` — документация, `ci` — сборка/CI);
непрефиксованные коммиты идут в «Прочее». Кликабельные хеши сохранены, список ограничен
60 строками с compare-ссылкой для остатка. PR-шаблон добавляет требование к префиксу.

### G.3. RU-индекс в README
Раздел «Документация» в README со ссылками на все доки (RU в приоритете),
чтобы новая точка входа в репозиторий вела человека, а не в архив коммитов.
Effort: XS · Risk: нет.
**Статус (v83):** закрыта. В README добавлена секция «Документация»: RU-индекс с точкой
входа `docs/ru-wiki.md` и ссылками на все ключевые доки; repo-ссылки остались в
«Полезные ссылки».

## Сводка приоритетов

| очередь | пункты | почему |
|---|---|---|
| v12 | A.1 (теги), A.3 (RU-смоук), B.2 (справочник конфигов) | закрывает видимую проблему пользователя + защищает v11 |
| v13 | A.2 (Windows-смоук), C.1 (watchdog), D.1 (restore-скрипт) | платформа пользователя и продакшен-диагностика |
| v14 | B.1 (миграция spigot.yml), F.1 (mods-test), A.5 (кэш сборки) | большие, но безопасные с миграцией/замерами |
| по мере сил | остальные | каждый пункт автономен и не блокирует другие |