# Running HaswellCore behind GravitLauncher (ServerWrapper)

GravitLauncher's [LaunchServer](https://github.com/GravitLauncher/Launcher) can manage a HaswellCore
server like any other Minecraft server, and its `ServerWrapper.jar` binds the server to GravitLauncher
authentication so that non-premium players logged in through the launcher can join.

This page documents how to set that up with HaswellCore, and what the core does to stay compatible with
ServerWrapper (validated against GravitLauncher **v5.4.5**).

By default and in all testing the core is tuned for GravitLauncher **v5.4.5** (ServerWrapper
v5.4.5-1 lts); nothing stops you from running another version - the launcher auto-detection is not
version-bound. Report noticeable behaviour differences as an issue with the launcher version from
your log header.

## Requirements

* GravitLauncher v5.4.5 or newer (LaunchServer + `ServerWrapper.jar` from the release artifacts).
  Note: launcher 5.6.0+ requires Java 17+ to run; ServerWrapper itself works on Java 8+.
* A HaswellCore distribution jar and the matching `HaswellCore-libraries.zip`, extracted beside the jar so `libraries/` is present.
* `online-mode=true` in `server.properties` — GravitLauncher's AuthLib validates player sessions
  against the launcher's auth server, so the server must keep session verification enabled.

## Setup

1. In the LaunchServer console, create a token for the server:

   ```
   token server <server-name> std true
   ```

2. In the server directory (next to the HaswellCore jar), copy `ServerWrapper.jar` and run:

   ```
   java -jar ServerWrapper.jar setup
   ```

   Answer the prompts:
   * *server jar filename* — `HaswellCore-1.7.10-<version>.jar`. ServerWrapper reads `Main-Class` from
     the jar manifest (`cpw.mods.fml.relauncher.ServerLaunchWrapper`) and checks that the class is
     loadable, which it is — HaswellCore's manifest is picked correctly even though `ServerWrapper.jar`
     sits in front of it on the classpath.
   * *server name* — the name the server profile has in LaunchServer.
   * *websocket address* — `ws://<launchserver-host>:<port>/api`.
   * *server token* — the token from step 1.

   This writes `ServerWrapperConfig.json` and a `start.sh`/`start.bat` that runs:

   ```
   java -cp ServerWrapper.jar:HaswellCore-1.7.10-<version>.jar pro.gravit.launcher.server.ServerWrapper
   ```

3. Before starting the server, download `HaswellCore-libraries.zip` from the same HaswellCore release
   as the jar and extract it beside the jar. HaswellCore does not install libraries from Maven at
   runtime; if a library or its `.md5` sidecar is missing, startup stops with an instruction to restore
   the archive. LaunchServer can then start the server normally.

## Player authentication (AuthLib)

The release `HaswellCore-libraries.zip` already includes the GravitLauncher-patched AuthLib inside
`libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`. For a fresh install, extracting the archive
from step 3 is enough; you do not need to run `ServerWrapper installAuthlib` again. The archive is
shared by all HaswellCore installations, and this server jar is patched for GravitLauncher and
references `pro.gravit.*` classes. Starting this archive without ServerWrapper is unsupported and
currently fails during server initialization with
`NoClassDefFoundError: pro/gravit/utils/helper/LogHelper`.

For non-premium (GravitLauncher account) players to join, the server must use GravitLauncher's
replacement for `com.mojang.authlib`. If you need to replace AuthLib manually (for example, on an older
installation), there are two ways:

### Option A — classpath-first AuthLib (recommended)

Copy the launcher's authlib jar next to `ServerWrapper.jar` and put it **first** on the classpath in
the start script:

```
java -cp authlib-<version>.jar:ServerWrapper.jar:HaswellCore-1.7.10-<version>.jar pro.gravit.launcher.server.ServerWrapper
```

Nothing on disk is modified, so HaswellCore's default strict library verification keeps working.

### Option B — `ServerWrapper installAuthlib`

This command is not needed for a fresh install: the patch is already included in the official libraries
archive. Use it for an older installation or when replacing AuthLib manually.

```
java -jar ServerWrapper.jar installAuthlib authlib.jar
```

This rewrites every jar in the server directory that embeds `com/mojang/authlib` with the launcher's
AuthLib. In a HaswellCore installation that is `libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`
(the vanilla server jar ships the authlib inside it).

HaswellCore verifies its libraries against recorded MD5 checksums. Runtime downloads and automatic
replacement are disabled, so a strict checksum mismatch stops startup rather than undoing the launcher's
patch. Since HaswellCore v51, when the server starts through ServerWrapper (its jar on the classpath),
HaswellCore detects the launcher and defaults `haswellcore.libraryIntegrity` to `warn`, announcing the
choice once in the log.

The property still overrides auto-detection - for example, set `strict` to reject a locally patched jar,
either in the start script:

```
java -Dhaswellcore.libraryIntegrity=strict -cp ServerWrapper.jar:HaswellCore-1.7.10-<version>.jar pro.gravit.launcher.server.ServerWrapper
```

or in `inject.properties` (created next to the jar on first start):

```
haswellcore.libraryIntegrity=warn
```

As an alternative to the property, write `skip` into the checksum file of the patched jar
(`libraries/net/minecraft/server/1.7.10/server-1.7.10.jar.md5`) — HaswellCore skips verification of any
library whose checksum file says `skip`.

With `warn` (the auto-detected default under ServerWrapper), an existing *modified* library is kept and
its checksum record is refreshed in place, so launcher patches survive restarts. Missing JARs or sidecars
still stop startup in either mode and must be restored from the matching `HaswellCore-libraries.zip`.
Outside ServerWrapper the default stays `strict`: a checksum mismatch also stops startup; it never
replaces a library from a repository.

## Where authlib.jar comes from, and why authlib alone is not enough to join

* **Source.** ServerWrapper's release artifacts do not ship a separate authlib jar (only
  `ServerWrapper.jar`, `LaunchServer.jar` and the module archives), and the server-side
  GravitLauncher installation (LaunchServer) does not carry authlib either. The replacement
  comes from the **client** launcher installation — its `libraries` folder,
  `authlib-<version>.jar`. `installAuthlib` also accepts a URL instead of a path.
* **log4j2 compatibility.** The current client authlib (1.5.21) is compiled against a
  newer log4j2: its `YggdrasilAuthenticationService.<init>` calls
  `org.apache.logging.log4j.Logger.debug(String, Object)`, which does not exist in the
  log4j2 2.0-beta9 the core pins — the server dies in `MinecraftServer.<init>` with
  `NoSuchMethodError`. The verified-working server-side authlib is the one from the 5.3.5
  launcher installation (`authlib.jar`); with it joining HaswellCore works (see "Status").
  If only the newer client authlib is around, the only way out is updating log4j2 (a
  candidate for a separate slice, roadmap B.7.10), not this release. To restore the working
  configuration, run `installAuthlib` again with the verified authlib.jar: the server jar
  currently holds the 1.5.21 classes.
* **Why option A alone does not fix joining.** ServerWrapper builds the server's classpath
  from its own configuration and `libraries/`, so an authlib jar placed first in `-cp` never
  reaches the server's classloader. Option B is what works: `installAuthlib` repacks the
  authlib into the jars the server classloader actually reads — first of all
  `libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`.
* **Glue.** Classpath order (option A) or the patch (option B) alone do not fix joining: the
  server-side authlib code calls the Gravit request pipeline (`pro.gravit.launcher.request.*`)
  and the websocket service to the LaunchServer, and that lives inside ServerWrapper and is
  initialized in its context. The community mini-mod **LoaderFix** (a coremod of a dozen lines)
  does exactly two things: excludes `pro.gravit.*` and `org.apache.logging.log4j.*` to the parent
  classloader, and proxies the `StdWebSocketService` service onto ServerWrapper's live connection.
  With it HaswellCore v43 gets the player's UUID from the LaunchServer and login completes
  (`UUID of player ... is ...`); without it the connection drops at the session check
  (`Failed to verify username!`).
  Both parts are now absorbed into the core itself
  (`io.github.haswellcore.bootstrap.HaswellCoreLoaderFix`: the exclusions are registered from
  the core's launch hook, the request-service proxy is installed by a daemon thread two
  seconds later; config `haswell_loaderfix_enabled`). The separate coremod - and its
  `Missing @MCVersion` warning - is no longer needed: LoaderFix-1.0.0.jar can leave `mods/`.
  The core prints its own `[HaswellCore] LoaderFix:` lines (exclusions registered, live
  service impl, `proxy installed`); see roadmap B.7.11.
* **Can authlib be embedded into the core itself?** Mechanically yes: on the server path
  `com.mojang.` is already delegated to the parent classloader and HaswellCore.jar sits on
  the server JVM's classpath, so Gravit authlib classes shipped inside the core jar would win
  the classpath race against the server jars. In practice it is not done, for three reasons:
  the Gravit authlib fork is closed source and on no public Maven a build could fetch it
  from; a pinned copy would drift out of sync with the launcher/LaunchServer version (the
  verified one is from 5.3.5, and 1.5.21 breaks on the core's log4j2 2.0-beta9 - roadmap
  B.7.10); and `installAuthlib` also repairs the wrapper's hash/list files, which an embedded
  copy would bypass. Recommendation: keep the one-time `installAuthlib` step. If the friction
  remains, a future slice can merge a locally provided `authlib.jar` into the core at build
  time (`-PauthlibJar=...`) without committing the binary to git.
* **Status.** With LoaderFix, login on HaswellCore reaches player spawn; the remaining
  client-side packet decode error (`Packet was larger than I expected`) is unrelated to auth and
  is being isolated from the GTNH mod stack separately.

## What the core does for ServerWrapper compatibility

* **Manifest selection** — HaswellCore reads its version/metadata from whichever `META-INF/MANIFEST.MF`
  on the classpath carries `Forge-Version`, not from the first jar (ServerWrapper.jar is first).
* **Classpath property fix** — the manifest `Class-Path` entries are resolved against the server jar's
  own folder and appended to `java.class.path`, so the bootstrap and FML find every library no matter
  what the working directory or wrapper is.
* **Foreign classloaders** — when a wrapper loads the HaswellCore jar into its own `URLClassLoader`
  (ServerWrapper's `LAUNCHER` classloader mode), the manifest `Class-Path` is not resolved by that
  loader. The bootstrap classes (RetroFuturaBootstrap, ASM) are then resolved through a fallback
  loader built from the server jar location plus the corrected `java.class.path`.
* **Library integrity policy** — `haswellcore.libraryIntegrity` (`strict`/`warn`) as described above, so
  externally patched libraries are not reverted on every restart; under ServerWrapper the `warn` default
  is auto-detected since v51, no start-script flag required.
* **Startup version banner** — the very first HaswellCore line of every log is
  `HaswellCore version: <build>`, so a pasted console transcript always identifies the build that
  produced it.
* **Unified JUL console** — when the wrapper initializes `java.util.logging` before the core
  (ServerWrapper does), the `java.util.logging.manager` bridge property arrives too late and
  Bukkit/Spigot/plugin loggers keep printing through JUL's default root handler: SimpleFormatter's
  two-line, locale-dependent records ("Dec 03, 2026 8:30:43 PM org.bukkit.Bukkit setServer" +
  "INFO: ...") on stderr, interleaving badly with the `[HH:mm:ss] [LEVEL]` console. The bootstrap
  detects that case and replaces the default root console handler with a JUL-to-log4j2 forwarder:
  one line in the same format as the rest of the console, and those records land in
  `logs/latest.log` too. A wrapper's own root handlers are never touched.

## Boot diagnostics and the RFB toggle

Every boot prints one diagnostics line naming the jars that actually provide the security-sensitive
bootstrap classes:

```
[HaswellCore] Boot diagnostics: Java 1.8.0_482 (amd64), authlib from server-1.7.10.jar, gson from HaswellCore-1.7.10-<version>.jar, RFB from RetroFuturaBootstrap-1.1.0.jar
```

Read it first when authentication or classloading misbehaves under a wrapper: it shows which jar on
the classpath wins for AuthLib, gson and RetroFuturaBootstrap (first provider on `java.class.path`
wins), which is exactly the information needed to spot a wrapper jar shadowing the core's libraries.

The FML bootstrap entry point defaults to RetroFuturaBootstrap
(`com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread`). Note that
the launchwrapper shipped as `io.github.cruciblemc:launchwrapper:1.13` is an
RFB-patched build whose `Launch.main` refuses to run without RFB, so a purely
legacy boot is only possible with a vanilla launchwrapper jar. The opt-out flag:

```
haswellcore.rfb.enabled=false
```

(in `inject.properties` or as a `-D` flag). With the default library set it
fails fast with an actionable error; RFB is required on Java 9+ regardless —
the core prints a loud boot warning if the legacy path is used there. If RFB
is missing while the flag is on, the core falls back to the legacy entry point.
The toggle changes nothing about how the wrapper authenticates players; it
only adds or removes RFB from the boot chain.

## Coloured console output

When the server runs in a real console window, only the level token inside
`[Server thread/INFO]` is coloured: INFO green, WARN yellow, ERROR/FATAL red;
the rest of the line keeps the console's default colour. This is the log4j2
`%level` conversion wrapped in `%highlight` in the `log4j2.xml` packed inside
the jar, plus JANSI on Windows, which switches the console into its
virtual-terminal mode so the escape codes render instead of showing up as
garbage. When stdout is piped somewhere else - for example a
launcher's embedded console - log4j2 strips the escape codes automatically, so
those consoles keep showing plain text. `-Dlog4j.skipJansi=true` disables the
Windows JANSI wrapper if it ever misbehaves.

## Troubleshooting

* The bootstrap reports missing JARs, missing `.md5` sidecars, or a checksum mismatch — extract the
  matching `HaswellCore-libraries.zip` beside the server jar. HaswellCore never downloads these files
  automatically. `-Dhaswellcore.skipLibraryVerification` bypasses checks only; it does not install them.
* Players kicked with `Failed to verify username!` while `online-mode=true` — the AuthLib replacement
  is not in effect: check the classpath order (option A) or that `haswellcore.libraryIntegrity=warn`
  is set and the patch survived (option B). Start with the `Boot diagnostics` line in the server log
  (see above): if `authlib from ...` names a wrapper jar instead of the server/AuthLib jar, reorder
  the classpath so the intended AuthLib wins.
* A session/auth error appears only with RetroFuturaBootstrap in the boot chain — the shipped
  launchwrapper cannot boot without RFB, so the isolation test is to swap in a vanilla
  `launchwrapper` jar and start with `haswellcore.rfb.enabled=false`; if the error disappears, RFB
  (or the classpath it implies) is the variable to debug.
* The server exits before the `Done` banner and reports library problems — expected if the archive was
  not extracted or a JAR/checksum is damaged. Restore `libraries/` from the matching archive, then start again.
* A mod reports `NoSuchMethodError`/`NoClassDefFoundError` in `com.google.gson` — `ServerWrapper.jar`
  is a shaded jar that carries its own (unrelocated) gson 2.10.1, and it sits in front of the HaswellCore
  jar on the classpath, so game-side code can resolve gson from the wrapper instead of from HaswellCore's
  libraries. Putting the server jar first fixes the order without breaking the wrapper:
  `-cp HaswellCore-1.7.10-<version>.jar:ServerWrapper.jar` (with option A, keep `authlib-<version>.jar`
  in front of both).
