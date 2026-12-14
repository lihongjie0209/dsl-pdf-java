#!/usr/bin/env bash
set -euo pipefail
repository_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$repository_dir"
"${PYTHON:-python3}" -m unittest discover -s native/tests -v
