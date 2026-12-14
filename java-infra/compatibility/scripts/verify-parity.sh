#!/usr/bin/env bash
set -euo pipefail
module_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
repository_dir="$(cd -- "$module_dir/../.." && pwd)"
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
npm ci --prefix "$module_dir" --ignore-scripts --no-audit --no-fund
node --test "$module_dir/compare.test.mjs"
node "$module_dir/reference.mjs"
"$repository_dir/gradlew" -p "$repository_dir" :foundation-compatibility:runReferenceComparison
node "$module_dir/compare.mjs"
