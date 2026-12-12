# Ревью форка RealSilverMoon/Crucible

Аудит выполнен 12 декабря 2026 года. Репозиторий
[RealSilverMoon/Crucible](https://github.com/RealSilverMoon/Crucible) — форк CrucibleMC; default-ветка
`staging` (`b4eb26f33e2f`) отстаёт от текущего `CrucibleMC/Crucible/staging` на 46 коммитов и не
имеет уникальных коммитов. Ветки `bs` и `perf/world-save` тоже не опережают upstream: соответственно
0/46 и 0/44 коммита. Более того, базовый для HaswellCore коммит
[`cd1de3d`](https://github.com/CrucibleMC/Crucible/commit/cd1de3dcd8131c5d813ee86f1a502ed9270daca0)
сейчас совпадает с upstream `staging` и находится на 46 коммитов впереди default-ветки форка.

## Полезные идеи, уже присутствующие в HaswellCore

### Сохранение миров без блокирующего `flush()` и O(1) LRU кэша

Ветка [`perf/world-save`](https://github.com/RealSilverMoon/Crucible/tree/perf/world-save) стала
основой влитого upstream [PR #196](https://github.com/CrucibleMC/Crucible/pull/196): его три коммита
сократили работу при автосохранении и заменили полную очистку кэша region-файлов удалением одной
самой старой записи за O(1), с использованием заданного размера кэша. В HaswellCore это уже есть:

* `patches/net/minecraft/server/MinecraftServer.java.patch` сохраняет чанки через `saveAllChunks`,
  но не вызывает блокирующий `worldserver.flush()` в `saveAllWorlds`;
* `patches/net/minecraft/world/chunk/storage/RegionFileCache.java.patch` использует
  access-order `LinkedHashMap`, удаляет старую запись через `deleteOldestReference()` и ограничивает
  кэш конфигом `haswell_chunkCacheSize`.

Переносить PR #196 повторно не нужно.

### Другие найденные изменения

* Обновление fastutil с 8.5.12 до 8.5.18 в ветке `bs` уже соответствует зависимости HaswellCore
  (`8.5.18`).
* Исправление выполнения Forge-команд из RCON в коммите
  [`b4eb26f`](https://github.com/RealSilverMoon/Crucible/commit/b4eb26f33e2fd956e7726de0efd9f15a1d17bd52)
  уже есть в `CraftSimpleCommandMap`: для `RemoteConsoleCommandSender` используется
  `RConConsoleSource.instance`.
* Регистрация mod-команд под namespace владельца, фильтр команд через конфиг и снятие namespace
  перед вызовом Forge command handler уже есть в HaswellCore (`ModCommandNamespace`,
  `CommandRegistrationFilter`, `CraftSimpleCommandMap`). Исправление индекса двоеточия в
  `noFallbackAlias` тоже уже перенесено: строка начинается после `:`.
* Улучшения capture деревьев из [PR #174](https://github.com/CrucibleMC/Crucible/pull/174) и его
  последующих исправлений уже представлены в `WorldChangeHolder`: прокси TileEntity получают мир и
  координаты, snapshot сохраняет flags, а очистка capture переживает ошибку delegate/world update.
  Текущий код HaswellCore дополнительно покрыт regression self-test.
* Поправка `RecurrentComplexTransformer` из ветки форка не требует переноса: соответствующего
  transformer-класса в текущем дереве HaswellCore нет; трансформация Streams записывает только
  максимумы стека, а кадры в HaswellCore обрабатываются отдельным safety transformer.

## Итог

У форка были полезные изменения, особенно оптимизация `world-save`, но они уже вошли в Crucible
upstream до базы HaswellCore. Для этого аудита новых изменений кода не потребовалось.
