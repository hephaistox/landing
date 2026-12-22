#!/usr/bin/env bash
# Installs, in a workflow, the tools no setup action provides, each at a fixed version and checked against its
# SHA-256 (socle:REQ-CHD-012): fd's version is in .github/tool-versions.env, the others' are here,
# all kept up to date by `bb deps`, with their SHA-256. A refused or failed download is tried again, 5 times, 5 s more
# apart each time (socle:REQ-CHD-011).
#
#   bash scripts/ci-tools.sh fd chrome imagemagick inter
set -euo pipefail

# shellcheck source=/dev/null
. "$(dirname "$0")/../.github/tool-versions.env"
# Chrome for Testing, the build the audits and the previews run
CHROME_VERSION=159.0.8154.107
CHROME_SHA256=76051ef38b0273029d6593f9a6667e626dc7b7ae1651d036c62986782777bc6c
IMAGEMAGICK_VERSION=7.1.2-38
IMAGEMAGICK_SHA256=77cd33eca32b54057a507887b65587c8f30356b8816695f141cad3d9eddc7585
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
