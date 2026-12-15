data "aws_caller_identity" "current" {}

data "aws_partition" "current" {}

data "aws_region" "current" {}

locals {
  foundation_path = "/epm-demo/foundation"
  required_foundation_parameters = formatlist("${local.foundation_path}/%s", [
    "vpc/id",
    "subnets/public",
    "sg/storefront-task",
    "ecs/cluster-name",
    "ecs/cluster-arn",
    "sns/events-topic-arn",
    "sns/alarms-topic-arn",
    "alb/listener-arn",
    "apigw/api-id",
    "apigw/vpc-link-id",
    "cognito/customers/pool-id",
    "cognito/customers/pool-arn",
    "cognito/customers/issuer",
    "cache/endpoint",
    "cache/port",
  ])

  foundation = zipmap(
    [for name in data.aws_ssm_parameters_by_path.foundation.names : trimprefix(name, "${local.foundation_path}/")],
    nonsensitive(data.aws_ssm_parameters_by_path.foundation.values),
  )

  web_client_id_parameter = "/epm-demo/storefront-web/web-client-id"
  web_client_id = nonsensitive(
    data.aws_ssm_parameters_by_path.storefront_web.values[index(data.aws_ssm_parameters_by_path.storefront_web.names, local.web_client_id_parameter)]
  )
}

data "aws_ssm_parameters_by_path" "foundation" {
  path      = local.foundation_path
  recursive = true

  lifecycle {
    postcondition {
      condition     = length(setsubtract(local.required_foundation_parameters, self.names)) == 0
      error_message = "Missing foundation SSM parameters: ${join(", ", sort(setsubtract(local.required_foundation_parameters, self.names)))}. Apply epm-demo/infra foundation first."
    }
  }
}

data "aws_ssm_parameters_by_path" "storefront_web" {
  path = "/epm-demo/storefront-web"

  lifecycle {
    postcondition {
      condition     = contains(self.names, local.web_client_id_parameter)
      error_message = "Missing SSM parameter ${local.web_client_id_parameter}. Apply epm-demo/storefront-web terraform first: the storefront gateway authorizer accepts only that client's tokens."
    }
  }
}

data "aws_ecr_repository" "service" {
  name = "epm-demo/storefront"
}

data "aws_secretsmanager_secret" "anthropic_api_key" {
  name = "epm-demo/anthropic-api-key"
}
