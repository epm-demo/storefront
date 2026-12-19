resource "aws_lb_target_group" "service" {
  name                 = "epm-demo-storefront-tg"
  port                 = local.container_port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = local.foundation["vpc/id"]
  deregistration_delay = 30
  slow_start           = 120

  load_balancing_algorithm_type = "round_robin"

  health_check {
    protocol            = "HTTP"
    port                = "traffic-port"
    path                = "${local.context_path}/actuator/health/readiness"
    matcher             = "200"
    interval            = 10
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

resource "aws_lb_listener_rule" "service" {
  listener_arn = local.foundation["alb/listener-arn"]
  priority     = 200

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.service.arn
  }

  condition {
    path_pattern {
      values = ["${local.context_path}/*"]
    }
  }

  tags = {
    Service = "storefront"
  }
}

resource "aws_apigatewayv2_integration" "service" {
  api_id                 = local.foundation["apigw/api-id"]
  integration_type       = "HTTP_PROXY"
  integration_method     = "ANY"
  integration_uri        = local.foundation["alb/listener-arn"]
  connection_type        = "VPC_LINK"
  connection_id          = local.foundation["apigw/vpc-link-id"]
  payload_format_version = "1.0"
  timeout_milliseconds   = 30000
}

resource "aws_apigatewayv2_authorizer" "service" {
  name             = "epm-demo-storefront-web"
  api_id           = local.foundation["apigw/api-id"]
  authorizer_type  = "JWT"
  identity_sources = ["$request.header.Authorization"]

  jwt_configuration {
    issuer   = local.jwt_issuer
    audience = [local.web_client_id]
  }
}

resource "aws_apigatewayv2_route" "service" {
  api_id             = local.foundation["apigw/api-id"]
  route_key          = "ANY ${local.context_path}/{proxy+}"
  target             = "integrations/${aws_apigatewayv2_integration.service.id}"
  authorization_type = "JWT"
  authorizer_id      = aws_apigatewayv2_authorizer.service.id
}
