# Ревью форка AlexCatze/Crucible

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `dev` | 2 / 183 | Обновление ForgeGradle и немедленный revert |
| `master` | 0 / 183 | Уникальных коммитов впереди нет |
| `patch-1` | 1 / 171 | Отдельная настройка регистрации `/restart` |

В `dev` коммит [`f39ac626`](https://github.com/AlexCatze/Crucible/commit/f39ac626012f)
меняет build script, но HEAD [`2719bf32`](https://github.com/AlexCatze/Crucible/commit/2719bf322fe0)
откатывает это изменение. Итоговое содержимое этой ветки отличается только историей сборки.

## Настройка `/restart`

Коммит [`21f47048`](https://github.com/AlexCatze/Crucible/commit/21f47048f697) вводит
`settings.restart-command`, по умолчанию `false`, и регистрирует `RestartCommand` только при
включённой настройке. Это меняет политику по умолчанию, но не добавляет принципиально новую
возможность.

В HaswellCore уже есть общий фильтр регистрации команд: `CommandRegistrationFilter` и параметр
`haswell.commands.unregister`. `SpigotConfig.registerCommands()` передаёт команды в
`SimpleCommandMap`, где применяется этот фильтр; `/restart` можно отключить записью `restart` или
`spigot:restart`. Отключение самой команды не меняет отдельную настройку поведения watchdog при
зависании.

## Итог

Возможность выборочно не регистрировать `/restart` уже покрыта общим конфигом HaswellCore. Отдельный
флаг из форка был бы лишь альтернативным интерфейсом и сдвинул бы default-поведение; переносить его
без запроса администраторов не нужно. Код не менялся.
