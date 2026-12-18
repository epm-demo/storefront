resource "aws_dynamodb_table" "folders" {
  name         = "storefront-folders"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "pk"
  range_key    = "folderId"

  attribute {
    name = "pk"
    type = "S"
  }

  attribute {
    name = "folderId"
    type = "S"
  }

  point_in_time_recovery {
    enabled = true
  }
}

resource "aws_dynamodb_table" "products" {
  name         = "storefront-products"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "productId"

  attribute {
    name = "productId"
    type = "S"
  }

  attribute {
    name = "browseFolderId"
    type = "S"
  }

  attribute {
    name = "browseName"
    type = "S"
  }

  global_secondary_index {
    name            = "by-folder"
    projection_type = "ALL"

    key_schema {
      attribute_name = "browseFolderId"
      key_type       = "HASH"
    }

    key_schema {
      attribute_name = "browseName"
      key_type       = "RANGE"
    }
  }

  point_in_time_recovery {
    enabled = true
  }
}

resource "aws_dynamodb_table" "clients" {
  name         = "storefront-clients"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "clientId"

  attribute {
    name = "clientId"
    type = "S"
  }

  attribute {
    name = "subjectId"
    type = "S"
  }

  global_secondary_index {
    name            = "by-subject"
    projection_type = "ALL"

    key_schema {
      attribute_name = "subjectId"
      key_type       = "HASH"
    }
  }

  point_in_time_recovery {
    enabled = true
  }
}

resource "aws_dynamodb_table" "orders" {
  name         = "storefront-orders"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "clientId"
  range_key    = "orderId"

  attribute {
    name = "clientId"
    type = "S"
  }

  attribute {
    name = "orderId"
    type = "S"
  }

  point_in_time_recovery {
    enabled = true
  }
}

resource "aws_dynamodb_table" "outbox" {
  name         = "storefront-outbox"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "outboxId"

  attribute {
    name = "outboxId"
    type = "S"
  }

  point_in_time_recovery {
    enabled = true
  }
}
