# Ревью форка Huaxidesu/Crucible

Аудит выполнен 12 декабря 2026 года. У форка
[Huaxidesu/Crucible](https://github.com/Huaxidesu/Crucible) одна ветка — default `staging`, PR в самом
репозитории не обнаружены. Сравнение с `CrucibleMC/Crucible/staging` показывает 1 коммит впереди и
47 позади; единственное отличие —
[`f9721cb`](https://github.com/Huaxidesu/Crucible/commit/f9721cbf691a1f365603c279285d33df54ed10b7).

## Единственное изменение: fastutil для GTNH 2.9.0

Коммит меняет зависимость `it.unimi.dsi:fastutil` с `8.5.12` на `8.5.18`, чтобы поддержать GTNH
2.9.0. Это полезное обновление, но оно уже присутствует в текущем upstream и в HaswellCore:
`build.gradle.kts` использует `fastutil:8.5.18`. Базовый коммит HaswellCore `cd1de3d` также уже
содержит эту версию. Код и зависимости менять не нужно.

## Итог

Уникальный по истории коммит форка повторяет состояние зависимости, которое уже есть в HaswellCore.
Нового изменения для переноса не найдено.
