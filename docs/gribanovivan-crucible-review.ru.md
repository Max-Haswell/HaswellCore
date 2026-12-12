# Ревью форка GribanovIvan/Crucible

Аудит выполнен 12 декабря 2026 года. У форка
[GribanovIvan/Crucible](https://github.com/GribanovIvan/Crucible) default-ветка `staging`.

## Что отличается

`staging` не содержит уникальных коммитов и отстаёт от upstream на 53 коммита. Ветка
`build/gradle-http-timeouts` опережает её на один коммит —
[`b9629265`](https://github.com/GribanovIvan/Crucible/commit/b9629265d9a7), с таймаутами и повторами
при скачивании Gradle-зависимостей. Те же настройки уже находятся в `gradle.properties` HaswellCore;
повторный перенос не нужен.

`feature/java25-support` намеренно не анализировалась: по ограничению задачи эту ветку и поддержку
Java 25 не рассматриваем. Поэтому выводов о её изменениях здесь нет.

## Итог

Полезного уникального изменения для текущей цели не осталось: таймауты уже реализованы. Ветка
`feature/java25-support` исключена без анализа. Исходники и Java-конфигурация не менялись.
