#!/usr/bin/env bash
set -euo pipefail
module_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
repository_dir="$(cd -- "$module_dir/.." && pwd)"
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
npm ci --prefix "$module_dir/compatibility" --ignore-scripts --no-audit --no-fund
node --test "$module_dir/compatibility/"*.test.mjs
reference_status=0
node "$module_dir/compatibility/reference.mjs" || reference_status=$?
"$repository_dir/gradlew" -p "$repository_dir" :renderer-java:test
java_status=0
"$repository_dir/gradlew" -p "$repository_dir" :renderer-java:runFixtures || java_status=$?
comparison_status=0
node "$module_dir/compatibility/compare.mjs" "$module_dir/compatibility/output/reference" \
  "$module_dir/compatibility/output/java" 0.05 "$module_dir/compatibility/known-differences.json" \
  "$module_dir/compatibility/output/compatibility-report.json" || comparison_status=$?
if (( reference_status || java_status || comparison_status )); then
  printf 'Fixture execution/comparison failed (reference=%s, java=%s, comparison=%s); see compatibility/output/compatibility-report.json\n' "$reference_status" "$java_status" "$comparison_status" >&2
  exit 1
fi
python3 "$module_dir/scripts/verify-pdf-bounds.py"
