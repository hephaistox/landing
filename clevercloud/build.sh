#!/usr/bin/env bash
# Builds target/landing.jar from the sources, on the Clever Cloud machine.
# Declared in the application: CC_PRE_BUILD_HOOK=bash clevercloud/build.sh
#
# Clever Cloud provides Java. The Clojure CLI is installed in target-tools/ when missing, then the
# same command as in development runs.
set -euo pipefail

cd "$(dirname "$0")/.."

TOOLS="$PWD/target-tools"

if ! command -v clojure >/dev/null 2>&1; then
  if [ ! -x "$TOOLS/clojure/bin/clojure" ]; then
    echo "Installing the Clojure CLI in $TOOLS/clojure"
    installer="$(mktemp)"
    curl -fsSL -o "$installer" https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh
    bash "$installer" --prefix "$TOOLS/clojure"
    rm -f "$installer"
  fi
  export PATH="$TOOLS/clojure/bin:$PATH"
fi

clojure -T:build uber
ls -lh target/landing.jar
