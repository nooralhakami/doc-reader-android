#!/bin/bash
# Fetch free libraries: Markwon 4.6.2 (Apache 2.0), commonmark 0.13.0 (BSD), Cairo font (OFL)
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$ROOT/libs" "$ROOT/assets/fonts" /tmp/markwon-dl
cd /tmp/markwon-dl
for a in core ext-tables ext-tasklist ext-strikethrough image linkify; do
  curl -fsSL -o "$a.aar" "https://repo1.maven.org/maven2/io/noties/markwon/$a/4.6.2/$a-4.6.2.aar"
  unzip -qo "$a.aar" classes.jar
  mv classes.jar "$ROOT/libs/markwon-$a.jar"
done
mv "$ROOT/libs/markwon-ext-tables.jar" "$ROOT/libs/markwon-tables.jar"
mv "$ROOT/libs/markwon-ext-tasklist.jar" "$ROOT/libs/markwon-tasklist.jar"
mv "$ROOT/libs/markwon-ext-strikethrough.jar" "$ROOT/libs/markwon-strikethrough.jar"
for j in commonmark commonmark-ext-gfm-tables commonmark-ext-gfm-strikethrough; do
  curl -fsSL -o "$ROOT/libs/$j-0.13.0.jar" \
    "https://repo1.maven.org/maven2/com/atlassian/commonmark/$j/0.13.0/$j-0.13.0.jar"
done
if [ ! -f "$ROOT/assets/fonts/Cairo.ttf" ]; then
  curl -fsSL -o "$ROOT/assets/fonts/Cairo.ttf" \
    "https://github.com/google/fonts/raw/main/ofl/cairo/Cairo%5Bslnt%2Cwght%5D.ttf" || true
fi
ls -lh "$ROOT/libs"
