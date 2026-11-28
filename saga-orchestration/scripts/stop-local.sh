#!/usr/bin/env bash
# Stops the services started by start-local.sh (by port).
#   --infra  also stop Docker containers (database data is kept)
#   --reset  also stop Docker containers AND delete all data (fresh databases next start)
set -uo pipefail
cd "$(dirname "$0")/.."

PORTS=(8081 8082 8083 8084 )

for port in "${PORTS[@]}"; do
  if command -v taskkill > /dev/null 2>&1; then
    # Windows (Git Bash): find the PID listening on the port and kill its process tree
    pid=$(netstat -ano | grep -E "[:.]$port[[:space:]].*LISTENING" | awk '{print $NF}' | head -n1)
    [ -n "${pid:-}" ] && taskkill //F //T //PID "$pid" > /dev/null && echo "stopped :$port (pid $pid)"
  else
    pids=$(lsof -ti tcp:"$port" 2>/dev/null || true)
    [ -n "$pids" ] && kill $pids && echo "stopped :$port"
  fi
done

case "${1:-}" in
  --infra) docker compose down ;;
  --reset) docker compose down -v && echo "databases and Kafka data deleted" ;;
esac
