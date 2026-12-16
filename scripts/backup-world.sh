#!/usr/bin/env bash
# Бэкап мира HaswellCore/Minecraft 1.7.10 с ротацией.
#
#   ./scripts/backup-world.sh [каталог-сервера] [сколько-хранить]
#
# По умолчанию каталог сервера — текущий, хранить 7 последних архивов.
# Архивирует каталог world/ целиком, включая DIM-1, DIM1 и level.dat*.
#
# ВАЖНО: для консистентности сервер должен быть остановлен. Если запущен -
# сначала в консоли сервера: save-off / save-all / save-on, либо stop.
set -euo pipefail

SERVER_DIR="${1:-.}"
KEEP="${2:-7}"
case "$KEEP" in
    ''|*[!0-9]*)
        echo "Количество сохраняемых архивов должно быть положительным целым числом." >&2
        exit 2
        ;;
esac
KEEP="${KEEP#"${KEEP%%[!0]*}"}"
if [ -z "$KEEP" ]; then
    echo "Количество сохраняемых архивов должно быть от 1 до 2147483647." >&2
    exit 2
fi
if [ "${#KEEP}" -gt 10 ]; then
    echo "Количество сохраняемых архивов не может превышать 2147483647." >&2
    exit 2
fi
KEEP=$((10#$KEEP))
if [ "$KEEP" -lt 1 ] || [ "$KEEP" -gt 2147483647 ]; then
    echo "Количество сохраняемых архивов должно быть от 1 до 2147483647." >&2
    exit 2
fi

if ! SERVER_DIR="$(cd -- "$SERVER_DIR" 2>/dev/null && pwd -P)"; then
    echo "Каталог сервера не найден: ${1:-.}" >&2
    exit 1
fi
WORLD="$SERVER_DIR/world"

if [ ! -d "$WORLD" ]; then
    echo "Мир не найден: $WORLD" >&2
    exit 1
fi

# Простая защита от бэкапа работающего сервера: свежая сессия = скорее всего запущен.
if [ -f "$WORLD/session.lock" ] && [ -n "$(find "$WORLD/session.lock" -cmin -1 2>/dev/null)" ]; then
    echo "ВНИМАНИЕ: world/session.lock изменён меньше минуты назад - сервер, возможно, запущен."
    echo "Сделайте save-off/save-all/save-on или остановите сервер, иначе бэкап может быть несогласованным."
fi

BACKUPS="$SERVER_DIR/backups"
# Include the process ID so two invocations in the same second cannot overwrite one
# another. The fallback suffix below also handles a repeated PID/timestamp safely.
STAMP="$(date +%Y%m%d-%H%M%S)_$(printf '%010d' "$$")"
mkdir -p "$BACKUPS"

# Build into a hidden temporary file in the same directory. A failed/interrupted tar
# must never leave a truncated .tar.gz that rotation could mistake for a valid backup.
TEMP_ARCHIVE="$(mktemp "$BACKUPS/.backup-$STAMP.XXXXXX")"
cleanup_temp_archive() {
    if [ -n "$TEMP_ARCHIVE" ]; then
        rm -f "$TEMP_ARCHIVE"
    fi
}
trap cleanup_temp_archive EXIT

cd "$SERVER_DIR"
tar -czf "$TEMP_ARCHIVE" world

# Publish with a no-clobber rename. `mv -n` is available on GNU/Linux and macOS;
# checking whether the temporary file remains also handles implementations that
# return success when they skip an existing destination.
suffix=0
while :; do
    if [ "$suffix" -eq 0 ]; then
        candidate="$BACKUPS/backup-$STAMP.tar.gz"
    else
        suffix_text="$(printf '%010d' "$suffix")"
        candidate="$BACKUPS/backup-${STAMP}_$suffix_text.tar.gz"
    fi

    if [ -e "$candidate" ] || [ -L "$candidate" ]; then
        suffix=$((suffix + 1))
        continue
    fi

    if mv -n "$TEMP_ARCHIVE" "$candidate" 2>/dev/null && [ ! -e "$TEMP_ARCHIVE" ] && [ -f "$candidate" ]; then
        ARCHIVE="$candidate"
        TEMP_ARCHIVE=""
        trap - EXIT
        break
    fi

    if [ -e "$candidate" ] || [ -L "$candidate" ]; then
        suffix=$((suffix + 1))
        continue
    fi

    echo "Не удалось безопасно сохранить архив: $candidate" >&2
    exit 1
done

echo "Готово: $ARCHIVE ($(du -h "$ARCHIVE" | cut -f1))"

# Ротация: оставляем последние KEEP архивов (имена сортируются хронологически).
# Используем только синтаксис Bash 3.2: mapfile/readarray появились лишь в Bash 4.
export LC_COLLATE=C
ALL=()
for file in "$BACKUPS"/backup-*.tar.gz; do
    [ -f "$file" ] || continue
    ALL[${#ALL[@]}]="$file"
done
TOTAL="${#ALL[@]}"
if [ "$TOTAL" -gt "$KEEP" ]; then
    for ((i = 0; i < TOTAL - KEEP; i++)); do
        rm -f "${ALL[$i]}"
        echo "Удалён старый: ${ALL[$i]}"
    done
fi
