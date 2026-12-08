# WebSocket incident runbook

Each API replica owns the sockets it accepted and subscribes to its own Pub/Sub
subscription. Presence rows decide which replica writes a delivery; a frame is
written only when the owner session is local.

## Detection

- `websocket_connections_active`, event-loop lag, WS auth failures, and
  delivery p95 alerts.
- Pub/Sub `num_undelivered_messages` and `oldest_unacked_message_age` for
  `ws-delivery-*`.
- Logs: `websocket_rejected`, `auth_failure`, `rate_limited`, and
  `delivery_write_failed` (no user content).

## Socket storm or reconnect loop

1. Confirm whether the pressure is legitimate (a deploy) or abusive (one IP or
   one identity reconnecting).
2. Scale the API deployment: `kubectl -n notifications scale deployment/
   backend-api --replicas=<n>`; HPA also reacts to CPU.
3. Rate limits protect the handshake. If one identity or IP dominates, block
   it at Cloud Armor; do not raise limits during the incident.
4. If event-loop lag stays above one second, reduce worker concurrency or shed
   load; blocking JDBC calls are the usual cause.
5. Rolling restarts drain sockets; clients reconnect with backoff. Do not
   delete pods all at once.

## Cross-replica delivery failures

1. Check that every API pod has a distinct `POD_NAME` and its own
   `ws-delivery-<instance>` subscription.
2. For a missing frame, search `delivery.outcome`:
   - `no_local_session`: presence points at another replica; verify that
     replica is running and subscribed.
   - `not_sending`: the workflow did not mark the row `sending`; inspect
     Temporal.
   - `cancel_or_failure_won`: the row was cancelled or failed before delivery;
     this is correct.
3. Delete stale presence rows only after the owning pod is gone; the heartbeat
   expires them automatically.
4. If one replica is isolated, restart it and confirm it re-subscribes before
   accepting sockets.

## Recovery verification

- A new WebSocket connects with the `bearer` subprotocol and receives a
  scheduled notification within five seconds.
- No orphan `sending` rows older than the retry window.
- Pub/Sub backlog drains and oldest age returns below 60 seconds.

## Escalation

On-call backend engineer, then engineering lead after 15 minutes. Escalate to
the network/Cloud Armor owner if the source is abusive or the load balancer is
dropping upgrades.
