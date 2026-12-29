#!/usr/bin/env bash
# Собирает GIF из кадров ScreenShotsTest (app/build/test-screenshots/gif-*).
# Запускать из корня проекта: bash .gigacode/tmp/make-gifs.sh
# Стиль — как tour.gif: ширина 420px, зациклен, 1.5 с на кадр (слайд-шоу e2e-сценария).
set -euo pipefail
SRC="app/build/test-screenshots"
DST="doc/Images"

for scen in workout profile; do
  in_dir="$SRC/gif-$scen"
  out="$DST/$scen-e2e.gif"
  [ -d "$in_dir" ] || { echo "НЕТ кадров: $in_dir — сначала прогони ScreenShotsTest" >&2; exit 1; }
  convert -resize 420x -delay 150 -loop 0 -layers Optimize "$in_dir"/*.png "$out"
  identify -format "%f: %wx%h, %n кадров, %B байт\n" "$out"
done