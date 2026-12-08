# HaswellCore за GravitLauncher (ServerWrapper)

Русская версия [gravitlauncher.md](gravitlauncher.md).

GravitLauncher [LaunchServer](https://github.com/GravitLauncher/Launcher) умеет запускать сервер
HaswellCore как обычный сервер Minecraft, а `ServerWrapper.jar` привязывает сервер к авторизации
GravitLauncher, чтобы могли заходить непремийные игроки, вошедшие через лаунчер.

Здесь описано, как это настроить с HaswellCore, и что ядро делает для совместимости с ServerWrapper
(проверено на GravitLauncher **v5.4.5**).

По умолчанию и во всех тестах ядро настроено под GravitLauncher **v5.4.5** (ServerWrapper
v5.4.5-1 lts). Ничто не мешает использовать и другую версию: автоопределение лаунчера не привязано
к номеру сборки. Заметное расхождение в поведении — заведите issue, указав версию лаунчера из
шапки лога.

## Требования

* GravitLauncher v5.4.5 или новее (LaunchServer + `ServerWrapper.jar` из релизных артефактов).
  Внимание: лаунчер 5.6.0+ требует Java 17+ для itself; ServerWrapper работает на Java 8+.
  Версия 5.7.13 для игроков не подходит — она потянет за собой Java 17 у клиентов.
* Релизный jar HaswellCore и `HaswellCore-libraries.zip` из того же релиза; архив должен быть распакован рядом с jar, чтобы появилась папка `libraries/`.
* `online-mode=true` в `server.properties` — AuthLib от GravitLauncher проверяет сессии игроков
  по auth-серверу лаунчера, поэтому проверка сессий должна оставаться включённой.

## Установка

1. В консоли LaunchServer создайте токен для сервера:

   ```
   token server <имя-сервера> std true
   ```

2. В каталоге сервера (рядом с jar HaswellCore) скопируйте `ServerWrapper.jar` и запустите:

   ```
   java -jar ServerWrapper.jar setup
   ```

   Ответьте на вопросы:
   * *имя файла jar сервера* — `HaswellCore-1.7.10-<версия>.jar`. ServerWrapper читает `Main-Class`
     из манифеста jar (`cpw.mods.fml.relauncher.ServerLaunchWrapper`) и проверяет, что класс
     загружается, — это так: манифест HaswellCore выбирается правильно, даже если `ServerWrapper.jar`
     стоит перед ним в classpath.
   * *имя сервера* — имя профиля сервера в LaunchServer.
   * *адрес websocket* — `ws://<хост-launchserver>:<порт>/api`.
   * *токен сервера* — токен из шага 1.

   Будут записаны `ServerWrapperConfig.json` и `start.sh`/`start.bat`, которые запускают:

   ```
   java -cp ServerWrapper.jar:HaswellCore-1.7.10-<версия>.jar pro.gravit.launcher.server.ServerWrapper
   ```

3. До запуска скачайте `HaswellCore-libraries.zip` из того же релиза, что и jar ядра, и распакуйте
   рядом с ним. При запуске HaswellCore не скачивает библиотеки из Maven; если не хватает JAR или
   `.md5`-сайдкара, запуск остановится с инструкцией восстановить архив. После этого LaunchServer
   сможет запустить сервер обычным образом.

## Авторизация игроков (AuthLib)

Релизный `HaswellCore-libraries.zip` уже содержит пропатченный GravitLauncher AuthLib внутри
`libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`. Для новой установки достаточно распаковать
архив из шага 3: повторно запускать `ServerWrapper installAuthlib` не нужно. Архив общий для всех
установок HaswellCore; этот серверный JAR собран для GravitLauncher и содержит ссылки на классы
`pro.gravit.*`. Запуск этого архива без ServerWrapper не поддерживается и сейчас завершается
`NoClassDefFoundError: pro/gravit/utils/helper/LogHelper` при создании сервера.

Чтобы заходили непремийные игроки (аккаунты GravitLauncher), сервер должен использовать замену
`com.mojang.authlib` от лаунчера. Если нужно вручную заменить AuthLib (например, в старой установке),
есть два способа.

### Вариант A — AuthLib первым в classpath (рекомендуется)

Скопируйте authlib-jar лаунчера рядом с `ServerWrapper.jar` и поставьте его **первым** в classpath
стартового скрипта:

```
java -cp authlib-<версия>.jar:ServerWrapper.jar:HaswellCore-1.7.10-<версия>.jar pro.gravit.launcher.server.ServerWrapper
```

Ничего на диске не меняется, поэтому строгая проверка библиотек HaswellCore по умолчанию продолжает
работать.

### Вариант B — `ServerWrapper installAuthlib`

Для обычной новой установки эта команда не нужна: патч уже включён в официальный архив библиотек.
Команда по-прежнему пригодится для старой установки или если вы вручную меняете AuthLib.

```
java -jar ServerWrapper.jar installAuthlib authlib.jar
```

Это перезаписывает authlib из лаунчера во всех jar серверного каталога, которые содержат
`com/mojang/authlib`. В установке HaswellCore это `libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`
(ванильный серверный jar несёт authlib внутри себя).

HaswellCore сверяет библиотеки с записанными MD5-контрольными суммами. Автоматическая загрузка и
замена файлов отключены: при `strict` несовпадение суммы остановит запуск, а патч лаунчера не будет
молча отменён. Начиная с HaswellCore v51, если сервер запускается через ServerWrapper (его jar в
classpath), HaswellCore сам обнаруживает лаунчер и по умолчанию включает
`haswellcore.libraryIntegrity=warn`, один раз сообщив об этом в логе.

Свойство по-прежнему переопределяет автоопределение — например, чтобы `strict` отклонял локально
изменённый jar, либо в стартовом скрипте:

```
java -Dhaswellcore.libraryIntegrity=strict -cp ServerWrapper.jar:HaswellCore-1.7.10-<версия>.jar pro.gravit.launcher.server.ServerWrapper
```

либо в `inject.properties` (создаётся рядом с jar при первом запуске):

```
haswellcore.libraryIntegrity=warn
```

Как альтернатива свойству, впишите `skip` в файл контрольной суммы пропатченного jar
(`libraries/net/minecraft/server/1.7.10/server-1.7.10.jar.md5`) — HaswellCore пропускает проверку любой
библиотеки, у которой в файле суммы стоит `skip`.

С `warn` (режим, включаемый автоматически под ServerWrapper) существующая *изменённая* библиотека
остаётся на месте, а запись контрольной суммы обновляется под фактический файл — так патчи лаунчера
переживают перезапуски. Отсутствующий JAR или `.md5` останавливает запуск в обоих режимах; восстановите
их из `HaswellCore-libraries.zip` того же релиза. Вне ServerWrapper по умолчанию остаётся `strict`:
несовпадение суммы тоже останавливает запуск, библиотека не заменяется из репозитория.

## Откуда брать authlib.jar и почему одного authlib мало для входа

* **Источник.** В релизных артефактах ServerWrapper отдельного authlib-джарника нет
  (только `ServerWrapper.jar`, `LaunchServer.jar` и архивы с модулями), и серверная
  установка GravitLauncher (LaunchServer) authlib тоже не содержит. Замена берётся из
  установки **клиентского** лаунчера — папка libraries, `authlib-<версия>.jar`.
  `installAuthlib` принимает вместо локального пути и URL.
* **Совместимость по log4j2.** Свежий клиентский authlib (1.5.21) собран против нового
  log4j2: в `YggdrasilAuthenticationService.<init>` он зовёт
  `org.apache.logging.log4j.Logger.debug(String, Object)`, которой в закреплённом
  ядром log4j2 2.0-beta9 нет — сервер падает на `MinecraftServer.<init>` с
  `NoSuchMethodError`. Проверенно рабочий серверный authlib — из установки лаунчера
  5.3.5 (`authlib.jar`); с ним вход на HaswellCore проходит (см. «Статус»). Если
  под рукой только новый клиентский authlib, путь один — обновление log4j2 (кандидат
  в отдельный срез, см. roadmap B.7.10), а не этот релиз. Чтобы вернуть рабочую
  конфигурацию, повторите `installAuthlib` с проверенным authlib.jar: в jar сервера
  сейчас лежат классы 1.5.21.
* **Почему вариант A сам по себе не чинит вход.** ServerWrapper строит classpath
  сервера из своей конфигурации и `libraries/`, поэтому authlib-джарник первым в `-cp`
  в серверный загрузчик не попадает. Работает вариант B: `installAuthlib`
  перезапаковывает authlib в те jar, которые серверный загрузчик реально читает, — в
  первую очередь `libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`.
* **Склейка.** Порядок classpath (вариант A) или патч (вариант B) сами по себе вход не
  чинят: серверный код authlib дергает пайплайн запросов Гравит
  (`pro.gravit.launcher.request.*`) и websocket-сервис к LaunchServer, а он живёт
  внутри ServerWrapper и инициализируется в его контексте. Мини-мод **LoaderFix**
  (кор-мод из десятка строк) делает ровно два дела: исключает `pro.gravit.*` и
  `org.apache.logging.log4j.*` в родительский загрузчик классов и проксирует сервис
  `StdWebSocketService` на живое соединение ServerWrapper. С ним HaswellCore v43
  получает UUID игрока от LaunchServer и логин доходит до конца
  (`UUID of player ... is ...`); без него соединение рвётся на проверке сессии
  (`Failed to verify username!`).
  Обе части уже вшиты в само ядро (`io.github.haswellcore.bootstrap.HaswellCoreLoaderFix`:
  исключения регистрируются из стартового хука ядра, прокси `RequestService` ставится
  демоном через две секунды после хука; ключ конфига `haswell_loaderfix_enabled`).
  Отдельный кор-мод - и его предупреждение `Missing @MCVersion` - больше не нужны:
  LoaderFix-1.0.0.jar можно убирать из `mods/`. В логе ядро печатает свои строки
  `[HaswellCore] LoaderFix:` (регистрация исключений, impl живого сервиса,
  `proxy installed`) - подробнее в roadmap B.7.11.
* **Можно ли вшить authlib в само ядро?** Механически - да: на серверном пути `com.mojang.`
  уже делегируется родительскому загрузчику, а HaswellCore.jar лежит в classpath серверного
  JVM, поэтому классы authlib Гравита внутри jar ядра выиграли бы гонку у серверных jar.
  На практике не делаем по трём причинам: форк authlib Гравита закрыт и нет в публичных
  maven, откуда сборка могла бы его брать; закреплённая копия рассинхронизируется с версией
  лаунчера/LaunchServer (проверенный authlib - из 5.3.5; 1.5.21 ломается о log4j2
  2.0-beta9 ядра - roadmap B.7.10); кроме того, `installAuthlib` чинит ещё и hash/list-файлы
  обёртки, которые встроенная копия обходит. Рекомендация: оставить разовый
  `installAuthlib`. Если удобство всё же нужно - отдельным срезом можно вшивать локально
  переданный `authlib.jar` в ядро на этапе сборки (`-PauthlibJar=...`), не коммитя
  бинарник в git.
* **Статус.** С LoaderFix логин на HaswellCore доходит до спавна игрока; оставшаяся
  ошибка декодирования пакета на клиенте (`Packet was larger than I expected`) к
  авторизации не относится и изолируется отдельно от GTNH-стека модов.

## Что ядро делает ради совместимости с ServerWrapper

* **Выбор манифеста** — HaswellCore читает свою версию/метаданные из того `META-INF/MANIFEST.MF`
  в classpath, который несёт `Forge-Version`, а не из первого jar (первым идёт ServerWrapper.jar).
* **Починка свойства classpath** — записи манифеста `Class-Path` разрешаются относительно папки
  самого серверного jar и дописываются в `java.class.path`, поэтому бутстрап и FML находят все
  библиотеки независимо от рабочего каталога и обёртки.
* **Сторонние загрузчики классов** — когда обёртка грузит jar HaswellCore своим `URLClassLoader`
  (режим `LAUNCHER`-загрузчика ServerWrapper), манифестный `Class-Path` этим загрузчиком не
  разрешается. Бутстрап-классы (RetroFuturaBootstrap, ASM) тогда резвятся через резервный
  загрузчик, собранный из расположения серверного jar и исправленного `java.class.path`.
* **Политика целостности библиотек** — `haswellcore.libraryIntegrity` (`strict`/`warn`), описана выше,
чтобы внешне пропатченные библиотеки не откатывались при каждом перезапуске; под ServerWrapper режим
`warn` определяется автоматически (с v51), флаг в стартовом скрипте не нужен.
* **Баннер версии при запуске** — самая первая строка HaswellCore в логе:
  `HaswellCore version: <сборка>` (по-русски `Версия HaswellCore: <сборка>`), поэтому по присланному
  логу всегда видно, какая именно сборка дала ошибку.
* **Единая консоль JUL** — когда обёртка инициализирует `java.util.logging` раньше ядра
  (ServerWrapper это делает), свойство моста `java.util.logging.manager` приходит слишком поздно, и
  логгеры Bukkit/Spigot/плагинов печатают через дефолтный root-handler JUL: двухстрочные записи
  SimpleFormatter в локали (`дек 03, 2026 8:30:43 PM org.bukkit.Bukkit setServer` + `INFO: ...`)
  в stderr, вперемешку с консолью `[HH:mm:ss] [LEVEL]`. Бутстрап обнаруживает этот случай и
  подменяет дефолтный root-консольный handler пересыльщиком JUL в log4j2: одна строка в том же
  формате, что и остальная консоль, плюс эти записи попадают в `logs/latest.log`. Свои
  root-handler'ы обёртки не трогаются.

## Диагностика запуска и переключатель RFB

Каждый запуск печатает одну строку диагностики с jar-ами, которые реально подают
чувствительные к безопасности бутстрап-классы:

```
[HaswellCore] Boot diagnostics: Java 1.8.0_482 (amd64), authlib from server-1.7.10.jar, gson from HaswellCore-1.7.10-<версия>.jar, RFB from RetroFuturaBootstrap-1.1.0.jar
```

Начните читать её при проблемах с авторизацией или загрузкой классов под обёрткой: она показывает,
какой jar в classpath побеждает для AuthLib, gson и RetroFuturaBootstrap (побеждает первый
поставщик в `java.class.path`) — ровно та информация, которая нужна, чтобы заметить jar обёртки,
перекрывающий библиотеки ядра.

Точка входа FML-бутстрапа по умолчанию — RetroFuturaBootstrap
(`com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread`). Учтите: launchwrapper,
поставляемый как `io.github.cruciblemc:launchwrapper:1.13`, — это RFB-патченая сборка, чей
`Launch.main` отказывается работать без RFB, поэтому чисто легаси-запуск возможен только
с ванильным launchwrapper. Флаг отказа:

```
haswellcore.rfb.enabled=false
```

(в `inject.properties` или как `-D`-флаг). С набором библиотек по умолчанию он честно падает
с понятной ошибкой; на Java 9+ RFB нужен в любом случае — ядро громко предупреждает в логе,
если использован легаси-путь. Если RFB отсутствует, а флаг включён, ядро откатывается на
легаси-точку входа. Переключатель ничего не меняет в том, как обёртка авторизует игроков;
он только добавляет или убирает RFB из цепочки запуска.

## Цветной вывод консоли

Когда сервер работает в настоящем оконном терминале, **только уровень** в строках лога
(`[Server thread/INFO]`) подсвечивается цветом: INFO — зелёный, WARN — жёлтый,
ERROR/FATAL — красный; остальная часть строки остаётся обычным цветом консоли.
Это log4j2-конверсия `%level` внутри `%highlight` в `log4j2.xml`, запечатанном в jar, плюс
JANSI на Windows, который переводит консоль в режим виртуального терминала, чтобы escape-коды
отрисовывались, а не превращались в мусор. Когда stdout перенаправлен куда-то ещё — например
во встроенную консоль лаунчера — log4j2 сам снимает escape-коды, и такие консоли видят обычный
текст. `-Dlog4j.skipJansi=true` отключает JANSI-обёртку Windows, если она вдруг помешает.

## Язык консоли

Сообщения консоли переводятся на русский: язык выбирается property `haswellcore.language`
(`ru`/`en`, в `inject.properties` или `-D`). Без явного флага консоль и комментарии
конфигов остаются английскими — системная локаль JVM не учитывается.
Словари лежат в jar в `assets/haswellcore/lang/` и перезаписываются файлами из папки
`haswellcore-lang/` рядом с jar; формат и правила — в [localization.md](localization.md).

## Устранение неполадок

* Бутстрап сообщает об отсутствующих JAR/`.md5` или несовпавшей сумме — распакуйте рядом с jar
  `HaswellCore-libraries.zip` того же релиза. HaswellCore не скачивает библиотеки автоматически.
  `-Dhaswellcore.skipLibraryVerification` только пропускает проверку и не устанавливает файлы.
* Игроков выкидывает с `Failed to verify username!` при `online-mode=true` — замена AuthLib не
  действует: проверьте порядок classpath (вариант A) либо что `haswellcore.libraryIntegrity=warn`
  выставлен и патч пережил перезапуск (вариант B). Начните со строки `Boot diagnostics` в логе
  сервера (выше): если `authlib from ...` указывает на jar обёртки вместо серверного/AuthLib-jar,
  поменяйте порядок classpath так, чтобы нужная AuthLib побеждала.
* Ошибка сессии/авторизации появляется только при RetroFuturaBootstrap в цепочке запуска —
  поставленный launchwrapper не может стартовать без RFB, поэтому изоляционный тест: подмените
  jar на ванильный `launchwrapper` и запустите с `haswellcore.rfb.enabled=false`; если ошибка
  исчезла, виновник (или переменная, которую надо отлаживать) — RFB или вытекающий из него
  classpath.
* Сервер завершается до строки `Done` и сообщает о проблемах с библиотеками — архив не распакован
  или повреждены JAR/контрольные суммы. Восстановите `libraries/` из архива того же релиза и запустите снова.
* Мод сообщает `NoSuchMethodError`/`NoClassDefFoundError` в `com.google.gson` — `ServerWrapper.jar`
  это shaded-jar со своим (нереелоцированным) gson 2.10.1, и он стоит перед jar HaswellCore в
  classpath, поэтому игровой код может взять gson из обёртки, а не из библиотек HaswellCore.
  Постановка серверного jar первой чинит порядок, не ломая обёртку:
  `-cp HaswellCore-1.7.10-<версия>.jar:ServerWrapper.jar` (с вариантом A держите `authlib-<версия>.jar`
  перед обоими).