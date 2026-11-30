#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

mkdir -p bin

mapfile -t SOURCES < <(find src -name '*.java')
SOURCES+=("MainApp.java")

echo "[build] Compiling ${#SOURCES[@]} files..."
javac -d bin -cp "lib/*" "${SOURCES[@]}"

echo "[build] Selesai. Kelas hasil kompilasi ada di bin/"
