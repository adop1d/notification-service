#!/bin/sh
set -e

cat > /tmp/temporal-config.yaml <<'EOF'
persistence:
  defaultStore: default
  visibilityStore: visibility
  numHistoryShards: 4
  datastores:
    default:
      sql:
        pluginName: postgres12
        connectProtocol: tcp
        connectAddr: postgres:5432
        user: notifications
        password: notifications
        databaseName: notifications
    visibility:
      sql:
        pluginName: postgres12
        connectProtocol: tcp
        connectAddr: postgres:5432
        user: notifications
        password: notifications
        databaseName: notifications
services:
  frontend:
    rpc:
      server:
        host: 0.0.0.0
        port: 7233
  history:
  matching:
  worker:
EOF

exec temporal-server --config-file /tmp/temporal-config.yaml start
