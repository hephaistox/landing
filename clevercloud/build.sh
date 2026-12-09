#!/usr/bin/env bash
# Builds target/landing.jar from the sources, on the Clever Cloud machine.
# Declared in the application: CC_PRE_BUILD_HOOK=bash clevercloud/build.sh
#
# Clever Cloud provides Java. The Clojure CLI, at the version the CI uses, is installed in target-tools/ when
# missing, then the same command as in development runs. Maven Central and GitHub answer 429 to robots at
# times: downloads are retried, and the build is run again up to 3 times, 30 then 60 s apart. The
# dependencies come through Google's mirror of Maven Central (deps.edn). Until the jar is built by the CI (#226).
set -euo pipefail

cd "$(dirname "$0")/.."

TOOLS="$PWD/target-tools"
CLOJURE_VERSION=1.12.8.1686

if ! command -v clojure >/dev/null 2>&1; then
  if [ ! -x "$TOOLS/clojure/bin/clojure" ]; then
    echo "Installing the Clojure CLI in $TOOLS/clojure"
    installer="$(mktemp)"
    curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors -o "$installer" \
      "https://github.com/clojure/brew-install/releases/download/$CLOJURE_VERSION/linux-install.sh"
    bash "$installer" --prefix "$TOOLS/clojure"
    rm -f "$installer"
  fi
  export PATH="$TOOLS/clojure/bin:$PATH"
fi

for attempt in 1 2 3; do
  if clojure -T:build uber; then break; fi
  if [ "$attempt" = 3 ]; then echo "The build failed 3 times"; exit 1; fi
  echo "The build failed (attempt $attempt), run again in $((attempt * 30)) s"
  sleep $((attempt * 30))
done
ls -lh target/landing.jar
