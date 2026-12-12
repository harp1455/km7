#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p dist
cp index.html windows/index.html
cd windows
trap 'rm -f index.html' EXIT
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -buildvcs=false -trimpath -ldflags="-s -w -H=windowsgui" -o ../dist/SceneKit-5.1-win-x64.exe .
