# Ревью форка Fox2Code/Crucible

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `dev` | 89 / 230 | Старая большая dev-ветка; выбранные исправления сверены с HaswellCore |
| `evernife-dev` | 3 / 232 | NBT/YAML история, повтор уже известного кандидата |
| `evernife-work-old` | — | Compare API не находит общего предка |
| `master` | 13 / 230 | Workflow, README и funding; изменений сервера нет |
| `oldCrucible` | — | Compare API не находит общего предка |
| `test-01` | — | Compare API не находит общего предка |
| `tested` | 0 / 232 | Нет уникальных коммитов впереди upstream |
| `v5` | 0 / 208 | Нет уникальных коммитов впереди upstream |

## Проверенные изменения

- В `master` уникальный diff ограничен `.github/workflows/DevBuild.yml`, `.github/FUNDING.yml` и
  README с минимальной версией Java 8u141. Это не изменение runtime HaswellCore.
- `dev` повторяет интеграцию Anti-Xray (`5780d999`, `0fa6c130`, `1eee796e`), обсуждённую в
  [ревью juanmuscaria](juanmuscaria-crucible-review.ru.md). Она по-прежнему не подключена в
  HaswellCore; сам старый diff содержит ошибочную координату X в одном из вызовов, поэтому нужен
  отдельный адаптированный фикс и тесты для одиночной/bulk отправки чанков.
- Фильтр `META-INF/versions` для multi-release JAR, исправление CVE-2021-35054, безопасная
  заглушка `JndiLookup` и `NBTTagCompound.merge()` уже есть в HaswellCore. Фильтр Forge update-check
  также уже реализован, но локальный патч специально сохраняет внутренний класс для совместимости
  с Hodgepodge; вариант форка, удаляющий этот код, переносить не следует.
- Серия `Fix #76 & #71` переписывает обработку переходов между измерениями. В текущем
  `ServerConfigurationManager.java.patch` уже есть `PlayerPortalEvent`, `TeleportCause`, отмена
  события и обработка travel agent; новая реализация не нужна.
- Фиксы Recurrent Complex через замену `Strings.join` повторяют задачу, которую HaswellCore уже
  решает общим `JoptSimpleCompatTransformer`, добавляющим бинарно совместимый overload.
- Изменения TileEntity/cleanup опираются на Crucible-специфичные `TileList`, менеджер тиков и
  stopwatch; серия содержит reverts и не изолируется от их архитектуры. `String.intern()` для
  массовой дедупликации также не имеет здесь подтверждённого замера и не предлагается к переносу.
- `evernife-dev` — тот же HEAD `0b3401dd64f4`, что и у xstmass; его NBT/YAML изменения описаны в
  [ревью xstmass](xstmass-crucible-review.ru.md). NBT-парсер уже есть локально, а опциональная
  сериализация NBT в Bukkit YAML остаётся отдельной задачей по совместимости плагинов.

## Итог

Новых готовых патчей для HaswellCore не найдено. Anti-Xray и NBT в Bukkit YAML — прежние условные
направления, а не новые независимые находки Fox2Code. Остальные полезно выглядящие фиксы уже
локальны либо завязаны на архитектуру старой ветки. Код не менялся.
