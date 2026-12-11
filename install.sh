#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
project=$src
if [[ ! -x "$src/phonedock" || ! -f "$src/PhoneDock.apk" ]]; then
    if [[ ! -x "$src/dist/phonedock" || ! -f "$src/dist/PhoneDock.apk" ]]; then
        "$src/build.sh"
    fi
    src="$src/dist"
fi
agent="$src/phonedock"
if [[ -f "$project/go.mod" && -f "$project/main.go" ]]; then
    build_dir=$(mktemp -d)
    trap 'rm -rf -- "$build_dir"' EXIT
    agent="$build_dir/phonedock"
    (cd -- "$project" && CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o "$agent" .)
fi
target=${XDG_DATA_HOME:-"$HOME/.local/share"}/phonedock
bin=${HOME}/.local/bin
mkdir -p "$target" "$bin"
install -m 644 "$src/PhoneDock.apk" "$target/PhoneDock.apk.new"
install -m 755 "$agent" "$target/phonedock.new"
mv -f "$target/PhoneDock.apk.new" "$target/PhoneDock.apk"
mv -f "$target/phonedock.new" "$target/phonedock"
ln -sfn "$target/phonedock" "$bin/phonedock"
if [[ -n ${build_dir:-} ]]; then
    rm -rf -- "$build_dir"
    trap - EXIT
fi

if ! command -v systemctl >/dev/null || ! systemctl --user show-environment >/dev/null 2>&1; then
    printf '%s\n' 'Пользовательский systemd недоступен. Агент запустится в терминале без автозапуска.' >&2
    exec "$target/phonedock" -open "$@"
fi

unit_dir=${XDG_CONFIG_HOME:-"$HOME/.config"}/systemd/user
setup_port=8766
setup_url="http://127.0.0.1:$setup_port/"
mkdir -p "$unit_dir"

systemd_arg() {
    local value=$1
    value=${value//\\/\\\\}
    value=${value//\"/\\\"}
    value=${value//$'\n'/\\n}
    value=${value//$'\r'/\\r}
    value=${value//%/%%}
    printf ' "%s"' "$value"
}

unit_tmp=$(mktemp "$unit_dir/.phonedock.XXXXXX")
trap 'rm -f -- "$unit_tmp"' EXIT
{
    printf '%s\n' '[Unit]' 'Description=PhoneDock Linux metrics agent' 'StartLimitIntervalSec=0' '' '[Service]' 'Type=exec'
    printf 'ExecStart='
    systemd_arg ":$target/phonedock"
    for arg in "$@" "-setup-port=$setup_port" -open=false; do
        systemd_arg "$arg"
    done
    printf '\n'
    printf '%s\n' 'Restart=always' 'RestartSec=3s' '' '[Install]' 'WantedBy=default.target'
} > "$unit_tmp"
mv -f -- "$unit_tmp" "$unit_dir/phonedock.service"
systemctl --user daemon-reload
systemctl --user enable phonedock.service
systemctl --user restart phonedock.service

printf 'Страница подключения: %s\n' "$setup_url"
for (( attempt=0; attempt<20; attempt++ )); do
    if ( : > "/dev/tcp/127.0.0.1/$setup_port" ) 2>/dev/null; then
        if command -v xdg-open >/dev/null; then
            xdg-open "$setup_url" >/dev/null 2>&1 &
        fi
        exit 0
    fi
    sleep 0.25
done
printf '%s\n' 'Агент пока недоступен. systemd продолжит попытки запуска. Журнал: journalctl --user -u phonedock.service' >&2
