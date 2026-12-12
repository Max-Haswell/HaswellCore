# Ревью форка EatCroissant/Crucible

Аудит выполнен 12 декабря 2026 года. Default — `staging`; репозиторий является форком
[CrucibleMC/Crucible](https://github.com/EatCroissant/Crucible).

## Ветки и полезные изменения

- `staging` опережает upstream `staging` на один коммит и отстаёт на 53. Коммит
  [`9985c735`](https://github.com/EatCroissant/Crucible/commit/9985c735a9937c54379d2c6538c0f591c525e262)
  добавляет HTTP timeouts и повторы при загрузке Gradle-зависимостей. Эта настройка уже есть в
  `gradle.properties` HaswellCore и уже была разобрана в
  [ревью EquilCraft](equilcraft-crucible-review.ru.md); повторно переносить её не нужно.
- `old-dev` (101 впереди / 230 позади) указывает на тот же HEAD `4eab54a382d5`, что и
  `juanmuscaria/Crucible:dev`. Там остаются те же условные кандидаты — подключить уже имеющийся
  Anti-Xray и, при необходимости, добавить NBT в Bukkit YAML-сериализацию предметов. Подробная
  оценка — в [ревью juanmuscaria](juanmuscaria-crucible-review.ru.md); это не новое независимое
  изменение EatCroissant.
- `revert-184-mirror/rfb-support-rebased` имеет один коммит впереди upstream, но он отменяет
  интеграцию RFB. Сам RFB уже используется HaswellCore, поэтому этот revert полезного изменения
  не даёт.
- Остальные ветки с общей историей не опережают upstream: `all-patches-rebased` 0/55,
  `build-old-core` 0/122, `feature/backport-some-bukkitworld-api` 0/113, `master` 0/183 и
  `mirror/rfb-support-rebased` 0/86. `old-crucible` и `reflux` не имеют общего предка с upstream.

## Итог

Новых переносов из этого форка нет: сетевые таймауты Gradle уже присутствуют, а `old-dev`
повторяет HEAD `juanmuscaria/Crucible:dev` с уже разобранными условными идеями. Код не менялся.
