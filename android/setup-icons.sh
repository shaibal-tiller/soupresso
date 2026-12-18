#!/bin/bash
# Generates all required Android launcher icon sizes from the existing web icon.
# Requires ImageMagick: brew install imagemagick

SRC="../public/icon-512.png"
OUT="app/src/main/res"

if ! command -v convert &> /dev/null; then
  echo "ImageMagick not found. Install with: brew install imagemagick"
  exit 1
fi

if [ ! -f "$SRC" ]; then
  echo "Source icon not found at $SRC"
  exit 1
fi

echo "Generating launcher icons..."

convert "$SRC" -resize 48x48   "$OUT/mipmap-mdpi/ic_launcher.png"
convert "$SRC" -resize 48x48   "$OUT/mipmap-mdpi/ic_launcher_round.png"

convert "$SRC" -resize 72x72   "$OUT/mipmap-hdpi/ic_launcher.png"
convert "$SRC" -resize 72x72   "$OUT/mipmap-hdpi/ic_launcher_round.png"

convert "$SRC" -resize 96x96   "$OUT/mipmap-xhdpi/ic_launcher.png"
convert "$SRC" -resize 96x96   "$OUT/mipmap-xhdpi/ic_launcher_round.png"

convert "$SRC" -resize 144x144 "$OUT/mipmap-xxhdpi/ic_launcher.png"
convert "$SRC" -resize 144x144 "$OUT/mipmap-xxhdpi/ic_launcher_round.png"

convert "$SRC" -resize 192x192 "$OUT/mipmap-xxxhdpi/ic_launcher.png"
convert "$SRC" -resize 192x192 "$OUT/mipmap-xxxhdpi/ic_launcher_round.png"

echo "Done! All icon sizes generated."
