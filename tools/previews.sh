#!/usr/bin/env bash
# The link previews (og:image) of the site (socle:REQ-REF-007), as it is published, 1200 × 630 pixels and at most
# 300 Ko: a capture of the home page of each language (<lang>.png), taken once the page's animations have ended,
# which most pages declare; and one of the Monte-Carlo demonstrator at its last scene (montecarlo-<lang>.png), which
# its page and the industrial solutions page declare.
#
#   tools/previews.sh [base url] [directory]
#
# By default the production site, written in resources/public/images/preview, the address the pages declare.
# Run each month by the Previews workflow, which proposes them to la when they changed.
set -euo pipefail

base="${1:-https://hephaistox.fr}"
dir="${2:-resources/public/images/preview}"
max_bytes=300000

chrome="${CHROME:-}"
if [ -z "$chrome" ]; then
  for c in "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" /usr/bin/google-chrome \
    /usr/bin/google-chrome-stable /usr/bin/chromium /usr/bin/chromium-browser; do
    if [ -x "$c" ]; then
      chrome="$c"; break
    fi
  done
fi
[ -n "$chrome" ] || {
  echo "Chrome not found: set CHROME" >&2; exit 2
}

if command -v magick > /dev/null; then im=magick; elif command -v convert > /dev/null; then im=convert; else im=""; fi

# Chrome writes a PNG barely compressed: ImageMagick, when there, brings it to 1200 × 630 and compresses it without
# loss, then, only if it is still too heavy, down to 256 colours (a slight grain in the gradients, nothing in the text).
compress() {
  local out="$1" size
  if [ -n "$im" ]; then
    "$im" "$out" -strip -resize '1200x630!' -define png:compression-level=9 "$out"
    size=$(wc -c < "$out" | tr -d ' ')
    if [ "$size" -gt "$max_bytes" ]; then
      "$im" "$out" -strip -colors 256 -define png:compression-level=9 "$out"
    fi
  fi
  size=$(wc -c < "$out" | tr -d ' ')
  if [ "$size" -gt "$max_bytes" ]; then
    echo "$out: $size bytes, more than $max_bytes: some services would not show it" >&2
    exit 1
  fi
  echo "$out: $size bytes"
}

mkdir -p "$dir"
for lang in fr en pl; do
  out="$dir/$lang.png"
  "$chrome" --headless=new --no-sandbox --hide-scrollbars --force-device-scale-factor=1 --window-size=1200,630 \
    --virtual-time-budget=8000 --screenshot="$out" "$base/$lang/index.html" > /dev/null 2>&1
  echo "$base/$lang/index.html:"
  compress "$out"
done

# The Monte-Carlo demonstrator at its last scene (tools/previews_demo.mjs: Chrome has to click, which its command
# line cannot do), captured at 1600 × 840 and brought here to 1200 × 630
CHROME="$chrome" node tools/previews_demo.mjs "$base" "$dir"
for lang in fr en pl; do
  compress "$dir/montecarlo-$lang.png"
done
