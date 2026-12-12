# Ревью форка DeathRealms/Crucible

Аудит выполнен 12 декабря 2026 года. Default ветка
[DeathRealms/Crucible](https://github.com/DeathRealms/Crucible) — `master`.

## Уникальный коммит master

`staging` не опережает upstream и отстаёт на 117 коммитов. `master` имеет один уникальный коммит
[`f7df41e2`](https://github.com/DeathRealms/Crucible/commit/f7df41e2cb0a), который собирает большой
набор разнородных изменений:

- **Подготовка NBT и сериализация предмета** — parser SNBT/JSON, `ItemUtil`, merge compound и
  форматирование NBT. Это функционально дублирует `HaswellCore_JsonToNBT`, `HaswellCoreAPI`,
  `ItemUtil`, `NBTTagCompound.haswell_toString()` и `merge()` в HaswellCore.
- **Поиск нагруженных чанков** — `CrucibleCommand findChunks` сортирует загруженные чанки по числу
  tile entities. Тот же механизм уже есть в `HaswellCoreCommand.findChunks`; перенос не нужен.
- **Anvil hook** — изменение задумывает `PrepareAnvilEvent`, позволяющий плагину менять или
  обнулять результат наковальни. Такого события в HaswellCore сейчас нет, поэтому сама идея может
  быть полезна плагинам, которым нужно менять результат наковальни. Однако коммит не добавляет
  класс события в Bukkit API; в его дереве исходников также не обнаружены `PrepareAnvilEvent` и
  `NeighborChangedEvent`, на которые ссылается код; `EntityNameTag`, используемый в регистрации
  сущностей, тоже отсутствует в дереве исходников этого коммита. Это незавершённый кандидат, не
  готовый backport: сначала спроектировать/добавить необходимые API и проверить весь lifecycle
  результата наковальни.
- **Dispenser как источник redstone-сигнала** — добавляется сохранённое состояние `Powered`, выход
  сигнала на стороне блока и запрет открыть контейнер в powered-состоянии. В HaswellCore такого
  изменения ванильной механики нет. Оно может быть отдельной opt-in функцией, но меняет поведение
  схем, сохранение tile entity и взаимодействие с модами; общего bug fix здесь не видно.
- **NameTag entity** — форк подменяет vanilla entity ID `65` (Bat) собственным `EntityNameTag` и
  добавляет CraftBukkit wrapper. Это проектно-специфичное изменение реестра сущностей с риском
  совместимости старых миров/модов; HaswellCore не должен переносить его как общее улучшение.

Остальные явно отличающиеся мелочи уже закрыты локально: `CraftEnchantment` использует корректные
replacement-группы `$1_$2`; защита `ItemStack.sizeCheck` и доступ к CraftItemStack handle уже есть;
`BlockPhysicsEvent` уже вызывается в `World.java.patch`. `ItemStack.EMPTY` из этого коммита — лишь
необязательный sentinel для поздних API, не нужный текущему 1.7.10 коду.

Ветка `old-dev` указывает на HEAD `4eab54a382d5`, совпадающий с
`juanmuscaria/Crucible:dev`; возможные Anti-Xray / YAML-NBT идеи разобраны отдельно в
[ревью juanmuscaria/Crucible](juanmuscaria-crucible-review.ru.md). `old-crucible` и `reflux` не имеют
общего предка с upstream.

## Итог

Из этого форка нет готового обязательного backport. Единственная потенциально полезная идея —
полноценный Bukkit hook для результата наковальни, но данный коммит ссылается на отсутствующие
события и требует отдельной реализации и тестов. Powered dispenser — только отдельный запрос на
новую механику; NBT, поиск чанков и прочие общие улучшения уже реализованы в HaswellCore. Код не
переносился.
