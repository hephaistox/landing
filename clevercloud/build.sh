#!/usr/bin/env bash
# Builds target/landing.jar from the sources, on the Clever Cloud machine.
# Declared in the application: CC_PRE_BUILD_HOOK=bash clevercloud/build.sh
#
# Clever Cloud provides Java: there and in the CI (APP_ID, CI), the build refuses another major version than
# 21, and the Clojure CLI is always the version the CI uses, installed in target-tools/, never the one the
# machine may have (socle:REQ-CHD-012). On a developer's machine, its own Java and CLI are used. Then the same
# command as in development runs. Maven Central and GitHub answer 429 to robots at
# times: downloads are retried, and the build is run again up to 3 times, 30 then 60 s apart. The
# dependencies come through Google's mirror of Maven Central (deps.edn). Until the jar is built by the CI (#226).
set -euo pipefail

cd "$(dirname "$0")/.."

TOOLS="$PWD/target-tools"
CLOJURE_VERSION=1.12.8.1686

JAVA_MAJOR=21

pinned=false
if [ -n "${APP_ID:-}${CI:-}" ]; then
  pinned=true
  java_version="$(java -version 2>&1 | head -n1)"
  case "$java_version" in
    *\"$JAVA_MAJOR.*) echo "Java: $java_version" ;;
    *) echo "Java $JAVA_MAJOR expected, the machine has: $java_version (set CC_JAVA_VERSION=$JAVA_MAJOR)"; exit 1 ;;
  esac
fi

if { $pinned || ! command -v clojure >/dev/null 2>&1; } && [ ! -x "$TOOLS/clojure-$CLOJURE_VERSION/bin/clojure" ]; then
  echo "Installing the Clojure CLI $CLOJURE_VERSION in $TOOLS/clojure-$CLOJURE_VERSION"
  installer="$(mktemp)"
  curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors -o "$installer" \
    "https://github.com/clojure/brew-install/releases/download/$CLOJURE_VERSION/linux-install.sh"
  bash "$installer" --prefix "$TOOLS/clojure-$CLOJURE_VERSION"
  rm -f "$installer"
fi
if $pinned || ! command -v clojure >/dev/null 2>&1; then
  export PATH="$TOOLS/clojure-$CLOJURE_VERSION/bin:$PATH"
fi

# The demonstrators come from webjars on GitHub Packages, which asks for a token even for a public package
# (build.clj, copy-demos!). On Clever Cloud and in the CI, ~/.m2/settings.xml is written from
# GITHUB_PACKAGES_TOKEN, a token that may only read packages (EXPLOITATION.md); a developer's machine keeps
# its own settings.xml.
if $pinned && [ -n "${GITHUB_PACKAGES_TOKEN:-}" ]; then
  mkdir -p "$HOME/.m2"
  umask 077
  cat > "$HOME/.m2/settings.xml" <<SETTINGS
<settings>
  <servers>
    <server>
      <id>github</id>
      <username>${GITHUB_PACKAGES_USER:-${GITHUB_ACTOR:-hephaistox}}</username>
      <password>${GITHUB_PACKAGES_TOKEN}</password>
    </server>
  </servers>
</settings>
SETTINGS
  umask 022
  echo "GitHub Packages: token taken from GITHUB_PACKAGES_TOKEN"
elif $pinned; then
  echo "GITHUB_PACKAGES_TOKEN is not set: the demonstrators cannot be fetched from GitHub Packages"; exit 1
fi

for attempt in 1 2 3; do
  if clojure -T:build uber; then break; fi
  if [ "$attempt" = 3 ]; then echo "The build failed 3 times"; exit 1; fi
  echo "The build failed (attempt $attempt), run again in $((attempt * 30)) s"
  sleep $((attempt * 30))
done
ls -lh target/landing.jar
