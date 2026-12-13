#!/bin/bash
set -euo pipefail
PROJECT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
command -v python3 >/dev/null || { echo "Install Python 3 first: brew install python"; exit 1; }
exec python3 "$PROJECT_DIR/scripts/configure_gemini.py"
