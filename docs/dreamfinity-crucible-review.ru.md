# Ревью форка Dreamfinity/Crucible

Аудит выполнен 12 декабря 2026 года. Проверены ветки
[Dreamfinity/Crucible](https://github.com/Dreamfinity/Crucible) относительно
`CrucibleMC/Crucible:staging`.

## Результаты

Default `staging` не опережает upstream и отстаёт на 80 коммитов. Ветка
`feature/backport-some-bukkitworld-api` — 0/113, `master` — 0/183; новых коммитов в них нет.

`old-dev` опережает upstream на 101 коммит и отстаёт на 230; её HEAD `4eab54a382d5` совпадает с
`juanmuscaria/Crucible:dev`. Это повтор той же старой ветки, включая потенциальную интеграцию
Anti-Xray и опциональную YAML-сериализацию NBT предметов. См. отдельный разбор в
[ревью juanmuscaria/Crucible](juanmuscaria-crucible-review.ru.md): идеи можно рассматривать там,
но Dreamfinity не добавляет к ним нового diff. `old-crucible` и `reflux` не имеют общей истории с
upstream.

## Итог

Новых полезных переносов из актуальных веток Dreamfinity нет. Старый `old-dev` повторяет уже
разобранные кандидаты десятого форка; `staging` и backport-ветка дополнительных изменений не
содержат. Код не менялся.
