variable "initial_image_tag" {
  description = "Git sha of the image the service starts on when /epm-demo/storefront/image-tag is created. Later applies ignore it: deploy.yml owns the parameter value."
  type        = string

  validation {
    condition     = can(regex("^[0-9a-f]{40}$", var.initial_image_tag))
    error_message = "initial_image_tag must be a full 40-character git commit sha, the tag push-image gives every image."
  }
}
