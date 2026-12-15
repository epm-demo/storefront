resource "aws_cloudwatch_metric_alarm" "dead_letter_depth" {
  alarm_name          = "epm-demo-storefront-dlq-depth"
  alarm_description   = "storefront failed a message 10 times; it is parked in ${aws_sqs_queue.dead_letter.name}."
  namespace           = "AWS/SQS"
  metric_name         = "ApproximateNumberOfMessagesVisible"
  dimensions          = { QueueName = aws_sqs_queue.dead_letter.name }
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [local.foundation["sns/alarms-topic-arn"]]
}

resource "aws_cloudwatch_metric_alarm" "running_tasks" {
  alarm_name          = "epm-demo-storefront-running-tasks"
  alarm_description   = "No storefront task reported CPU for 5 minutes, so none is running."
  namespace           = "AWS/ECS"
  metric_name         = "CPUUtilization"
  dimensions          = { ClusterName = local.foundation["ecs/cluster-name"], ServiceName = aws_ecs_service.service.name }
  statistic           = "SampleCount"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"
  alarm_actions       = [local.foundation["sns/alarms-topic-arn"]]
}
