locals {
  collector_image           = "ghcr.io/open-telemetry/opentelemetry-collector-releases/opentelemetry-collector-contrib:0.165.0"
  collector_otlp_traces_url = "http://127.0.0.1:4318/v1/traces"

  collector_config = {
    extensions = {
      sigv4auth = {
        region  = data.aws_region.current.region
        service = "xray"
      }
    }
    receivers = {
      otlp = { protocols = { http = { endpoint = "127.0.0.1:4318" } } }
    }
    processors = {
      memory_limiter     = { check_interval = "1s", limit_mib = 120, spike_limit_mib = 24 }
      resource_detection = { detectors = ["env", "ecs"], timeout = "2s", override = false }
      batch              = { timeout = "5s" }
      transform = {
        error_mode = "ignore"
        trace_statements = [{
          conditions = ["span.kind == SPAN_KIND_CONSUMER and span.attributes[\"messaging.system\"] == \"sqs\""]
          statements = ["set(span.kind, SPAN_KIND_SERVER)", "delete_key(span.attributes, \"peer.service\")"]
        }]
      }
    }
    exporters = {
      otlp_http = {
        traces_endpoint = "https://xray.${data.aws_region.current.region}.amazonaws.com/v1/traces"
        auth            = { authenticator = "sigv4auth" }
      }
    }
    service = {
      extensions = ["sigv4auth"]
      telemetry = {
        logs    = { level = "warn" }
        metrics = { level = "none" }
      }
      pipelines = {
        traces = {
          receivers  = ["otlp"]
          processors = ["memory_limiter", "transform", "resource_detection", "batch"]
          exporters  = ["otlp_http"]
        }
      }
    }
  }

  collector_container = {
    name              = "otel-collector"
    image             = local.collector_image
    essential         = false
    cpu               = 32
    memoryReservation = 64
    memory            = 160
    command           = ["--config", "env:OTEL_CONFIG"]
    environment = [
      { name = "OTEL_CONFIG", value = yamlencode(local.collector_config) },
      { name = "GOMEMLIMIT", value = "128MiB" },
    ]
    restartPolicy = { enabled = true, restartAttemptPeriod = 60 }
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.service.name
        awslogs-region        = data.aws_region.current.region
        awslogs-stream-prefix = "collector"
      }
    }
  }
}
