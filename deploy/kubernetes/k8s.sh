#!/usr/bin/env bash
# brightforth-ai-service on Kubernetes.   bash k8s.sh build | up | logs | status | render
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
MAIN="$HERE/../../../brightforth/deploy/kubernetes/k8s.sh"
[ -f "$MAIN" ] || { echo "  x Clone the brightforth repository next to this one first" >&2; exit 1; }
case "${1:-}" in
  build|up|logs|render) exec bash "$MAIN" "$1" ai ;;
  status) exec kubectl -n brightforth get pods,services -l app=ai ;;
  *) sed -n '2p' "$0" | sed 's/^# //'; exit 1 ;;
esac
