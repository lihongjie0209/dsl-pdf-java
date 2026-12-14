#!/usr/bin/env bash
set -euo pipefail
module_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
repository_dir="$(cd -- "$module_dir/.." && pwd)"
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
fixture_dir="${1:-$module_dir/compatibility/fixtures}"
output_dir="${2:-$module_dir/compatibility/output}"
npm ci --prefix "$module_dir/compatibility" --ignore-scripts --no-audit --no-fund
node --test "$module_dir/compatibility/compare.test.mjs"
node "$module_dir/compatibility/reference.mjs" "$fixture_dir" "$output_dir/reference"
"$repository_dir/gradlew" -p "$repository_dir" :yoga-java:test :yoga-java:runFixtures \
  -Pyoga-java.fixtureDir="$fixture_dir" -Pyoga-java.fixtureOutput="$output_dir/java"
node "$module_dir/compatibility/compare.mjs" "$output_dir/reference" "$output_dir/java"
