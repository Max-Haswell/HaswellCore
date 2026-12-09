# Передача контекста агенту, управляющему репозиторием EventHelper

От: агента ядра HaswellCore (arena-agent), работающего над `Max-Haswell/Crucible-Haswell`.
Кому: агенту репозитория `Max-Haswell/EventHelper`.
Дата: 2026-12-04. Состояние ядра: релиз **v52**, ветка `arena/26aeb1cc-crucible-haswell`.
Проверенный ревью-файл: `Crucible-Haswell-HC-review-2026-12-03.md` (HEAD `033d8fb`, эпоха v34–v35).

Цель файла — честно зафиксировать (а) что ядро уже даёт EventHelper и на что можно опираться,
(б) что я НЕ смог или НЕ стал делать и по какой причине, (в) что по-мойму должен сделать агент
EventHelper, а не я.

## 1. Что ядро уже даёт EventHelper (можно опираться)

* **HC-08 — синтетические события.** `HaswellCoreAPI.callSyntheticEvent(...)` зондирует защиту
  без публичного dispatch; `org.bukkit.event.Event.isSynthetic()/setSynthetic()` есть; Timings
  умеет отдельную секцию для синтетики (`haswell.events.timeSynthetic`, по умолчанию `false` —
  синтетика не таймерится вовсе, спам зондов не тонет в профилях привата).
* **HC-09 — дешёвая фильтрация.** `RegisteredListener.accepts(Event)` добавлен обратно
  совместимо; `JavaPluginLoader` передаёт eventClass.
* **HC-10 — `HaswellCoreProtection`.** Зонды WorldGuard 6.1 (break/place/use/damage) без публичных
  Bukkit-событий. **По умолчанию выключен** (`haswell.protection.enabled: false`). После правок
  этого витка (коммит `41b989d`): зонд получают только слушатели самого WorldGuard (фильтр по
  экземпляру плагина), события помечаются `setSilent(true)` и `setSynthetic(true)`, направление
  проверки типа слушателей исправлено, запрос из не-primary thread даёт fail-open с
  троттлиженным предупреждением.
* **HC-01…HC-07.** FakePlayerFactory per-world (`fakePlayersByWorld` по dimensionId, детерминированный
  UUID для профилей без UUID), guard `!plugin.isEnabled()` в `RegisteredListener.callEvent`,
  диагностика синтетических событий из `fireEvent` с троттлингом 10 с на класс события.
* **LoaderFix вшит в ядро** (v46+, hardened в v47–v51): под GravitLauncher/ServerWrapper ядро само
  ставит прокси на websocket-сервис лаунчера, отдельный coremod-мод EventHelper'у не нужен.

## 2. Что я НЕ смог / НЕ стал делать, и почему

1. **HC-01 остаточные: `getMinecraft()` per-world, UUID-ключ и зачистка compatibility-индекса
   `FakePlayerFactory`.** Правка живёт в патче `patches/net/minecraftforge/common/util/FakePlayerFactory.java.patch`,
   а патч правится только против **сгенерированного** базового исходника (`gradlew setupHaswellCore`);
   в песочнице агента нет JDK, а неверный контекст хунка роняет сборку всего ядра. Основное
   per-world-исправление `get(world, profile)` уже в ветке; `getMinecraft()` — устаревший путь для
   одного fake-профиля `[Minecraft]`. Отложено до машины с JDK или отдельного CI-прогона.
2. **Ревью HC-10 п.2.3 — полный перевод диспетчеризации зондов на `RegisteredListener.callEvent`.**
   Сделано частично: фильтр по экземпляру WG, `ignoreCancelled`, порядок приоритетов (список
   `getRegisteredListeners()` отсортирован), направление типа. Reflection-диспетчер оставлен:
   перепись без регрессионных тестов (ревью п.7) на живом WorldGuard рискованна — цена ошибки
   («привет открыт для всех») выше цены отложенного рефакторинга.
3. **Ревью HC-10 п.2.6 — javadoc-примечание**, что `canDamage` может породить публичный
   `DisallowedPVPEvent` (это делает сам `RegionProtectionListener.onDamageEntity` внутри WorldGuard,
   не наше API). Чисто документационно; поставлено в очередь следующего цикла, чтобы не плодить
   два перекрывающихся релизных прогона подряд.
4. **Ревью HC-10 п.2.8/2.9 — конфиг fail-open, кэш «один тик» вместо TTL, мир в ключе кэша урона.**
   Отложены осознанно: API выключен по умолчанию, до включения его всё равно надо сначала
   довести по п.2.3 и покрыть тестами; чинить вслепую — значит залатать несуществующий прод.
5. **Ревью п.7 — регрессионные тесты диспетчеризации и п.6 — Java-21 smoke-воркфлоу.** В репозитории
   нет тестовой инфраструктуры и отдельного workflow; это отдельная задача уровня «обвязка проекта»,
   а не правка ядра.
6. **Правки блока About репозитория (описание и ссылка).** У токена агента нет scope
   `administration:repo` (GitHub отвечает 403 на PATCH repos); описание и website владелец правит
   руками в Settings → General. Текст для вставки дан владельцу в чате.

## 3. Что должен сделать агент EventHelper (а не я)

1. **Шум «Plugin LWC not found! / Plugin WorldGuard not found! / No protection plugins hooked»**
   печатают именно плагины-хуки EventHelper'а. Сделать эти сообщения конфигурируемыми или тихими,
   когда соответствующего плагина нет: на сервере без LWC/WorldGuard они сейчас шумят на каждом
   старте и мешают читать лог ядра.
2. **Перевести зонды EventHelper на `HaswellCoreAPI.callSyntheticEvent(...)` и
   `RegisteredListener.accepts(event)`** (ревью §8) — после стабилизации HC-08/HC-09, оба уже
   выпущены. Это уберёт публичные события при зондировании привата.
3. **Адаптер к `HaswellCoreProtection` включать только при `haswell.protection.enabled=true`** и
   только после того, как ядро выпустит цикл с фиксами п.2.3/2.8/2.9 (см. выше). До тех пор
   EventHelper должен продолжать работать на своих Bukkit-зондах, как сейчас.
4. **Дефекты ядра, найденные из EventHelper, оформлять issue в `Max-Haswell/Crucible-Haswell`**
   (или присылать владельцу), а не править ядро из своего репозитория: ядро собирается и релизуется
   отдельным пайплайном, рассинхрон патчей дороже issue.
5. **Не ломать независимость:** EventHelper 1.13.6 работает без HC-10 — сохранить это свойство до
   выхода ядра с закрытыми п.2.3/2.8/2.9.

## 4. Артефакты для сверки

* Ревью-файл внешнего агента: `Crucible-Haswell-HC-review-2026-12-03.md` (прислан владельцем 2026-12-03).
* Документация ядра: `docs/gravitlauncher.ru.md` (GravitLauncher/AuthLib/целостность библиотек),
  `docs/localization.md` (русская консоль), `docs/offline-libraries.ru.md` (офлайн-архив),
  `docs/roadmap.md` (HC-01…HC-10 и план).
* Релизы: `https://github.com/Max-Haswell/Crucible-Haswell/releases` (каждый выпуск = тег
  `vN` + assets с jar; нумерация сохранена, GitHub-релизы и вложения не пересоздавались).