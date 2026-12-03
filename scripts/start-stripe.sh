#!/usr/bin/env bash
set -euo pipefail
script_directory="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
if ! command -v python3 >/dev/null 2>&1; then
  printf '%s\n' 'FitCore listener requires Python 3 (standard Ubuntu installation); no extra packages are needed.' >&2
  exit 1
fi
exec python3 "$script_directory/stripe_listener.py" "$@"
