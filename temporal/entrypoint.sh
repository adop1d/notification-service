#!/bin/sh
set -e

# Initialize Temporal schema in PostgreSQL before starting the server
/setup-schema.sh

# Start the temporal server with our config
exec temporal-server --config-file /config/config.yaml "$@"
