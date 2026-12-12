package com.platform.storefront.service.catalog;

import com.platform.storefront.domain.product.ProductItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class PriceSelector {

    static final String DEFAULT_PRICE_TYPE_KEY = "<default>";
    private static final int MONEY_SCALE = 2;
    private static final BigDecimal MONEY_LIMIT = BigDecimal.TEN.pow(10);

    public Optional<BigDecimal> basePrice(ProductItem product, String clientPriceTypeId) {
        return forClient(pricesByPriceType(product, UnaryOperator.identity()), clientPriceTypeId);
    }

    public BigDecimal unitPrice(BigDecimal basePrice, BigDecimal coefficient) {
        return basePrice.multiply(coefficient).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal lineTotal(BigDecimal unitPrice, BigDecimal quantity) {
        return unitPrice.multiply(quantity).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public boolean fitsMoneyLimit(BigDecimal unitPrice) {
        return unitPrice.abs().compareTo(MONEY_LIMIT) < 0;
    }

    public Map<String, BigDecimal> unitPricesByPriceType(ProductItem product, BigDecimal coefficient) {
        return pricesByPriceType(product, basePrice -> unitPrice(basePrice, coefficient));
    }

    public Optional<BigDecimal> forClient(Map<String, BigDecimal> pricesByPriceType, String clientPriceTypeId) {
        return Optional.ofNullable(pricesByPriceType.get(DEFAULT_PRICE_TYPE_KEY))
                .map(defaultPrice -> pricesByPriceType.getOrDefault(clientPriceTypeId, defaultPrice));
    }

    private Map<String, BigDecimal> pricesByPriceType(ProductItem product, UnaryOperator<BigDecimal> conversion) {
        var prices = new HashMap<String, BigDecimal>();
        for (var price : Optional.ofNullable(product.getPrices()).orElse(List.of())) {
            var converted = conversion.apply(new BigDecimal(price.getPrice()));
            prices.put(price.getPriceTypeId(), converted);
            if (price.isDefaultPriceType()) {
                prices.put(DEFAULT_PRICE_TYPE_KEY, converted);
            }
        }
        return prices;
    }
}
