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
STAMP="$(date +%Y%m%d-%H%M%S)"
ARCHIVE="$BACKUPS/backup-$STAMP.tar.gz"
mkdir -p "$BACKUPS"

cd "$SERVER_DIR"
tar -czf "$ARCHIVE" world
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
