-- Temporal schema for PostgreSQL (minimal set for server startup v1.32.2)
CREATE TABLE IF NOT EXISTS schema_version (
  curr_version VARCHAR(255) NOT NULL,
  version_partition BIGINT DEFAULT 0 NOT NULL
);

INSERT INTO schema_version (curr_version, version_partition) VALUES ('0.0', 0) ON CONFLICT DO NOTHING;

-- namespaces
CREATE TABLE IF NOT EXISTS namespaces (
  id UUID NOT NULL PRIMARY KEY DEFAULT gen_random_uuid(),
  name VARCHAR(255) NOT NULL,
  state INT NOT NULL,
  retention VARCHAR(255) NOT NULL,
  notification VARCHAR(255),
  owner_email VARCHAR(255),
  is_global_namespace BOOLEAN NOT NULL DEFAULT FALSE,
  history_archival_state INT NOT NULL,
  history_archival_uri VARCHAR(1024),
  history_archival_status VARCHAR(255),
  visibility_archival_state INT NOT NULL,
  visibility_archival_uri VARCHAR(1024),
  visibility_archival_status VARCHAR(255),
  data BYTEA,
  failover_version BIGINT NOT NULL DEFAULT 0,
  failover_end_time TIMESTAMP WITHOUT TIME ZONE,
  PRIMARY KEY (id)
);

CREATE UNIQUE INDEX IF NOT EXISTS namespaces_name_idx ON namespaces (name);

-- workflow_execution
CREATE TABLE IF NOT EXISTS workflow_execution (
  namespace_id VARCHAR(255) NOT NULL,
  workflow_id VARCHAR(255) NOT NULL,
  run_id VARCHAR(255) NOT NULL,
  first_execution_run_id VARCHAR(255) NOT NULL,
  last_event_task_queue_version INT,
  last_first_event_task_queue_version INT,
  first_execution_task_queue VARCHAR(255),
  state INT NOT NULL,
  status INT NOT NULL,
  status_time TIMESTAMP WITHOUT TIME ZONE,
  start_version VARCHAR(255) NOT NULL,
  last_event_version VARCHAR(255) NOT NULL,
  last_first_event_id BIGINT NOT NULL,
  next_event_id BIGINT NOT NULL,
  last_processed_event_id BIGINT NOT NULL,
  creation_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  last_update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  first_execution_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  expiry_time TIMESTAMP WITHOUT TIME ZONE,
  task_queue VARCHAR(255),
  workflow_type_name VARCHAR(255),
  workflow_run_timeout BIGINT,
  workflow_task_timeout BIGINT,
  default_workflow_task_timeout BIGINT,
  last_worker_identity VARCHAR(255),
  last_update_version VARCHAR(255),
  last_first_event_task_queue VARCHAR(255),
  search_attributes BYTEA,
  memo BYTEA,
  PRIMARY KEY (namespace_id, workflow_id, run_id)
);

CREATE INDEX IF NOT EXISTS workflow_execution_state_idx ON workflow_execution (namespace_id, state);
CREATE INDEX IF NOT EXISTS workflow_execution_first_execution_run_id_idx ON workflow_execution (first_execution_run_id);

-- activity_task
CREATE TABLE IF NOT EXISTS activity_task (
  namespace_id VARCHAR(255) NOT NULL,
  task_queue VARCHAR(255) NOT NULL,
  task_id VARCHAR(255) NOT NULL,
  data BYTEA NOT NULL,
  created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  PRIMARY KEY (task_queue, task_id)
);

-- workflow_task
CREATE TABLE IF NOT EXISTS workflow_task (
  namespace_id VARCHAR(255) NOT NULL,
  task_queue VARCHAR(255) NOT NULL,
  task_id VARCHAR(255) NOT NULL,
  data BYTEA NOT NULL,
  created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  PRIMARY KEY (task_queue, task_id)
);

-- timer_task
CREATE TABLE IF NOT EXISTS timer_task (
  namespace_id VARCHAR(255) NOT NULL,
  data BYTEA NOT NULL,
  expiry_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  PRIMARY KEY (expiry_time)
);

-- signal
CREATE TABLE IF NOT EXISTS signal (
  namespace_id VARCHAR(255) NOT NULL,
  workflow_id VARCHAR(255) NOT NULL,
  run_id VARCHAR(255) NOT NULL,
  signal_id VARCHAR(255) NOT NULL,
  data BYTEA NOT NULL,
  PRIMARY KEY (namespace_id, workflow_id, run_id, signal_id)
);

-- shard
CREATE TABLE IF NOT EXISTS shard (
  namespace_id VARCHAR(255) NOT NULL,
  shard_id INT NOT NULL,
  owner VARCHAR(255),
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  data BYTEA,
  PRIMARY KEY (namespace_id, shard_id)
);

-- task_queue
CREATE TABLE IF NOT EXISTS task_queue (
  namespace_id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  data BYTEA NOT NULL,
  PRIMARY KEY (namespace_id, name)
);

-- task_queue_partition
CREATE TABLE IF NOT EXISTS task_queue_partition (
  namespace_id VARCHAR(255) NOT NULL,
  task_queue VARCHAR(255) NOT NULL,
  partition INT NOT NULL,
  owner VARCHAR(255),
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  data BYTEA,
  PRIMARY KEY (namespace_id, task_queue, partition)
);

-- history_event
CREATE TABLE IF NOT EXISTS history_event (
  shard_id INT NOT NULL,
  branch_token VARCHAR(255) NOT NULL,
  first_event_id BIGINT NOT NULL,
  next_event_id BIGINT NOT NULL,
  data BYTEA NOT NULL,
  PRIMARY KEY (shard_id, branch_token)
);

-- replication_task
CREATE TABLE IF NOT EXISTS replication_task (
  namespace_id VARCHAR(255) NOT NULL,
  task_queue VARCHAR(255) NOT NULL,
  task_id VARCHAR(255) NOT NULL,
  data BYTEA NOT NULL,
  created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  PRIMARY KEY (task_queue, task_id)
);
