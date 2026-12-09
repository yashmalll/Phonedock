#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
mkdir -p dist
./android/build.sh dist/PhoneDock.apk
CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o dist/phonedock .
install -m 755 install.sh dist/install.sh
tar -C dist -czf "dist/PhoneDock-linux-$(go env GOARCH).tar.gz" phonedock PhoneDock.apk install.sh
