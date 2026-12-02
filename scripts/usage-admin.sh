#!/usr/bin/env bash


# Usage:
#   scripts/usage-admin.sh show --workspace=K7M2QX
#   scripts/usage-admin.sh grant-bonus --workspace=K7M2QX --amount=50 \
#       --reason="Goodwill for outage, ticket OPS-123" --operator=you@example.com
#
# Environment:
#   APP_JAR   path to the built jar (default: target/patient-forms-1.0.0.jar)
#   JAVA      java executable (default: java on PATH, else a mise-installed JDK as on Railway)
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <command> [--option=value ...]   (run '$0 help' for commands)" >&2
  exit 2
fi

COMMAND="$1"
shift
APP_JAR="${APP_JAR:-target/patient-forms-1.0.0.jar}"

if [[ -z "${JAVA:-}" ]]; then
  if command -v java >/dev/null 2>&1; then
    JAVA=java
  else
    JAVA=$(ls -d /mise/installs/java/*/bin/java 2>/dev/null | head -n 1 || true)
  fi
fi
if [[ -z "$JAVA" ]]; then
  echo "java not found: set JAVA=/path/to/bin/java" >&2
  exit 2
fi

exec "$JAVA" -jar "$APP_JAR" \
  --server.port=0 \
  --spring.main.banner-mode=off \
  --usage-admin.command="$COMMAND" \
  "$@"
