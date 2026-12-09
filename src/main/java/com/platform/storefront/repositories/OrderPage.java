package com.platform.storefront.repositories;

import com.platform.storefront.domain.order.OrderItem;
import java.util.List;
import java.util.Optional;

public record OrderPage(List<OrderItem> items, Optional<String> nextCursor) {}
