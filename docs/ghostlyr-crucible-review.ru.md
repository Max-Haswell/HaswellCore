# Ревью форка Ghostlyr/Crucible

Аудит выполнен 12 декабря 2026 года. Ветки сравнивались с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

## Сравнение веток

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `dev` | 0 / 241 | Уникальных коммитов впереди нет |
| `evernife-work` | — | Compare API не находит общего предка |
| `juanmuscaria-work` | — | Compare API не находит общего предка |
| `master` | 2 / 252 | Два коммита правят обработку writable/signed book |
| `oldCrucible` | — | Compare API не находит общего предка |
| `test-01` | — | Compare API не находит общего предка |

## Обработка книг

[`c650eafc`](https://github.com/Ghostlyr/Crucible/commit/c650eafc1898) перестраивает обработку
`MC|BEdit` и `MC|BSign`: добавляет проверку текущего предмета, обновление тегов через
`ItemWritableBook.shadowUpdate`, вызов `PlayerEditBookEvent` и более строгую обработку ошибочных
пакетов. В этом первом коммите были перепутаны два null-check. Следующий коммит
[`26117a99`](https://github.com/Ghostlyr/Crucible/commit/26117a99a48d) исправляет их: отсутствующий
текущий стек/пакет теперь приводит к раннему выходу.

По итоговому HEAD это не новое поведение для HaswellCore. В
`patches/net/minecraft/network/NetHandlerPlayServer.java.patch` уже есть валидация writable book,
проверка предмета в руке, `shadowUpdate` для редактирования/подписания и вызовы
`CraftEventFactory.handleEditBookEvent`; сам `shadowUpdate` добавлен в
`patches/net/minecraft/item/ItemWritableBook.java.patch`. Локальная форма с условием `stack != null`
эквивалентна раннему выходу при `stack == null` в финальном патче Ghostlyr.

Нельзя брать только первый commit без второго: в нём некорректные null-проверки могут привести к
NPE или пропуску действия. Финальная версия проверена, но её логика уже реализована в локальных
патчах.

## Итог

Обработка writable/signed books в HaswellCore уже покрыта; переносить коммиты не нужно. Код не
менялся.
