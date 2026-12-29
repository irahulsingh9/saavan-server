#!/usr/bin/env bash
set -euo pipefail
# Local run helper (Linux/macOS). Loads .env if present.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [ -f "$ROOT/.env" ]; then
  set -a; . "$ROOT/.env"; set +a
fi
cd "$ROOT"
mvn -pl server-spring spring-boot:run
