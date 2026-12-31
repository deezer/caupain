#!/usr/bin/env bash
# Smoke test of the JVM distribution: minimization can strip classes only loaded at runtime.
# Needs network access (Maven Central). Usage: test-jvm-jar.sh <path to bin/caupain of the unzipped distribution>
set -euo pipefail

caupain="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT
cd "$dir"

cat > libs.versions.toml <<'TOML'
[libraries]
okio = "com.squareup.okio:okio:3.0.0"
TOML
# Covers the TOML and YAML parsers
cat > caupain.toml <<'TOML'
[[repositories]]
default = "mavenCentral"
TOML

"$caupain" --version
"$caupain" --list-policies
"$caupain" -i libs.versions.toml -c caupain.toml --no-cache --do-not-check-self-updates \
    -t console -t html -t markdown -t json --output-dir reports
for ext in html md json; do
    grep -q okio "reports/dependencies-update.$ext" || { echo "okio update missing from $ext report" >&2; exit 1; }
done
echo "Smoke test OK"
