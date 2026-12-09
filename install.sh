#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
if [[ ! -x "$src/phonedock" || ! -f "$src/PhoneDock.apk" ]]; then
    if [[ ! -x "$src/dist/phonedock" || ! -f "$src/dist/PhoneDock.apk" ]]; then
        "$src/build.sh"
    fi
    src="$src/dist"
fi
target=${XDG_DATA_HOME:-"$HOME/.local/share"}/phonedock
bin=${HOME}/.local/bin
mkdir -p "$target" "$bin"
install -m 644 "$src/PhoneDock.apk" "$target/PhoneDock.apk.new"
install -m 755 "$src/phonedock" "$target/phonedock.new"
mv -f "$target/PhoneDock.apk.new" "$target/PhoneDock.apk"
mv -f "$target/phonedock.new" "$target/phonedock"
ln -sfn "$target/phonedock" "$bin/phonedock"
exec "$target/phonedock" -open "$@"
