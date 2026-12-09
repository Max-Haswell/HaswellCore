# Моды на UniMixins (GTNH-стек) на HaswellCore: UniMixins, GTNHLib, Hodgepodge

Английская версия: [mixins-gtnh.md](mixins-gtnh.md).

HaswellCore не вмешивается в mixin-стек: ядро не добавляет исключений загрузчика для
`org.spongepowered.asm.*`, не трогает цепочку твикеров FML и не фильтрует список модов.
Поэтому GTNH-моды запускаются на ядре так же, как на ванильной Forge 1614. Ниже — правила
установки, которые действительно влияют на работоспособность, и что смотреть в логе.

## Правила установки (важнее всего)

1. **`+unimixins-all-1.7.10-0.3.2.jar` кладите в `mods/` под именем, которое начинается
   с `+`.** Сам UniMixins требует, чтобы его jar встречался в алфавитной сортировке
   первым (моды с mixin не должны обнаруживаться позже загрузчика). Если после переименования
   jar что-то сломалось — префикс можно заменить на `!`.
   **Если сервер запускается через ServerWrapper (GravitLauncher) и плюс слетает:** имена
   файлов в `libraries/`/`mods/` обходят `UnsafeFilenameComparator`, и тогда UniMixins
   может обнаружиться позже мода с mixin — переименуйте jar в `!unimixins-all-1.7.10-0.3.2.jar`
   (восклицательный знак сортируется раньше всех).
2. **Не кладите рядом другие загрузчики mixin**: отдельные `gtnhmixins`, `spongemixins`,
   `mixinbooterlegacy`, `grimoire`, `gasstation` вместе с `unimixins-all` дают дубликаты
   mod-источников и краш при старте. `unimixins-all` уже содержит их внутри.
3. **Hodgepodge, Angelica, ArchaicFix и прочие GTNH-моды зависят от UniMixins** — им нужен
   именно `unimixins-all` (или набор модулей), а не отдельный старый загрузчик.
   Hodgepodge 2.7.x официально требует UniMixins 0.1.14+ и GTNHLib 0.2.2+; версия 0.3.2
   перекрывает оба требования.
4. **GTNHLib 0.12.13** — обычная библиотека-мод; ставится в `mods/` вместе с остальными,
   отдельной настройки не требует. Держите его и UniMixins из одного поколения сборок
   (0.3.2 ↔ 0.12.x), как в GTNH-пакетах.
5. Клиентская часть: если у мода есть клиентская сторона (Angelica и т.п.), на клиенте
   должна быть та же пара `+unimixins-all` + мод; иначе FML честно кикнет на handshake
   (строка «Client attempting to join with N mods» показывает только число модов —
   полный список клиентских модов включается в `HaswellCore.yml`:
   `thermos.logging.clientModList: true`).
6. **lwjgl3ify на выделенном сервере не нужен и не должен лежать в `mods/`** — это
   клиентская прослойка (Java 17 + LWJGL 3). HaswellCore подхватывает его рефлексивно,
   только если мод реально присутствует; на сервере его отсутствие — норма, а не ошибка.

## Что смотреть в логе при первом запуске с этими модами

* `Forge Mod Loader определил N модов для загрузки` — N вырос на UniMixins (он отдаёт
  несколько mod-источников: `unimixins`, `unimixins-mixin`, `unimixins-compat`,
  `mixingasm`, `spongemixins`, `mixinbooterlegacy`, `gtnhmixins`, `mixinextras`);
* отсутствие `Duplicate mods` / `Failed to discover` — если появились, рядом лежит
  второй mixin-загрузчик (правило 2);
* отсутствие строк про `org.spongepowered.asm` в блоках загрузчика HaswellCore — ядро их
  не трогает;
* отсутствие «Attempted to load class … for invalid side SERVER» (SideTransformer) — это
  классический краш «клиентского» кода мода на выделенном сервере; Hodgepodge его не
  даёт (он server-safe), а вот случайный клиентский мод из `mods/` — даёт. Виновника
  ищите по стектрейсу, а не по имени обфусцированного класса;
* вход игрока: блок LoaderFix молчит (по умолчанию, строка «LoaderFix: …» появляется
  только при видимых признаках Gravit-инсталляции — при ServerWrapper она есть и это
  штатно; на вход игрока не влияет);
* твикеры UniMixins/Hodgepodge стартуют в общем порядке FML — ядро твикер-цепочку
  не фильтрует, lwjgl3ify-трансформеры (com.sun/javax/…) включаются только при наличии
  самого lwjgl3ify.

## Что ядро делает и чего не делает

* Исключения загрузчика HaswellCore касаются только `pro.gravit.*` и
  `org.apache.logging.log4j.*` — mixin-классы трансформируются штатно;
* цепочка твикеров FML (`ServerLaunchWrapper`) не фильтруется: твикеры UniMixins и
  coremod'ы идут в общем порядке;
* `HaswellCoreProtection` (API зондов WorldGuard) выключен по умолчанию и к mixin-стеку
  отношения не имеет;
* если mod-модуль использует mixin-форк SpongePowered/Fabric/GTNH **без** модуля
  `compat` UniMixins, Forge может не обнаружить его — тогда по документации UniMixins
  нужен флаг `-Dunimixins.compat.hackClasspathModDiscovery=true`; на связке
  `+unimixins-all` + GTNH-моды это обычно не требуется.
* на Java 9+ Mixin-пак может упасть с `VerifyError: Expecting a stackmap frame at branch
  target N` - проход с только `COMPUTE_MAXS` оставляет устаревшие StackMapTable, и split
  верификатор отвергает класс (на Java 8 этого нет: её верификатор откатывается к
  type-inference). Лечится трансформером `haswell.asm.frameSafety`, который по умолчанию
  **выключен**; подробности, цена включения и происхождение -
  [asm-frame-safety.ru.md](asm-frame-safety.ru.md).
## Краш на v60 с Hodgepodge 2.8.19 — исправлено в v61

Что происходило (лог с сервера): при загрузке мира миксин Hodgepodge
`MixinRegionFile_FastChunkCompression` (`mixins.hodgepodge.early.json`) падал с
`InvalidInjectionException: @Redirect ctor invocation was not found in
RegionFile::func_76710_b` — его `@Redirect(at=@At(value="NEW",
target="Ljava/util/zip/DeflaterOutputStream;"))` ожидает ванильный одноаргументный
вызов `new DeflaterOutputStream(OutputStream)`, а патч ядра #177 заменил его на
двухаргументный `new DeflaterOutputStream(OutputStream, Deflater)`. Трансформация
класса `RegionFile` срывалась, и при первой же загрузке чанка возникал
`NoClassDefFoundError` — это и был краш.

Что изменилось в v61: в `getChunkDataOutputStream` теперь всегда ровно один
одноаргументный `NEW DeflaterOutputStream` (мишень миксина). Если Hodgepodge
присутствует (`ReusableChunkDeflaterOutputStream` виден в classloader), выполняется
эта ветка и пулинг дефлятора отдаётся Hodgepodge; без Hodgepodge работает наш
`ThreadLocal<Deflater>`-пулинг через хелпер `haswellPooledDeflaterStream` —
двухаргументный вызов конструктора живёт в отдельном методе, и миксин его не видит.

Результат повторного теста (v61, подтверждено логом сервера от 2026-12-04):
* нет `InvalidInjectionException` и `Mixin apply for mod hodgepodge_2 failed`;
* нет `NoClassDefFoundError: net/minecraft/world/chunk/storage/RegionFile`;
* сервер доходит до «Готово (1,552с)», игрок заходит, мир выгружается и сохраняется
  без ошибок. Hodgepodge 2.8.19 + GTNHLib 0.12.14 + UniMixins 0.3.2 работают.

## Сообщения консоли GTNH-стека на HaswellCore: причины и статусы

Разбор каждой строки, которую видно при запуске с `+unimixins-all` + GTNHLib +
Hodgepodge. Статусы честные: что исправлено в ядре, что — безвредная косметика
третьих сторон, а что исправляется только апстримом.

### Исправлено в ядре

* `SLF4J: Failed to load class "org.slf4j.impl.StaticLoggerBinder"` (×3 строки) —
  **исправлено в v62**. Причина: ServerWrapper использует slf4j-api, но биндинг
  отсутствует (в самом slf4j-api-артефакте классов `org/slf4j/impl` нет, а fat-jar
  ServerWrapper намеренно исключает `org/slf4j/**`). Без биндинга все slf4j-вызовы
  обёртки и её библиотек молча отбрасывались. HaswellCore работает на
  том же classpath (`java -cp ServerWrapper.jar:HaswellCore-...jar`), поэтому ядро
  с v62 поставляет собственный биндинг `org.slf4j.impl.StaticLoggerBinder`
  (по образцу официального биндинга slf4j-jdk14), который направляет slf4j-лог
  в java.util.logging. Предупреждение исчезает, логи обёртки больше не теряются.

### Безвредная косметика третьих сторон (исправлена локально там, где это возможно)

* `[ERROR] MixinBootstrap.doInit() called during a tweak constructor!` — эвристика
  самого Mixin (MixinServiceLaunchWrapper.init): `findInStackTrace` возвращает 0 для
  любого потока, не названного `main`, а условие `0 < 4` пишет ERROR. GravitLauncher
  вызывает сервер из своего рабочего потока, поэтому строка появлялась при каждом
  старте (тот же ERROR виден и в dev-запусках ванильной Forge с потоком
  `Client thread`). Инициализация при этом полностью штатная (см. строки
  `SpongePowered MIXIN Subsystem ...` и `Initialised Mixin FML Remapper Adapter`
  сразу после). **Исправлено по-настоящему с v66:** RFB спроектирован под запуск в
  потоке `main` - в его `Launch.java` вызов `rfb$realLaunch` держится на строке 35 с
  прямым комментарием «Hack for mixin line-number-based stacktrace detection, the
  line number of the realLaunch() call has to be less than 132» (Launch.java:31-35).
  RFB-плагин HaswellCore в `onConstruction` (выполняется внутри `rfb$realLaunch` до
  цикла установки твикеров, Launch.java:197) переименовывает поток запуска в `main`,
  и эвристика работает как задумано: `35 >= 4` - ERROR не пишется; `35 <= 132` -
  стартовая фаза Mixin остаётся `PREINIT`, ровно как и раньше (0 тоже даёт
  `PREINIT`), поведение Mixin не меняется вообще. Рисков нет: единственная проверка
  имени потока во всём стеке (UniMixins, RFB, ServerWrapper, Forge, Bukkit) - и есть
  эта эвристика. `ConsoleNoiseFilter` (v65) сохранён как страховка на случай
  экзотических лаунчеров; в нормальном старте он теперь ничего не отсекает.
  Текст issue подготовлен в
  [docs/HANDOFF-upstream-issues.md](HANDOFF-upstream-issues.md) (у агента нет прав
  публиковать issue в чужих репозиториях; апстрим-фикс всё равно желателен - он
  починит эвристику для всех лаунчеров, а не только для HaswellCore).
* `Thermos/Bukkit detected; This is an unsupported configuration` + `Using
  org.bukkit.craftbukkit.v1_7_R4.CraftServer for CraftServer Package` —
  HodgepodgeCore в конструкторе пробует `Launch.classLoader.getClassBytes("org.bukkit.World")`
  и при успехе печатает четырёхстрочный баннер «unsupported configuration». Для
  HaswellCore это гарантированная ложная тревога: ядро и есть Bukkit/Forge-гибрид
  (проба никогда не вернёт null), отключки в конфиге Hodgepodge нет, а сам
  Hodgepodge содержит выделенные Thermos/Bukkit-миксины (`MixinWorldServer_SimulationDistanceThermosFix`,
  `MixinWorld_BukkitSpawnReason`, `MixinChunkProviderServer_EntityGuard_Bukkit`,
  `ThermosFurnaceSledgeHammer`) - то есть гибриды он по факту поддерживает.
  Показанный класс CraftServer верный для ядра (`v1_7_R4`), конфиг трогать не нужно.
  **Исправлено по-настоящему с v66:** RFB-трансформер `HodgepodgeBukkitProbeTransformer`
  при загрузке класса переписывает пробу в байткоде конструктора `HodgepodgeCore` на
  константу `null` (GETSTATIC + LDC + INVOKEVIRTUAL -> ACONST_NULL; чистый
  стек-эффект тот же, локальные переменные и ветвления не трогаются), поэтому блок
  баннера физически недостижим - при любом тексте сообщений и любой конфигурации. Вторая
  проба в том же конструкторе (детект CoFH) не затрагивается: совпадение проверяется
  по имени класса, полю `Launch.classLoader` и строке `"org.bukkit.World"`. Если
  апстрим перестроит пробующий код, трансформер молча пропустит класс - и останется
  страховка `ConsoleNoiseFilter` (v65, только уровень консоли; в `logs/latest.log`
  строки пишутся в любом случае). При срабатывании трансформера в лог печатается
  INFO-строка «[HaswellCore] Patched HodgepodgeCore's org.bukkit.World probe; its
  constructor will skip the false-positive Bukkit warning branch.» Она подтверждает
  переписывание именно этой пробы, но не исключает предупреждения из других классов
  или classloader. Если Bukkit-предупреждение осталось, сначала нужно установить его
  logger/source и точный текст; фильтр нельзя расширять наугад. ConsoleNoiseFilter
  по-прежнему не трогает строки с тегом «[HaswellCore]». Текст issue
  подготовлен в [docs/HANDOFF-upstream-issues.md](HANDOFF-upstream-issues.md)
  (Issue 4 - у агента нет прав публиковать issue в чужих репозиториях).
* `Duplicate tweaker class org.spongepowered.asm.launch.MixinTweaker` (×2) —
  TweakClass объявлен в манифестах всех трёх jar стека (unimixins, GTNHLib,
  Hodgepodge) — так сделано апстримом, чтобы каждый jar работал и по отдельности.
  Раньше каждое такое объявление попадало в очередь `TweakClasses` launchwrapper
  через `FMLTweaker.injectCascadingTweak` обычным `add()`, поэтому класс ставился
  в очередь трижды, а RFB (RetroFuturaBootstrap), дедуплицируя твикеры, писал
  предупреждение о каждом дубкате. Ядро теперь ставит каждый уникальный твикер в
  очередь один раз (патч `FMLTweaker.java.patch`: `injectCascadingTweak` добавляет
  только если класс ещё не в очереди), поэтому MixinTweaker ставится и
  конструируется один раз (`+unimixins` первый), и предупреждение исчезло.
* `@Mixin target net/minecraftforge/common/ForgeVersion$1 was not found` —
  Hodgepodge-миксин `MixinForgeVersion_FixUpdateCheck` чинит URL проверки
  обновлений Forge (http -> https), подменяя аргумент `new URL(String)` внутри
  анонимного потока `ForgeVersion$1`. Раньше патч `ForgeVersion.java.patch`
  удалял этот анонимный класс целиком (проверка обновлений не нужна: домен
  files.minecraftforge.net мёртв уже несколько лет), и миксин не находил цель,
  печатая два WARN-строки «цель не найдена, пропущено». Теперь патч оставляет
  сам анонимный класс `ForgeVersion$1` и вызов `new URL(String)` внутри его
  `run()`, но делает проверку no-op: поток не запускается (`.start()` убран),
  запрос к мёртвому домену никогда не выполняется, а статус сразу ставится
  `UP_TO_DATE`. Миксин Hodgepodge применяется штатно, WARN-строки исчезли,
  проверка обновлений по-прежнему отключена.
* `[ERROR] Unable to find team for player <uuid> (<name>)` — GTNHLib при входе
  игрока вызывает `getOrCreateTeam`, а тот внутри сначала делает `getTeamByPlayer`,
  который на штатном пути «у игрока ещё нет команды» (первый вход) пишет ERROR и
  возвращает null; затем команда создаётся и синхронизация проходит нормально.
  Это баг уровня логирования в GTNHLib (nullable-запрос не должен логировать
  ERROR): у игрока команда есть, вход проходит штатно, потери данных нет.
  **С v78 ядро подавляет это сообщение на консольном слое** (`ConsoleNoiseFilter`,
  HANDOFF Issue 2) - в консоли/wrapper-логе его больше нет; `logs/latest.log`
  строку по-прежнему получает (полная диагностика). Текст issue - в том же файле.
* `Этот мир был сохранён модом ... версия X, а теперь версия Y` — штатный INFO о
  несовпадении версий после обновления ядра/мода.
* `SLF4J`-строки до обновления ядра до v62 — см. выше; после v62 исчезли.

### Что ядро меняет в идентификации (шаг за шагом, без потери совместимости)

HaswellCore — форк Crucible, Crucible — форк Thermos; строки идентификации ядра
постепенно переводятся на HaswellCore, при этом классы-шимы (`thermos.*`,
`org.bukkit.*`) и старые манифест-атрибуты сохраняются: по ним работают старые
моды и плагины (например, GTNHLib по `thermos.ThermosRemapper` включает
command-wrapper для brigadier-команд — это фича, а не баг, и её отключение
сломало бы команды gtnhlib). С v62: атрибуты манифеста `HaswellCore-*` дублируют
легаси-атрибуты `Thermos-*` (новый код должен читать HaswellCore-*), а вывод
`[Thermos]` в конфиг-классе заменён на `[HaswellCore]`.
