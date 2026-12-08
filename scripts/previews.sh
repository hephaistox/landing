#!/usr/bin/env bash
# The link previews (og:image) of the site (socle REQ-REF-007): a capture of the home page of each language, as it
# is published, 1200 × 630 pixels and at most 300 Ko. Taken once the page's animations have ended.
#
#   scripts/previews.sh [base url] [directory]
#
# By default the production site, written in resources/public/images/preview, the address every page declares.
# Run each month by the Previews workflow, which proposes them to la when they changed.
set -euo pipefail

base="${1:-https://hephaistox.fr}"
dir="${2:-resources/public/images/preview}"
max_bytes=300000

chrome="${CHROME:-}"
if [ -z "$chrome" ]; then
  for c in "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" /usr/bin/google-chrome \
           /usr/bin/google-chrome-stable /usr/bin/chromium /usr/bin/chromium-browser; do
    if [ -x "$c" ]; then chrome="$c"; break; fi
  done
fi
[ -n "$chrome" ] || { echo "Chrome not found: set CHROME" >&2; exit 2; }

mkdir -p "$dir"
for lang in fr en; do
  out="$dir/$lang.png"
  "$chrome" --headless=new --no-sandbox --hide-scrollbars --force-device-scale-factor=1 --window-size=1200,630 \
    --virtual-time-budget=8000 --screenshot="$out" "$base/$lang/index.html" > /dev/null 2>&1
  # Chrome writes a PNG barely compressed: ImageMagick, when there, compresses it without loss, then, only if it
  # is still too heavy, down to 256 colours (a slight grain in the gradients, nothing in the text).
  size=$(wc -c < "$out" | tr -d ' ')
  if command -v magick > /dev/null; then im=magick; elif command -v convert > /dev/null; then im=convert; else im=""; fi
  if [ -n "$im" ]; then
    "$im" "$out" -strip -define png:compression-level=9 "$out"
    size=$(wc -c < "$out" | tr -d ' ')
    if [ "$size" -gt "$max_bytes" ]; then
      "$im" "$out" -strip -colors 256 -define png:compression-level=9 "$out"
      size=$(wc -c < "$out" | tr -d ' ')
    fi
  fi
  if [ "$size" -gt "$max_bytes" ]; then
    echo "$out: $size bytes, more than $max_bytes: some services would not show it" >&2
    exit 1
  fi
  echo "$out: $base/$lang/index.html, $size bytes"
done
