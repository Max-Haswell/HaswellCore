# Карта конфигурационных файлов HaswellCore

Какие файлы живут рядом с jar, за что отвечают и что можно править руками.

## Основные файлы

| файл | владелец | назначение |
|---|---|---|
| `HaswellCore.yml` | `io.github.haswellcore.util.config` | главный конфиг: настройки HaswellCore и перенесённые legacy-ключи |
| `inject.properties` | бутстрап | свойства `-D` до старта JVM-ядра: `haswellcore.*` (язык, целостность библиотек, репозитории). Читается и создаётся рядом с серверным JAR; при отсутствии файла там используется существующий файл из текущего каталога. Создаётся при первом запуске **с закомментированным шаблоном** всех ключей и никогда не перезаписывается |
| `server.properties` | vanilla | ванильные настройки сервера |
| `config/forge.cfg` | Forge | общие настройки Forge; комментарии переключаются на русский через `-Dhaswellcore.language=ru` |
| `config/forgeChunkLoading.cfg` | Forge | лимиты chunkloading и кэш выгруженных чанков; комментарии переключаются тем же флагом без изменения значений |
| `eula.txt` | vanilla | acceptance EULA |

## Легаси-файлы (сохраняются для совместимости и fallback)

| файл | владелец | статус |
|---|---|---|
| `spigot.yml` | `org.spigotmc.SpigotConfig` | активные глобальные и world-настройки мигрируют в `HaswellCore.yml` под `spigot.*`; пропущенные в новом разделе значения читаются отсюда |
| `bukkit.yml` | Bukkit-слой | активные Bukkit-настройки мигрируют под `bukkit.*`; алиасы отдельно обрабатываются через `commands.yml`, а `settings.spawn-radius` — через `server.properties` |
| `cauldron.yml` | `net.minecraftforge.cauldron.configuration.CauldronConfig` | активные настройки плагин-класслоадера, world environment, worldgen и despawn мигрируют под `cauldron.legacy.*`; `plugin-settings.allow-reload` связано с `plugin.settings.allowReload` |
| `entities.yml` | `SushchestvoConfig` | **данные** маппинга id сущностей — не редактировать руками |
| `tileentities.yml` | `TileEntityConfig` | **данные** маппинга id тайл-сущностей — не редактировать руками |
| `commands.yml`, `help.yml` | Bukkit-слой | при первом запуске записываются из jar (комментарии-описания сохраняются); русский вариант — флаг `haswellcore.language=ru` |
| `permissions.yml` | — | ядро HaswellCore его **больше не создаёт**. Если положить свой `permissions.yml` рядом с jar, ядро прочитает его и зарегистрирует кастомные разрешения; `bukkit.settings.permissions-file` задаёт имя файла |

`entities.yml`/`tileentities.yml` — это не настройки, а таблицы переименования числовых id для
старых миров: мир хранит id, актуальные на момент сохранения, и эти файлы связывают их с текущими
именами. Ручное редактирование сломает совместимость миров.

## Миграция в HaswellCore.yml

Файл назывался `Haswell.yml` до переименования ядра в HaswellCore (релиз v18): при первом
запуске старый файл **копируется** в `HaswellCore.yml`, сам `Haswell.yml` не удаляется и не
читается. Имена ключей внутри конфига (`haswell_*`) сохранены без изменений.

Активные значения из legacy-файлов копируются только в отсутствующие новые ключи:

- `spigot.yml` → `spigot.settings.*`, `spigot.commands.*`, `spigot.messages.*` и
  `spigot.world-settings.*`;
- `bukkit.yml` → `bukkit.settings.*`, `bukkit.spawn-limits.*`, `bukkit.chunk-gc.period-in-ticks`,
  `bukkit.chunk-gc.load-threshold`, `bukkit.ticks-per.*`, `bukkit.database.*`, `bukkit.worlds.*`
  и `bukkit.world-settings.*`;
- `cauldron.yml` → `cauldron.legacy.plugin-settings.*`, `cauldron.legacy.world-environment-settings.*`,
  `cauldron.legacy.world-settings.*` и `cauldron.legacy.worldgen-*`. Старый ключ
  `plugin-settings.allow-reload` остаётся в legacy-файле и переносится в уже существующее
  `plugin.settings.allowReload`.

После переноса новое значение имеет приоритет, включая `false`, `0`, пустые строки и списки.
Если нового ключа нет, значение по-прежнему берётся из старого файла. Сам мигратор не удаляет
legacy-файлы и скопированные исходные ключи и не записывает HaswellCore overrides обратно;
стандартная логика Bukkit/Spigot по-прежнему может добавлять defaults и обновлять version-метаданные.
`chunk-gc.enabled` и Cauldron `plugin-settings.default.remap-plugin-file` не переносятся, так как
для них не найден активный runtime-потребитель. `aliases` и `settings.spawn-radius` остаются вне
этой миграции и обрабатываются существующими отдельными путями (`commands.yml` и `server.properties`).

`HaswellCore.yml` содержит также прежние группы HaswellCore (`cauldron.settings.*`,
`cauldron.optimization.*`, `cauldron.logging.*`, `haswell.*`, `timings.*`). Перенесённые значения
из `cauldron.yml` размещаются отдельно под `cauldron.legacy.*`, не перезаписывая настройки ядра.
Для проверки опечаток
в обычных полях выводится предупреждение `[HaswellCore] Unknown key(s) in HaswellCore.yml ...`.
Мигрированные legacy-разделы сохраняют исходную вложенную структуру; динамические имена миров,
типов и плагинов с точками остаются цельными ключами карты. Переносится только whitelist настроек,
для которых найден действующий runtime-потребитель.

Описания параметров пишутся на русском или английском по `haswellcore.language`
(см. [localization.md](localization.md)) — русский включается **только явным флагом**.
Заголовки и построчные описания `cauldron.yml`, `entities.yml`, `tileentities.yml` и `spigot.yml`
при `haswellcore.language=ru` тоже локализуются. Уже существующие на диске файлы ядро не удаляет;
язык legacy-заголовков применяется при их обычной генерации или обновлении конфигурации.

## renamed-mods.properties — переименования modId без пересборки

Мир хранит id мода, актуальный на момент сохранения. Когда core-мод переименовывается
(было `Crucible` — стало `HaswellCore`), таблица соответствий вшита в `FMLContainer`. Чтобы
добавить новое переименование без патча FML, создайте рядом с jar файл
`renamed-mods.properties`:

```properties
# oldId=newId, по одной паре на строку
Crucible=HaswellCore
StarayaNova=Novaya
```

Файл объединяется с встроенной таблицей; записи из файла приоритетнее. Если файл нечитаем,
ядро продолжает использовать встроенную таблицу и пишет предупреждение в лог.

## Свойства бутстрапа (inject.properties)

Явные параметры JVM `-D` имеют приоритет над одноимёнными значениями файла; то же правило действует,
если флаг задан через старый префикс `haswell.*` или `crucible.*`, а файл — через `haswellcore.*`.
Современный ключ `haswellcore.*` также не перезаписывается значением старого алиаса.

| ключ | значения | смысл |
|---|---|---|
| `haswellcore.language` | `ru` / `en` | язык консоли и комментариев конфигов HaswellCore/Forge; по умолчанию английский |
| `haswellcore.libraryIntegrity` | `strict` (default) / `warn` | `strict` останавливает запуск при несовпадении контрольной суммы; `warn` оставляет изменённую библиотеку и обновляет `.md5` (например, после патча ServerWrapper). Библиотеки не скачиваются автоматически. |
| `haswellcore.console.langdir` | путь | папка внешних словарей (default `haswellcore-lang/`) |
| `haswellcore.skipLibraryVerification` | `true` | пропустить проверку целостности библиотек (не устанавливает отсутствующие файлы) |
| `haswellcore.skipFixClasspath` | `true` | не чинить `java.class.path` из манифеста |
| `haswellcore.rfb.enabled` | `true` (default) / `false` | цепочка запуска RFB; см. [gravitlauncher.ru.md](gravitlauncher.ru.md) |

Старые ключи `haswell.*` (до переименования v18) продолжают работать: бутстрап зеркалирует
их в `haswellcore.*`, если новые не заданы явно. То же касается `-Dhaswell.language=ru`.
Внешняя папка словарей до переименования `haswell-core-lang/` тоже подхватывается, если
новая `haswellcore-lang/` не создана.

Старые ключи `crucible.*` зеркалятся в `haswellcore.*` автоматически — существующие
`inject.properties` продолжают работать после ребрендинга.
## Кодировка и `file.encoding` (upstream Crucible issue #154)

Java 8 берёт кодировку по умолчанию из локали ОС, а не из настроек сервера. На русском
Windows это `windows-1251`, на английском — `US-ASCII`. Если в параметрах запуска нет
`-Dfile.encoding=UTF-8`, любой код, который читает файл **без явно указанной кодировки**,
получит битые символы:

```java
new FileReader("config.yml")                    // прочитает UTF-8 как windows-1251
new InputStreamReader(in)                       // то же самое
new Scanner(in).useLocale(...)                  // то же самое
```

Что это затрагивает и что нет:

| что | зависит от `file.encoding`? |
|---|---|
| `HaswellCore.yml` и прочие конфиги HaswellCore | **нет** — мапперы всегда читают и пишут UTF-8 явно |
| `server.properties` | **да** — `Properties.load(InputStream)` по спецификации Java всегда ISO-8859-1, так что UTF-8 в значениях уже сейчас читается как mojibake |
| конфиги и данные плагинов/модов | **да** — если плагин не передал кодировку явно |
| `renamed-mods.properties`, `inject.properties` | **да** — зависит от того, какой reader использует загрузчик |

При запуске HaswellCore печатает одно предупреждение, если кодировка не UTF-8:

```
[HaswellCore] WARNING: the JVM default charset is windows-1251, not UTF-8 (sun.jnu.encoding=Cp1251). ...
```

Оно информационное и поведение не меняет. Лечится одним флагом в параметрах запуска:

```
-Dfile.encoding=UTF-8
```

`sun.jnu.encoding` отвечает уже не за содержимое файлов, а за **имена** файлов; на Java 8
его отдельно не выставить из `file.encoding`, поэтому он печатается рядом для диагностики.
На Java 18+ (JEP 400) `file.encoding` по умолчанию уже UTF-8, и предупреждение не печатается.
