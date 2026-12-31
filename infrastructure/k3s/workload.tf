data "aws_ssm_parameter" "trust_anchor_arn" {
  name = "/ahara/machines/trust-anchor-arn"
}

data "aws_ssm_parameter" "profile_arn" {
  name = "/ahara/machines/profile-arn"
}

data "aws_ssm_parameter" "entry_role_arn" {
  name = "/ahara/machines/entry-role-arn"
}

data "aws_ssm_parameter" "backend_role_arn" {
  name = "/ahara/machines/workloads/airwave/backend/role-arn"
}

resource "kubernetes_namespace_v1" "airwave" {
  metadata {
    name = "airwave"
    labels = {
      "app.kubernetes.io/managed-by" = "terraform"
      "app.kubernetes.io/part-of"    = "airwave"
    }
  }
}

resource "kubernetes_persistent_volume_claim_v1" "data" {
  wait_until_bound = false

  metadata {
    name      = "airwave-data"
    namespace = kubernetes_namespace_v1.airwave.metadata[0].name
  }

  spec {
    access_modes       = ["ReadWriteOnce"]
    storage_class_name = "local-path"
    resources {
      requests = {
        storage = "2Gi"
      }
    }
  }
}

resource "kubernetes_deployment_v1" "backend" {
  metadata {
    name      = "airwave-backend"
    namespace = kubernetes_namespace_v1.airwave.metadata[0].name
    labels = {
      "app.kubernetes.io/name"    = "airwave-backend"
      "app.kubernetes.io/part-of" = "airwave"
    }
  }

  spec {
    replicas = 1

    # Single-node hostNetwork deployment: old pod must release :7882 before the
    # replacement binds.
    strategy {
      type = "Recreate"
    }

    selector {
      match_labels = {
        "app.kubernetes.io/name" = "airwave-backend"
      }
    }

    template {
      metadata {
        labels = {
          "app.kubernetes.io/name"    = "airwave-backend"
          "app.kubernetes.io/part-of" = "airwave"
        }
      }

      spec {
        priority_class_name = "apps-standard"
        host_network        = true
        dns_policy          = "ClusterFirstWithHostNet"

        container {
          name              = "backend"
          image             = "ghcr.io/chris-arsenault/airwave/backend:${var.image_tag}"
          image_pull_policy = "Always"

          port {
            name           = "http"
            container_port = 7882
            protocol       = "TCP"
          }

          env {
            name  = "RUST_LOG"
            value = "airwave_server=info"
          }
          env {
            name  = "AIRWAVE_COLLECTOR_URL"
            value = "https://collector.local.ahara.io:8443"
          }
          env {
            name  = "AWS_REGION"
            value = "us-east-1"
          }
          env {
            name  = "AWS_DEFAULT_REGION"
            value = "us-east-1"
          }
          env {
            name  = "AWS_SDK_LOAD_CONFIG"
            value = "1"
          }
          env {
            name  = "AWS_RA_BACKEND_WORKLOAD_ID"
            value = "spiffe://ahara/airwave/backend"
          }
          env {
            name  = "AWS_RA_BACKEND_ENROLLMENT_URL"
            value = "https://trust.local.ahara.io:8443"
          }
          env {
            name  = "AWS_RA_BACKEND_TRUST_ANCHOR_ARN"
            value = data.aws_ssm_parameter.trust_anchor_arn.value
          }
          env {
            name  = "AWS_RA_BACKEND_PROFILE_ARN"
            value = data.aws_ssm_parameter.profile_arn.value
          }
          env {
            name  = "AWS_RA_BACKEND_ENTRY_ROLE_ARN"
            value = data.aws_ssm_parameter.entry_role_arn.value
          }
          env {
            name  = "AWS_RA_BACKEND_ROLE_ARN"
            value = data.aws_ssm_parameter.backend_role_arn.value
          }
          env {
            name  = "AWS_RA_BACKEND_CERT_DIR"
            value = "/data/aws-identity"
          }
          env {
            name  = "AWS_RA_BACKEND_SECRET_AIRWAVE_COLLECTOR_TOKEN"
            value = "/ahara/airwave/collector/api-token"
          }

          volume_mount {
            name       = "music"
            mount_path = "/mnt/music"
            read_only  = true
          }

          volume_mount {
            name       = "data"
            mount_path = "/data"
          }

          readiness_probe {
            http_get {
              path = "/api/health"
              port = 7882
            }
            initial_delay_seconds = 5
            period_seconds        = 10
            timeout_seconds       = 5
          }

          liveness_probe {
            http_get {
              path = "/api/health"
              port = 7882
            }
            initial_delay_seconds = 60
            period_seconds        = 30
            timeout_seconds       = 5
          }

          resources {
            requests = {
              cpu    = "50m"
              memory = "64Mi"
            }
            limits = {
              cpu    = "1000m"
              memory = "512Mi"
            }
          }
        }

        volume {
          name = "music"
          host_path {
            path = "/mnt/data/shares/music"
            type = "Directory"
          }
        }

        volume {
          name = "data"
          persistent_volume_claim {
            claim_name = kubernetes_persistent_volume_claim_v1.data.metadata[0].name
          }
        }
      }
    }
  }
}

resource "kubernetes_deployment_v1" "frontend" {
  metadata {
    name      = "airwave-frontend"
    namespace = kubernetes_namespace_v1.airwave.metadata[0].name
    labels = {
      "app.kubernetes.io/name"    = "airwave-frontend"
      "app.kubernetes.io/part-of" = "airwave"
    }
  }

  spec {
    replicas = 1

    strategy {
      type = "Recreate"
    }

    selector {
      match_labels = {
        "app.kubernetes.io/name" = "airwave-frontend"
      }
    }

    template {
      metadata {
        labels = {
          "app.kubernetes.io/name"    = "airwave-frontend"
          "app.kubernetes.io/part-of" = "airwave"
        }
      }

      spec {
        priority_class_name = "apps-standard"
        host_network        = true
        dns_policy          = "ClusterFirstWithHostNet"

        container {
          name              = "frontend"
          image             = "ghcr.io/chris-arsenault/airwave/frontend:${var.image_tag}"
          image_pull_policy = "Always"

          port {
            name           = "http"
            container_port = 7880
            protocol       = "TCP"
          }

          readiness_probe {
            http_get {
              path = "/"
              port = 7880
            }
            initial_delay_seconds = 3
            period_seconds        = 10
            timeout_seconds       = 5
          }

          liveness_probe {
            http_get {
              path = "/"
              port = 7880
            }
            initial_delay_seconds = 10
            period_seconds        = 30
            timeout_seconds       = 5
          }

          resources {
            requests = {
              cpu    = "25m"
              memory = "32Mi"
            }
            limits = {
              cpu    = "500m"
              memory = "128Mi"
            }
          }
        }
      }
    }
  }
}
