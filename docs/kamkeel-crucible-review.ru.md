# Ревью форка KAMKEEL/Crucible

Аудит выполнен 12 декабря 2026 года. Проверены default-ветка `staging`, тематические ветки форка
[KAMKEEL/Crucible](https://github.com/KAMKEEL/Crucible) и связанные PR в CrucibleMC. Default-ветка
форка указывает на `73e07149620e` и отстаёт от текущей upstream `staging` на 15 коммитов, не имея
уникальных коммитов.

| Ветка форка | Впереди / позади upstream `staging` | Вывод |
|---|---:|---|
| `staging` | 0 / 15 | Уникального diff нет |
| `inventory-type-once` | 0 / 14 | Уникального diff нет |
| `neid-chunk-packets` | 0 / 20 | Уникального diff нет |
| `master` | 0 / 183 | Уникального diff нет |
| `spawn-flags` | 1 / 21 | Один уникальный коммит, разобран ниже |
| `spawn-flags-live` | 2 / 47 | Teleport fix уже есть в HaswellCore; gate разобран ниже |
| `fix/nashorn-per-jvm-and-libraries-zip` | 3 / 39 | Один новый полезный фикс; два других уже есть в HaswellCore |

Для `old-crucible` и `reflux` Compare API не нашёл общей истории с upstream; `old-dev` сильно
расходится (101 коммит впереди / 230 позади) и не рассматривался как источник переносимых патчей.

PR [#205](https://github.com/CrucibleMC/Crucible/pull/205) (телепортация),
[#206](https://github.com/CrucibleMC/Crucible/pull/206) (NotEnoughIDs) и
[#209](https://github.com/CrucibleMC/Crucible/pull/209) (inventory types) уже влиты в upstream.

## Перенесено: `buildPackages` теперь создаёт архив библиотек

Коммит [`7e754c4`](https://github.com/KAMKEEL/Crucible/commit/7e754c424fa29de3853dee0ff228e01c2758eaa6)
подключает `packageLibraries` к `buildPackages`. В HaswellCore архив уже умели собирать CI-задачи
отдельным вызовом Gradle, но обычная документированная команда `./gradlew buildPackages` его не
создавала: задача в `HaswellCoreDevPlugin` зависела только от очистки каталога, серверного JAR и
API-пакета. В результате самостоятельная сборка по инструкции могла остаться без обязательного
`libraries.zip`.

Теперь `buildPackages` также зависит от `packageLibraries`. Задача архива уже зависит от
`cleanPackages`, поэтому очистка `build/distributions` завершается до записи ZIP. Сборочные
workflow больше не вызывают `packageLibraries` отдельно; `verify-build` проверяет, что
`buildPackages` создал непустой `build/distributions/libraries.zip`. README тоже уточняет результат
сборки.

## Уже реализовано в HaswellCore

* [`130fb6e8`](https://github.com/KAMKEEL/Crucible/commit/130fb6e8ee2db602de94ee5efe32f5ce7a822a44)
  исправляет раскладку `libraries.zip` в путях, ожидаемых `Class-Path`. HaswellCore уже упаковывает
  библиотеки в эти пути и добавляет их `.md5`.
* [`3b99f10e`](https://github.com/KAMKEEL/Crucible/commit/3b99f10e4faf45029d07f93170de259a325d57fb)
  откладывает подключение standalone Nashorn до JVM 11+. HaswellCore уже хранит этот JAR вне
  `Class-Path` на старых JVM, записывает минимальную версию Java в manifest и подключает библиотеку
  через RFB после определения версии JVM. Повторно переносить этот большой diff не нужно.
* [`5a207e53`](https://github.com/KAMKEEL/Crucible/commit/5a207e531a6af7115930dc3d997c00ac37a3094e)
  передаёт целевой `Location` в обработчик смены измерения, чтобы игрока сразу поставить в точку
  назначения и не загружать чанки около его прежних координат. HaswellCore уже выполняет это в
  `CraftPlayer` и `ThermiteTeleportationHandler`; в базе также есть последующие upstream-исправления
  единственного `PlayerTeleportEvent` ([`f76f910`](https://github.com/CrucibleMC/Crucible/commit/f76f91003de0d2f2602f12252d098703acad56f6),
  [`67b530`](https://github.com/CrucibleMC/Crucible/commit/67b530340b080f94079793a15e5588c2dd6fc94b)).

## `NaturalSpawnGate` не переносился

Единственный коммит ветки `spawn-flags` —
[`9d4d77b`](https://github.com/KAMKEEL/Crucible/commit/9d4d77bb7add70b3f1d8e8ec9b22ce20bd9a898d) —
добавляет `NaturalSpawnGate`, вызываемый до выбора spawn entry и создания моба. API хранит один
глобальный `BiPredicate<Location, Boolean>`: второй плагин при `set(...)` перезапишет callback
первого; передаётся только признак monster/не-monster, а не `EntityType`; исключение callback не
обрабатывается самим gate. Это хуже событийной модели для нескольких независимых плагинов.

Crucible закрыл связанный [PR #207](https://github.com/CrucibleMC/Crucible/pull/207) без merge и
указал на уже выбранный общий механизм: Paper-совместимый `PreCreatureSpawnEvent` (см. также
[upstream-коммит](https://github.com/CrucibleMC/Crucible/commit/e22c509b024ef46e6402a6239543d9431ecf69ce)).
В штатном пути HaswellCore вызывает его до создания сущности, с локацией и `EntityType`; плагины
могут регистрировать независимые слушатели и фильтровать их по региону и типу. Для запрета всех
спавнов в чанке слушатель может отменить событие и вызвать `setShouldAbortSpawn(true)`. Категории
на уровне целого мира контролируются через `World#setSpawnFlags(boolean allowMonsters, boolean allowAnimals)`.

У существующего события есть оговорённая граница: его Javadoc предупреждает, что оно может не
сработать, если плагин заменил регистрацию Entity собственным классом; в коде HaswellCore событие
также создаётся только когда Bukkit удаётся разрешить `EntityType`. В таком специальном сценарии
ранний gate с одной лишь локацией и категорией действительно мог бы дать покрытие, которого у
события нет. Но `NaturalSpawnGate` допускает только один глобальный callback, не управляет
приоритетами и жизненным циклом слушателей и не ловит исключения callback; его встраивание создало
бы публичную точку взаимного конфликта плагинов.

Уникальная экономия gate — отказ до выбора spawn entry и создания события. Для штатных регистраций
событие уже предотвращает создание сущности, а `setShouldAbortSpawn(true)` останавливает дальнейшие
попытки в чанке. Значимость оставшихся затрат не измерена; отдельного подтверждённого требования
для нестандартных Entity-регистраций тоже нет. Поэтому gate не переносился. Если появится
конкретная интеграция, которой нужно такое покрытие, API следует проектировать как расширяемый и
безопасный для нескольких плагинов, а не копировать singleton-callback из PR.
