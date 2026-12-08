#!/usr/bin/env sh
# HaswellCore startup script (Linux/macOS; Windows users: scripts/start.bat).
# Run it from the server folder. Edit the variables below.
# GravitLauncher (ServerWrapper) mode: see docs/gravitlauncher.ru.md -
# authlib jar first, then ServerWrapper.jar, then the server jar.

# Current release jar; auto-detect the highest numbered one when present. Since v20 the
# artifact name dropped the "-server-" infix (HaswellCore-1.7.10-vN.jar); the second glob
# keeps working installs that still have a pre-v20 jar in the folder. Use POSIX numeric sort
# rather than GNU sort -V so the script also runs with macOS/BSD utilities.
latest_jar() {
    for candidate do
        [ -f "$candidate" ] || continue
        version=${candidate##*-v}
        version=${version%.jar}
        case "$version" in
            ''|*[!0-9]*) continue ;;
        esac
        printf '%s\t%s\n' "$version" "$candidate"
    done | sort -n -k 1,1 | tail -n 1 | cut -f 2-
}

SERVER_JAR=$(latest_jar HaswellCore-1.7.10-v*.jar)
if [ -z "$SERVER_JAR" ]; then
    SERVER_JAR=$(latest_jar HaswellCore-1.7.10-server-v*.jar)
fi
if [ -z "$SERVER_JAR" ]; then
    echo "No HaswellCore-1.7.10-v*.jar (or pre-v20 HaswellCore-1.7.10-server-v*.jar) found in $(pwd)" >&2
    exit 1
fi

# Heap and GC profile, see docs/performance.md.
JAVA_OPTS="-Xms2G -Xmx2G -XX:MaxMetaspaceSize=256m -XX:+UseG1GC -XX:MaxGCPauseMillis=200"

# Uncomment to switch console messages and HaswellCore.yml comments to Russian.
# LANG_OPTS="-Dhaswellcore.language=ru"

# GravitLauncher mode: uncomment the exec line below and comment the last one.
# WRAPPER_CP="authlib-5.4.5.jar:ServerWrapper.jar:$SERVER_JAR"
# exec java $JAVA_OPTS $LANG_OPTS -cp "$WRAPPER_CP" pro.gravit.launcher.server.ServerWrapper nogui

exec java $JAVA_OPTS $LANG_OPTS -jar "$SERVER_JAR" nogui