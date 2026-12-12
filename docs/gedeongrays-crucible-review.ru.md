# Ревью форка GedeonGrays/Crucible

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `dependabot/maven/bukkit/junit-junit-4.13.1` | 1 / 252 | Только версия test-зависимости JUnit |
| `dependabot/maven/bukkit/org.yaml-snakeyaml-1.32` | 1 / 252 | Обновление SnakeYAML в старом Maven-модуле |
| `dev` | 0 / 255 | Уникальных коммитов впереди нет |
| `evernife-work` | — | Compare API не находит общего предка |
| `juanmuscaria-work` | — | Compare API не находит общего предка |
| `master` | 0 / 252 | Уникальных коммитов впереди нет |
| `oldCrucible` | — | Compare API не находит общего предка |
| `test-01` | — | Compare API не находит общего предка |

Для веток без общего предка нельзя считать отсутствие сравнения доказательством отсутствия отличий.

## Зависимости

Dependabot-коммит [`398d92d2`](https://github.com/GedeonGrays/Crucible/commit/398d92d2738a)
обновляет JUnit 4.11 → 4.13.1 только в `bukkit/pom.xml`, скоуп `test`; это не runtime-улучшение
HaswellCore.

Коммит [`010c155b`](https://github.com/GedeonGrays/Crucible/commit/010c155b6bd3) меняет там же
SnakeYAML 1.9 → 1.32. В HaswellCore `build.gradle.kts` по-прежнему напрямую закрепляет
`org.yaml:snakeyaml:1.9`; библиотека используется конфигурациями Bukkit/Spigot/Cauldron и
HaswellCore. Поэтому это не дубликат, а разумный кандидат на отдельную задачу обслуживания
зависимостей. Но изменение из старого Maven-модуля не доказывает совместимость со всеми нашими
конфигурациями: перед обновлением нужно выбрать целевую поддерживаемую версию и прогнать тесты
чтения/записи существующих YAML, включая `SafeConstructor` и `CustomClassLoaderConstructor`.

## Итог

Новых серверных исправлений в актуальных ветках нет. JUnit bump не нужен; SnakeYAML остаётся
условным maintenance-кандидатом, а не готовым переносом из форка. Код не менялся.
