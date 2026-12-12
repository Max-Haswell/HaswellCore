# Ревью форка BloodstormTeam/BloodstormCore

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `master` | 0 / 183 | Уникальных коммитов впереди нет |
| `staging` | 8 / 171 | Крупная переработка проекта, не отдельный backport |

В `staging` восемь коммитов: [`8edaa841`](https://github.com/BloodstormTeam/BloodstormCore/commit/8edaa8415ffb)
«Just buildable», [`5416ab3b`](https://github.com/BloodstormTeam/BloodstormCore/commit/5416ab3bf7ac)
перестраивает build system, два коммита обновляют библиотеки,
[`697edf16`](https://github.com/BloodstormTeam/BloodstormCore/commit/697edf167fde) меняет карту чанков
и убирает библиотеки, [`1023954d`](https://github.com/BloodstormTeam/BloodstormCore/commit/1023954de26a)
удаляет логирование, [`6088acc9`](https://github.com/BloodstormTeam/BloodstormCore/commit/6088acc9f5f2)
добавляет клиентские/OptiFine-части, собственную event-систему и утилиты, а
[`42319a57`](https://github.com/BloodstormTeam/BloodstormCore/commit/42319a57fe41) — benchmark framework.

## Применимость

Это отдельная переработка Crucible с изменённой структурой исходников, серверным и Bukkit-деревьями,
новой сборкой и Kotlin-кодом. Изменение карты чанков относится к этой архитектуре; обновление
библиотек и удаление логирования также завязаны на собственную сборку форка. Наличие benchmark
framework — полезная практика для будущей работы над производительностью, но само по себе не
подтверждает выигрыш и не является готовой оптимизацией для HaswellCore.

В восьми коммитах не выделен небольшой, независимо применимый серверный фикс с проверяемым
локальным аналогом. Перенос отдельных фрагментов потребовал бы переноса их зависимостей и повторной
оценки всей архитектуры, а не cherry-pick.

## Итог

Уникальных готовых улучшений для HaswellCore не найдено. Проектно-специфическую переработку и
неизмеренные оптимизации карты чанков переносить не следует. Код не менялся.
