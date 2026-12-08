package notifications.plan

import future.keywords.if

test_private_sql_and_labels_pass if {
  result := deny with input as {"resource_changes": [
    {
      "address": "module.cloudsql.google_sql_database_instance.app",
      "type": "google_sql_database_instance",
      "change": {"after": {
        "settings": [{
          "availability_type": "REGIONAL",
          "ip_configuration": [{
            "ipv4_enabled": false,
            "private_network": "projects/p/global/networks/n",
          }],
          "user_labels": {
            "environment": "production",
            "managed_by": "terraform",
            "service": "notifications",
          },
        }],
      }},
    },
    {
      "address": "module.cloud_run.google_cloud_run_v2_service.frontend",
      "type": "google_cloud_run_v2_service",
      "change": {"after": {"labels": {
        "environment": "production",
        "managed_by": "terraform",
        "service": "notifications",
      }}},
    },
    {
      "address": "module.cloud_run.google_cloud_run_domain_mapping.frontend",
      "type": "google_cloud_run_domain_mapping",
      "change": {"after": {}},
    },
  ]}
  count(result) == 0
}

test_public_sql_is_denied if {
  result := deny with input as {"resource_changes": [{
    "address": "sql",
    "type": "google_sql_database_instance",
    "change": {"after": {"settings": [{
      "availability_type": "ZONAL",
      "ip_configuration": [{"ipv4_enabled": true}],
      "user_labels": {"environment": "staging", "managed_by": "terraform", "service": "notifications"},
    }]}},
  }]}
  count(result) > 0
}

test_public_node_pool_is_denied if {
  result := deny with input as {"resource_changes": [{
    "address": "pool",
    "type": "google_container_node_pool",
    "change": {"after": {
      "node_config": [{
        "service_account": "sa@p.iam.gserviceaccount.com",
        "preemptible": true,
        "shielded_instance_config": [{"enable_secure_boot": false, "enable_integrity_monitoring": false}],
        "workload_metadata_config": [{"mode": "GCE_METADATA"}],
        "labels": {"environment": "staging", "managed_by": "terraform", "service": "notifications"},
      }],
    }},
  }]}
  count(result) > 0
}

test_missing_domain_mapping_is_denied if {
  result := deny with input as {"resource_changes": [{
    "address": "frontend",
    "type": "google_cloud_run_v2_service",
    "change": {"after": {"labels": {
      "environment": "staging",
      "managed_by": "terraform",
      "service": "notifications",
    }}},
  }]}
  count(result) > 0
}

test_missing_label_is_denied if {
  result := deny with input as {"resource_changes": [{
    "address": "network",
    "type": "google_compute_network",
    "change": {"after": {"labels": {"environment": "staging", "managed_by": "terraform"}}},
  }]}
  count(result) > 0
}
