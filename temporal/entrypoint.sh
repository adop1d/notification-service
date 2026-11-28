#!/bin/sh
set -e

exec temporal-server --config-file /config/config.yaml "$@"
