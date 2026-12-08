# AuthLib-патч GravitLauncher для release archive

`server-1.7.10.jar` — серверная библиотека, пропатченная командой `ServerWrapper installAuthlib`
с AuthLib GravitLauncher. Она используется только при сборке релизного архива библиотек и кладётся
в него по пути `libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`.

`server-1.7.10.jar.md5` хранит контрольную сумму исходного файла. `packageLibraries` проверяет её,
а затем генерирует соседний `.jar.md5` внутри ZIP из фактического содержимого. JAR ссылается на
`pro.gravit.*`: запуск общего архива без GravitLauncher / ServerWrapper не поддерживается. CI отдельно
проверяет архивный JAR и sidecar, а smoke-тесты ядра выполняет с ванильной библиотекой. Не удаляйте
этот каталог без замены источника: CI собирает из него `HaswellCore-libraries.zip` каждого релиза.
