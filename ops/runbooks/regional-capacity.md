# Regional capacity and degradation runbook

The system runs in one region with zonal redundancy. There is no automatic
cross-region failover; a regional loss is a rebuild from Terraform, backups,
and the pinned digests.

## Detection

- Node pressure: `kubectl get nodes`, `kubectl describe node` for
  `MemoryPressure`, `DiskPressure`, or `PIDPressure`.
- Pending pods, `FailedScheduling`, HPA at maximum, Cloud SQL CPU/connections,
  Pub/Sub backlog, Cloud Run 429s, and load balancer 5xx.
- Quota errors in GKE events or Cloud SQL logs.

## Quota exhaustion

1. Identify the quota: GKE CPUs, Cloud SQL connections, Pub/Sub throughput,
   Cloud Run instances, or external IPs.
2. Raise the quota with the project owner; do not silently reduce replicas
   below the PDB.
3. Short-term: scale the node pool, reduce worker concurrency, or shed
   non-critical traffic. Keep API capacity ahead of workers.
4. Record the quota, request ID, and new limit.

## Node pressure

1. Cordon and drain the affected node; PDBs keep one API and one worker
   available.
2. If pods stay pending, add a node or move the workload to a healthy zone.
3. Check that the collector and Temporal components are not co-located on the
   failing node.
4. Do not delete a node running the only healthy Temporal history pod.

## Regional degradation

1. Confirm the region is degraded, not a single zone.
2. Protect the frontend first: keep the static frontend available and show a
   maintenance response from the API if needed.
3. Recover in order: frontend, API, worker/collector, Temporal, database.
4. For a full regional loss, rebuild in the secondary region from Terraform
   and restore the latest backups; update DNS only after the health gates.
5. Accepted schedules remain in the restored database and Temporal namespace;
   verify counts before reopening traffic.

## Rollback

If a capacity change caused the incident, revert the node pool or HPA change
and scale back to the last known-good size. Keep the previous Cloud Run
revision and backend digests available.

## Escalation

On-call backend engineer first, then the platform owner for quota or node
issues, and the engineering lead for a regional rebuild. Record the timeline
and capacity numbers in `ops/drills/evidence-template.md`.
