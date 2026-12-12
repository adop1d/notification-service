package notifications.plan

import future.keywords.contains
import future.keywords.if
import future.keywords.in

required_labels := {"environment", "managed_by", "service"}

labeled_types := {
  "google_artifact_registry_repository",
  "google_cloud_run_v2_service",
  "google_compute_network",
  "google_compute_subnetwork",
  "google_container_cluster",
  "google_container_node_pool",
  "google_secret_manager_secret",
  "google_sql_database_instance",
}

# Every Cloud SQL instance must use private IP only, with no public
# authorized networks.
deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_sql_database_instance"
  change.change.after != null
  ip := change.change.after.settings[_].ip_configuration[_]
  not ip.ipv4_enabled == false
  msg := sprintf("%s: Cloud SQL must set ipv4_enabled=false", [change.address])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_sql_database_instance"
  change.change.after != null
  ip := change.change.after.settings[_].ip_configuration[_]
  not ip.private_network
  msg := sprintf("%s: Cloud SQL must use a private network", [change.address])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_sql_database_instance"
  change.change.after != null
  ip := change.change.after.settings[_].ip_configuration[_]
  some network in ip.authorized_networks
  msg := sprintf("%s: Cloud SQL must not allow authorized public networks", [change.address])
}

# Production databases must be regional (HA).
deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_sql_database_instance"
  change.change.after != null
  labels := change.change.after.settings[_].user_labels
  labels.environment == "production"
  availability := change.change.after.settings[_].availability_type
  availability != "REGIONAL"
  msg := sprintf("%s: production Cloud SQL must use availability_type=REGIONAL", [change.address])
}

# GKE nodes must use shielded, non-legacy, workload-identity metadata.
deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_container_node_pool"
  change.change.after != null
  node := change.change.after.node_config[_]
  not has_secure_boot(node)
  msg := sprintf("%s: GKE node pool must enable secure boot", [change.address])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_container_node_pool"
  change.change.after != null
  node := change.change.after.node_config[_]
  not has_integrity_monitoring(node)
  msg := sprintf("%s: GKE node pool must enable integrity monitoring", [change.address])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_container_node_pool"
  change.change.after != null
  node := change.change.after.node_config[_]
  not has_gke_metadata(node)
  msg := sprintf("%s: GKE node pool must use GKE_METADATA workload identity", [change.address])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_container_node_pool"
  change.change.after != null
  node := change.change.after.node_config[_]
  not node.service_account
  msg := sprintf("%s: GKE node pool must use a dedicated node service account", [change.address])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.type == "google_container_node_pool"
  change.change.after != null
  node := change.change.after.node_config[_]
  node.preemptible == true
  msg := sprintf("%s: GKE node pool must not use preemptible nodes", [change.address])
}

# A public frontend must have a Cloud Run domain mapping.
deny contains msg if {
  some change in input.resource_changes
  change.type == "google_cloud_run_v2_service"
  change.change.after != null
  not has_domain_mapping
  msg := sprintf("%s: Cloud Run service requires a google_cloud_run_domain_mapping", [change.address])
}

has_domain_mapping if {
  some change in input.resource_changes
  change.type == "google_cloud_run_domain_mapping"
}

has_secure_boot(node) if {
  node.shielded_instance_config[_].enable_secure_boot == true
}

has_integrity_monitoring(node) if {
  node.shielded_instance_config[_].enable_integrity_monitoring == true
}

has_gke_metadata(node) if {
  node.workload_metadata_config[_].mode == "GKE_METADATA"
}

# Required labels for cost, ownership, and environment filters.
deny contains msg if {
  change := input.resource_changes[_]
  change.change.after != null
  labeled_types[change.type]
  labels := labels_for(change)
  some key in required_labels
  not labels[key]
  msg := sprintf("%s: missing required label %q", [change.address, key])
}

deny contains msg if {
  change := input.resource_changes[_]
  change.change.after != null
  labeled_types[change.type]
  labels := labels_for(change)
  labels.managed_by != "terraform"
  msg := sprintf("%s: managed_by label must be terraform", [change.address])
}

labels_for(change) := change.change.after.labels if {
  change.change.after.labels
}

labels_for(change) := change.change.after.settings[_].user_labels if {
  change.type == "google_sql_database_instance"
}

labels_for(change) := change.change.after.resource_labels if {
  change.type == "google_container_cluster"
}

labels_for(change) := change.change.after.node_config[_].labels if {
  change.type == "google_container_node_pool"
}
