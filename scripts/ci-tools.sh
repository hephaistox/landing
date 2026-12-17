#!/usr/bin/env bash
# Installs, in a workflow, the tools no setup action provides, each at the version fixed here and checked
# against its SHA-256 (socle:REQ-CHD-012); a refused or failed download is tried again, 5 times, 5 s more
# apart each time (socle:REQ-CHD-011). To upgrade one: change its version and its SHA-256 together.
#
#   bash scripts/ci-tools.sh fd chrome imagemagick inter
set -euo pipefail

FD_VERSION=10.5.2
FD_SHA256=7e2d07fa2b8807642aaec67b7e2972a9fbe4db26fcb340a7372392db42b26694
# Chrome for Testing, the build the audits and the previews run
CHROME_VERSION=159.0.8154.59
CHROME_SHA256=90a50ae501264dcba9ebacf3986475a8ca4fc42c455d06e431da85bea4cca423
IMAGEMAGICK_VERSION=7.1.2-37
IMAGEMAGICK_SHA256=361e5ebf6a6fa38d69d5ae8ce4f7b0b9f13a0ad5714ca058b9fda4ae8aabbf72
INTER_VERSION=4.1
INTER_SHA256=9883fdd4a49d4fb66bd8177ba6625ef9a64aa45899767dde3d36aa425756b11e

bin="$HOME/.local/bin"
tmp="$(mktemp -d)"
mkdir -p "$bin"
[ -n "${GITHUB_PATH:-}" ] && echo "$bin" >> "$GITHUB_PATH"

fetch() { # url sha256 file
  curl -fsSL --retry 5 --retry-delay 5 --retry-all-errors -o "$3" "$1"
  echo "$2  $3" | sha256sum -c --quiet -
}

for tool in "$@"; do
  case "$tool" in
    fd)
      fetch "https://github.com/sharkdp/fd/releases/download/v$FD_VERSION/fd-v$FD_VERSION-x86_64-unknown-linux-musl.tar.gz" \
        "$FD_SHA256" "$tmp/fd.tgz"
      tar xzf "$tmp/fd.tgz" -C "$tmp"
      cp "$tmp/fd-v$FD_VERSION-x86_64-unknown-linux-musl/fd" "$bin/fd"
      ;;
    chrome)
      fetch "https://storage.googleapis.com/chrome-for-testing-public/$CHROME_VERSION/linux64/chrome-linux64.zip" \
        "$CHROME_SHA256" "$tmp/chrome.zip"
      unzip -q "$tmp/chrome.zip" -d "$HOME/.local"
      [ -n "${GITHUB_ENV:-}" ] && echo "CHROME=$HOME/.local/chrome-linux64/chrome" >> "$GITHUB_ENV"
      ;;
    imagemagick)
      fetch "https://github.com/ImageMagick/ImageMagick/releases/download/$IMAGEMAGICK_VERSION/ImageMagick-$IMAGEMAGICK_VERSION-x86_64.AppImage" \
        "$IMAGEMAGICK_SHA256" "$bin/magick"
      chmod +x "$bin/magick"
      # the runners have no FUSE: the AppImage unpacks itself at each run
      [ -n "${GITHUB_ENV:-}" ] && echo "APPIMAGE_EXTRACT_AND_RUN=1" >> "$GITHUB_ENV"
      ;;
    inter)
      fetch "https://github.com/rsms/inter/releases/download/v$INTER_VERSION/Inter-$INTER_VERSION.zip" \
        "$INTER_SHA256" "$tmp/inter.zip"
      mkdir -p "$HOME/.local/share/fonts"
      unzip -q -o "$tmp/inter.zip" InterVariable.ttf InterVariable-Italic.ttf -d "$HOME/.local/share/fonts"
      fc-cache -f > /dev/null
      ;;
    *) echo "Unknown tool: $tool" >&2; exit 2 ;;
  esac
  echo "Installed $tool"
done
