# Ревью форка xstmass/Crucible

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `chunkGCGracePeriod_fix` | 110 / 230 | Фикс world-tick уже есть в HaswellCore |
| `dev` | 108 / 230 | Старая ветка с наборами изменений, часть уже разобрана ранее |
| `evernife-dev` | 3 / 232 | NBT/YAML изменения, повтор предыдущего кандидата |
| `evernife-work-old` | — | Compare API не находит общего предка |
| `master` | 10 / 230 | Уникальные изменения в основном относятся к CI |
| `oldCrucible` | — | Compare API не находит общего предка |
| `test-01` | — | Compare API не находит общего предка |
| `tested` | 0 / 232 | Нет уникальных коммитов впереди upstream |
| `v5` | 0 / 228 | Нет уникальных коммитов впереди upstream |

## Проверенные изменения

- Ветка `chunkGCGracePeriod_fix` добавляет в условие тика tile entity вызов
  `CauldronHooks.canTileEntityTick(tileentity, this)` ([коммит
  `0f07ff7a`](https://github.com/xstmass/Crucible/commit/0f07ff7afa12)). Точный guard уже есть в
  `patches/net/minecraft/world/World.java.patch`; это дубликат.
- `evernife-dev` указывает на HEAD `0b3401dd64f4` и повторяет три коммита о SNBT/NBT и YAML
  сериализации ItemStack, уже рассмотренные в
  [ревью juanmuscaria](juanmuscaria-crucible-review.ru.md) и форка Fox2Code. Собственный SNBT-парсер
  и его отдельные вызовы уже есть в HaswellCore; сохранение произвольного NBT в карте
  `ItemStack.serialize()` пока остаётся только условной опцией: оно может менять ожидаемое
  плагинами содержимое YAML.
- Ветка `dev` повторяет старую интеграцию Anti-Xray из коммитов `5780d999`, `0fa6c130` и
  `1eee796e`. Это тот же не завершённый кандидат, что описан в
  [ревью juanmuscaria](juanmuscaria-crucible-review.ru.md): вызовы нужно адаптировать к текущим
  пакетам HaswellCore, а не переносить старый diff целиком.
- В той же истории есть исправления CVE-2021-35054, фильтрация `META-INF/versions` в
  `JarDiscoverer`, заглушка `JndiLookup`, NBT `merge`, совместимость Recurrent Complex с
  `jopt-simple` и отключение Forge update-check. Они уже присутствуют локально: соответственно в
  `ServerConfigurationManager.java.patch`, `JarDiscoverer.java.patch`,
  `src/main/java/org/apache/logging/log4j/core/lookup/JndiLookup.java`,
  `NBTTagCompound.java.patch`, `JoptSimpleCompatTransformer` и
  `ForgeVersion.java.patch`. В последнем намеренно сохранён класс внутреннего потока для mixin
  Hodgepodge.
- Серии оптимизаций tile entity завязаны на собственные `TileList`, `myManager`/`myStopwatch` и
  Crucible Cleaner; несколько изменений этой серии далее отменены. Они не являются независимым
  backport для HaswellCore.
- HEAD `master` (`7c27ee3c`) имеет 10 коммитов впереди, но единственный изменённый файл в сравнении
  — workflow `DevBuild.yml`; это не изменение сервера.

## Итог

Нового готового улучшения для HaswellCore не найдено. Остаются только ранее известные условные
направления — интеграция Anti-Xray и, если нужна совместимость плагинов, опциональный NBT в Bukkit
YAML. Фикс chunk-GC и перечисленные security/compatibility исправления уже есть локально. Код не
менялся.
