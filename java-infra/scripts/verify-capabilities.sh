#!/usr/bin/env bash
set -euo pipefail
module_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
repository_dir="$(cd -- "$module_dir/.." && pwd)"
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
"$repository_dir/gradlew" -p "$repository_dir" check nativeJar
"$repository_dir/java-yoga/scripts/test-build-pin.sh"
"$repository_dir/java-yoga/scripts/verify-parity.sh"
"$module_dir/compatibility/scripts/verify-parity.sh"
