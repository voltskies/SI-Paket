#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

if [ ! -d bin ] || [ ! -f bin/MainApp.class ]; then
  echo "[run] bin/ belum ada, menjalankan build.sh..."
  ./build.sh
fi

echo "[run] Menjalankan SI-Paket..."
exec java -cp "lib/*:bin" MainApp
