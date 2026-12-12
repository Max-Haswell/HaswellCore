# Ревью форка QianMo0721/Crucible-RIME

Аудит выполнен 12 декабря 2026 года. Проверен GTNH-ориентированный форк
[QianMo0721/Crucible-RIME](https://github.com/QianMo0721/Crucible-RIME) и его ветки.

## Уникальный diff staging

Ветка `staging` опережает `CrucibleMC/Crucible:staging` на 3 коммита и отстаёт на 110. Два
функциональных коммита — [`6e9ee306`](https://github.com/QianMo0721/Crucible-RIME/commit/6e9ee30621e7)
и [`6b8dfdd5`](https://github.com/QianMo0721/Crucible-RIME/commit/6b8dfdd50c42) — добавляют RFB/JUL
интеграцию, plugin-class-transform API и обновляют зависимости; третий коммит вливает upstream.

Эта функциональность уже закрыта в HaswellCore:

- `RetroFuturaBootstrap:1.1.0` новее, чем RIME `1.0.10`; RFB transformers подключены в
  `HaswellCoreRfbPlugin` и `PluginClassLoader.java.patch`.
- API из `CruciblePluginTransform` уже есть как `HaswellCorePluginTransform`, и вызов из
  `PluginClassLoader.java.patch` тоже присутствует.
- `JulLogManager` есть в HaswellCore; он дополнен защитой для случая, когда launcher инициализировал
  JUL раньше системного свойства, и fallback-обработчиком до появления Log4j2.
- Версии ASM в HaswellCore выше (9.9.1 в runtime, 9.8 в buildSrc), Gradle Wrapper — 8.14.3 против
  RIME 8.12.

## Остальные ветки и итог

`feature/backport-some-bukkitworld-api` — 0/113, `master` — 0/183. `old-dev` (101/230) указывает
на тот же HEAD `4eab54a382d5`, что и `juanmuscaria/Crucible:dev`, и повторяет кандидаты Anti-Xray /
NBT для YAML; см. [предыдущий аудит](juanmuscaria-crucible-review.ru.md). Старые `old-crucible` и
`reflux` не имеют общего предка с upstream.

RIME не добавляет незакрытой RFB/JUL-функциональности или особой GTNH-оптимизации, которую можно
отдельно перенести. Код и зависимости не менялись.
