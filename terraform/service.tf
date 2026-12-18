locals {
  service_name   = "epm-demo-storefront"
  container_name = "storefront"
  container_port = 8080
  context_path   = "/storefront"
  jwt_issuer     = local.foundation["cognito/customers/issuer"]

  environment = {
    SERVER_SERVLET_CONTEXT_PATH       = local.context_path
    STOREFRONT_REDIS_HOST             = local.foundation["cache/endpoint"]
    STOREFRONT_REDIS_PORT             = local.foundation["cache/port"]
    SPRING_DATA_REDIS_SSL_ENABLED     = "true"
    STOREFRONT_REDIS_CONNECT_TIMEOUT  = "2s"
    STOREFRONT_REDIS_TIMEOUT          = "1s"
    STOREFRONT_AWS_ENDPOINT           = ""
    STOREFRONT_AWS_REGION             = data.aws_region.current.region
    STOREFRONT_AWS_ACCESS_KEY_ID      = ""
    STOREFRONT_AWS_SECRET_ACCESS_KEY  = ""
    STOREFRONT_TOPIC_ARN              = local.foundation["sns/events-topic-arn"]
    STOREFRONT_QUEUE_NAME             = aws_sqs_queue.events.name
    STOREFRONT_TABLE_FOLDERS          = aws_dynamodb_table.folders.name
    STOREFRONT_TABLE_PRODUCTS         = aws_dynamodb_table.products.name
    STOREFRONT_TABLE_CLIENTS          = aws_dynamodb_table.clients.name
    STOREFRONT_TABLE_ORDERS           = aws_dynamodb_table.orders.name
    STOREFRONT_TABLE_OUTBOX           = aws_dynamodb_table.outbox.name
    STOREFRONT_JWT_ISSUER_URI         = local.jwt_issuer
    STOREFRONT_JWT_JWK_SET_URI        = "${local.jwt_issuer}/.well-known/jwks.json"
    STOREFRONT_COGNITO_USER_POOL_ID   = local.foundation["cognito/customers/pool-id"]
    STOREFRONT_TRACING_EXPORT_ENABLED = "true"
    STOREFRONT_TRACING_OTLP_ENDPOINT  = local.collector_otlp_traces_url
    STOREFRONT_CACHE_PRODUCT_PAGE_TTL = "30m"
    JAVA_TOOL_OPTIONS                 = "-XX:MaxRAMPercentage=60"
  }

  secrets = {
    ANTHROPIC_API_KEY = data.aws_secretsmanager_secret.anthropic_api_key.arn
  }
}

resource "aws_cloudwatch_log_group" "service" {
  name              = "/ecs/${local.service_name}"
  retention_in_days = 7
}

resource "aws_ssm_parameter" "image_tag" {
  name           = "/epm-demo/storefront/image-tag"
  description    = "Image tag the storefront service runs. Terraform creates it; deploy.yml owns the value."
  type           = "String"
  insecure_value = var.initial_image_tag

  lifecycle {
    ignore_changes = [insecure_value]
  }
}

resource "aws_ecs_task_definition" "service" {
  family                   = local.service_name
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = "256"
  memory                   = "1024"
  execution_role_arn       = aws_iam_role.execution.arn
  task_role_arn            = aws_iam_role.task.arn
  track_latest             = true

  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = "X86_64"
  }

  container_definitions = jsonencode([{
    name         = local.container_name
    image        = "${data.aws_ecr_repository.service.repository_url}:${aws_ssm_parameter.image_tag.insecure_value}"
    essential    = true
    stopTimeout  = 30
    portMappings = [{ containerPort = local.container_port, hostPort = local.container_port, protocol = "tcp" }]
    environment  = [for name, value in local.environment : { name = name, value = value }]
    secrets      = [for name, value_from in local.secrets : { name = name, valueFrom = value_from }]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.service.name
        awslogs-region        = data.aws_region.current.region
        awslogs-stream-prefix = "ecs"
      }
    }
  }, local.collector_container])
}

resource "aws_ecs_service" "service" {
  name                               = local.service_name
  cluster                            = local.foundation["ecs/cluster-arn"]
  task_definition                    = aws_ecs_task_definition.service.arn
  desired_count                      = 1
  deployment_minimum_healthy_percent = 100
  deployment_maximum_percent         = 200
  health_check_grace_period_seconds  = 300
  wait_for_steady_state              = false

  capacity_provider_strategy {
    capacity_provider = "FARGATE_SPOT"
    weight            = 1
  }

  network_configuration {
    subnets          = split(",", local.foundation["subnets/public"])
    security_groups  = [local.foundation["sg/storefront-task"]]
    assign_public_ip = true
  }

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.service.arn
    container_name   = local.container_name
    container_port   = local.container_port
  }

  lifecycle {
    ignore_changes = [desired_count]
  }

  depends_on = [
    aws_lb_listener_rule.service,
    aws_iam_role_policy.task,
    aws_iam_role_policy.execution,
  ]
}
