locals {
  cpu_target_percent = 40
}

resource "aws_appautoscaling_target" "service" {
  service_namespace  = "ecs"
  scalable_dimension = "ecs:service:DesiredCount"
  resource_id        = "service/${local.foundation["ecs/cluster-name"]}/${aws_ecs_service.service.name}"
  min_capacity       = 1
  max_capacity       = 3

  tags = {
    Service = "storefront"
  }
}

resource "aws_appautoscaling_policy" "cpu" {
  name               = "${local.service_name}-cpu-${local.cpu_target_percent}"
  policy_type        = "TargetTrackingScaling"
  service_namespace  = aws_appautoscaling_target.service.service_namespace
  scalable_dimension = aws_appautoscaling_target.service.scalable_dimension
  resource_id        = aws_appautoscaling_target.service.resource_id

  target_tracking_scaling_policy_configuration {
    target_value       = local.cpu_target_percent
    scale_out_cooldown = 150
    scale_in_cooldown  = 60

    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
  }
}

locals {
  peak_capacity = {
    before-peak = { schedule = "cron(10 0/2 * * ? *)", min_capacity = 2 }
    after-peak  = { schedule = "cron(40 0/2 * * ? *)", min_capacity = 1 }
  }
}

resource "aws_appautoscaling_scheduled_action" "peak" {
  for_each = local.peak_capacity

  name               = "${local.service_name}-${each.key}"
  service_namespace  = aws_appautoscaling_target.service.service_namespace
  scalable_dimension = aws_appautoscaling_target.service.scalable_dimension
  resource_id        = aws_appautoscaling_target.service.resource_id
  schedule           = each.value.schedule
  timezone           = "UTC"

  scalable_target_action {
    min_capacity = each.value.min_capacity
    max_capacity = aws_appautoscaling_target.service.max_capacity
  }
}
