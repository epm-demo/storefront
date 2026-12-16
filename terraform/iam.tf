locals {
  account_id               = data.aws_caller_identity.current.account_id
  permissions_boundary_arn = "arn:${data.aws_partition.current.partition}:iam::${local.account_id}:policy/epm-demo-ci-boundary-storefront"
}

data "aws_iam_policy_document" "task_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [local.account_id]
    }

    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:${data.aws_partition.current.partition}:ecs:${data.aws_region.current.region}:${local.account_id}:*"]
    }
  }
}

data "aws_iam_policy_document" "execution_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "task" {
  name                 = "epm-demo-storefront-task"
  assume_role_policy   = data.aws_iam_policy_document.task_assume.json
  permissions_boundary = local.permissions_boundary_arn
}

data "aws_iam_policy_document" "task" {
  statement {
    sid       = "PublishEvents"
    actions   = ["sns:Publish"]
    resources = [local.foundation["sns/events-topic-arn"]]
  }

  statement {
    sid = "ConsumeEvents"
    actions = [
      "sqs:GetQueueUrl",
      "sqs:ReceiveMessage",
      "sqs:DeleteMessage",
      "sqs:ChangeMessageVisibility",
      "sqs:GetQueueAttributes",
    ]
    resources = [aws_sqs_queue.events.arn]
  }

  statement {
    sid = "UseCatalogAndOrderTables"
    actions = [
      "dynamodb:GetItem",
      "dynamodb:PutItem",
      "dynamodb:UpdateItem",
      "dynamodb:DeleteItem",
      "dynamodb:Query",
      "dynamodb:Scan",
    ]
    resources = [
      aws_dynamodb_table.folders.arn,
      aws_dynamodb_table.products.arn,
      aws_dynamodb_table.clients.arn,
      aws_dynamodb_table.orders.arn,
      aws_dynamodb_table.outbox.arn,
    ]
  }

  statement {
    sid     = "QueryTableIndexes"
    actions = ["dynamodb:Query"]
    resources = [
      "${aws_dynamodb_table.products.arn}/index/by-folder",
      "${aws_dynamodb_table.clients.arn}/index/by-subject",
    ]
  }

  statement {
    sid       = "RegisterCustomers"
    actions   = ["cognito-idp:AdminCreateUser", "cognito-idp:AdminGetUser"]
    resources = [local.foundation["cognito/customers/pool-arn"]]
  }

  statement {
    sid       = "WriteTraces"
    actions   = ["xray:PutTraceSegments"]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "task" {
  name   = "runtime"
  role   = aws_iam_role.task.id
  policy = data.aws_iam_policy_document.task.json
}

resource "aws_iam_role" "execution" {
  name                 = "epm-demo-storefront-exec"
  assume_role_policy   = data.aws_iam_policy_document.execution_assume.json
  permissions_boundary = local.permissions_boundary_arn
}

data "aws_iam_policy_document" "execution" {
  statement {
    sid       = "AuthenticateToEcr"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid = "PullImage"
    actions = [
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer",
      "ecr:BatchCheckLayerAvailability",
    ]
    resources = [data.aws_ecr_repository.service.arn]
  }

  statement {
    sid       = "WriteLogs"
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.service.arn}:*"]
  }

  statement {
    sid       = "ReadAnthropicApiKey"
    actions   = ["secretsmanager:GetSecretValue"]
    resources = [data.aws_secretsmanager_secret.anthropic_api_key.arn]
  }
}

resource "aws_iam_role_policy" "execution" {
  name   = "task-start"
  role   = aws_iam_role.execution.id
  policy = data.aws_iam_policy_document.execution.json
}
