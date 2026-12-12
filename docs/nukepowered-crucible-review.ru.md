# Ревью форка Nukepowered/Crucible

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `mfr-grinder-crash` | 1 / 168 | Один null-check для fake-world MFR-grinder |
| `staging` | 2 / 168 | Merge и тот же фикс |

В коммите [`0876e964`](https://github.com/Nukepowered/Crucible/commit/0876e9641a32) перед
чтением `worldObj.cauldronConfig.entityDespawnImmediate` добавлена проверка
`worldObj.cauldronConfig != null`. Это предотвращает NPE, когда MFR grinder вызывает деспавн
сущности в fake-world без Cauldron-конфига.

## Сверка с HaswellCore

Фикс уже присутствует в `patches/net/minecraft/entity/EntityLiving.java.patch`: обращение к
`entityDespawnImmediate` защищено тем же `worldObj.cauldronConfig != null`. Это точный дубликат,
новой логики не требуется.

## Итог

Полезное исходное исправление подтверждено, но оно уже есть в HaswellCore. Переносить коммит
не нужно; код в этой итерации не менялся.
