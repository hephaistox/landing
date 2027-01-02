#!/usr/bin/env bash
# Installs, in a workflow, the tools no setup action provides, each at a fixed version and checked against its
# SHA-256, both in .github/tool-versions.env (socle:REQ-CHD-012, socle:REQ-CHD-018): `bb deps` upgrades them there, never
# this script, which is part of the chain (socle:REQ-MAJ-008). A refused or failed download is tried again 10, 20, 40
# then 80 s later (socle:REQ-CHD-011). lftp is only published as a package: it comes from the Ubuntu archive as it was at
# UBUNTU_SNAPSHOT, where a package has one version, and apt checks its signature. Copied into each site by `bb copy` (ext_src.edn): change it in auto-core.
#
#   bash tools/ci-tools.sh fd chrome imagemagick inter shellcheck lftp
#
# CI_TOOLS_APT, a directory, keeps the lists and the packages of that archive, for a workflow that caches it.
set -euo pipefail

# shellcheck source=/dev/null
. "$(dirname "$0")/../.github/tool-versions.env"

bin="$HOME/.local/bin"
tmp="$(mktemp -d)"
mkdir -p "$bin"
[ -n "${GITHUB_PATH:-}" ] && echo "$bin" >> "$GITHUB_PATH"

fetch() { # url sha256 file
  local delay
  for delay in 10 20 40 80 0; do
    curl -fsSL --connect-timeout 30 -o "$3" "$1" && break
    [ "$delay" = 0 ] && return 1
    echo "::warning::$1 could not be downloaded, tried again in $delay s"
    sleep "$delay"
  done
  echo "$2  $3" | sha256sum -c --quiet -
}

# The packages `$@`, and what they lack, from the Ubuntu archive at $UBUNTU_SNAPSHOT: they replace a version already there
frozen_packages() {
  local apt="${CI_TOOLS_APT:-$tmp/apt}" delay done=1
  mkdir -p "$apt/lists/partial" "$apt/archives/partial"
  cat > "$tmp/ubuntu.sources" << EOF
Types: deb
URIs: https://snapshot.ubuntu.com/ubuntu/$UBUNTU_SNAPSHOT
Suites: noble noble-updates noble-security
Components: main
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg
EOF
  printf 'Package: %s\nPin: origin snapshot.ubuntu.com\nPin-Priority: 1001\n' "$*" > "$tmp/preferences"
  # apt reads them as its own user
  chmod 755 "$tmp"
  frozen_apt() {
    sudo apt-get -q -o Dir::Etc::sourcelist="$tmp/ubuntu.sources" -o Dir::Etc::sourceparts=- \
      -o Dir::Etc::preferences="$tmp/preferences" -o Dir::Etc::preferencesparts=- \
      -o Dir::State::lists="$apt/lists" -o Dir::Cache::archives="$apt/archives" \
      -o APT::Keep-Downloaded-Packages=true "$@"
  }
  for delay in 10 20 40 80 0; do
    # At this date the archive does not change any more: lists read whole are not read again
    if { [ -f "$apt/$UBUNTU_SNAPSHOT" ] || frozen_apt -o APT::Update::Error-Mode=any update; } \
      && touch "$apt/$UBUNTU_SNAPSHOT" \
      && frozen_apt install -y --allow-downgrades --no-install-recommends "$@"; then
      done=0
      break
    fi
    [ "$delay" = 0 ] && break
    echo "::warning::$* could not be installed from the Ubuntu archive, tried again in $delay s"
    sleep "$delay"
  done
  # apt leaves files of root, some unreadable, that a cache of the workflow could not save
  sudo rm -rf "$apt"/*/partial "$apt"/*/lock
  sudo chown -R "$(id -u)" "$apt"
  [ "$done" = 0 ] && dpkg-query -W "$@"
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
    shellcheck)
      fetch "https://github.com/koalaman/shellcheck/releases/download/v$SHELLCHECK_VERSION/shellcheck-v$SHELLCHECK_VERSION.linux.x86_64.tar.gz" \
        "$SHELLCHECK_SHA256" "$tmp/shellcheck.tgz"
      tar xzf "$tmp/shellcheck.tgz" -C "$tmp"
      cp "$tmp/shellcheck-v$SHELLCHECK_VERSION/shellcheck" "$bin/shellcheck"
      ;;
    lftp)
      frozen_packages lftp
      ;;
    *)
      echo "Unknown tool: $tool" >&2; exit 2
      ;;
  esac
  echo "Installed $tool"
done
