package com.platform.storefront.service.catalog;

import static com.platform.storefront.fixture.ItemFixtures.productWithPrices;
import static com.platform.storefront.fixture.ItemFixtures.productWithoutPrices;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceSelectorTest {

    private static final String RETAIL = "retail";
    private static final String WHOLESALE = "wholesale";
    private static final String UNKNOWN = "vip";

    private final PriceSelector priceSelector = new PriceSelector();

    @ParameterizedTest
    @CsvSource({"0.05,0.5,0.03", "1.01,0.5,0.51", "850.00,2,1700.00", "0.01,0.001,0.00"})
    void lineTotal_shouldRoundHalfUpToCents_whenQuantityHasFraction(String unitPrice, String quantity,
            String expected) {
        var result = priceSelector.lineTotal(new BigDecimal(unitPrice), new BigDecimal(quantity));

        assertThat(result).isEqualTo(new BigDecimal(expected));
    }

    @Test
    void unitPrice_shouldUseClientPriceType_whenProductHasIt() {
        var product = productWithPrices(price(RETAIL, "100.00", true), price(WHOLESALE, "80.00", false));

        var result = unitPriceFor(product, WHOLESALE, "1");

        assertThat(result).contains(new BigDecimal("80.00"));
    }

    @Test
    void unitPrice_shouldFallBackToDefaultPriceType_whenClientPriceTypeMissing() {
        var product = productWithPrices(price(RETAIL, "100.00", true), price(WHOLESALE, "80.00", false));

        var result = unitPriceFor(product, UNKNOWN, "1");

        assertThat(result).contains(new BigDecimal("100.00"));
    }

    @Test
    void unitPrice_shouldMultiplyByCoefficientAndRoundToCents_whenUnitIsNotBase() {
        var product = productWithPrices(price(RETAIL, "1.005", true));

        var result = unitPriceFor(product, RETAIL, "12");

        assertThat(result).contains(new BigDecimal("12.06"));
    }

    @Test
    void unitPrice_shouldReturnEmpty_whenNeitherPriceExists() {
        var product = productWithPrices(price(WHOLESALE, "80.00", false));

        var result = unitPriceFor(product, UNKNOWN, "1");

        assertThat(result).isEmpty();
    }

    @Test
    void unitPrice_shouldRoundHalfUp_whenProductIsHalfCent() {
        var result = priceSelector.unitPrice(new BigDecimal("0.25"), new BigDecimal("0.1"));

        assertThat(result).isEqualByComparingTo("0.03");
        assertThat(result.scale()).isEqualTo(2);
    }

    @Test
    void basePrice_shouldReturnEmpty_whenProductHasNoPrices() {
        var product = productWithoutPrices();

        assertThat(priceSelector.basePrice(product, RETAIL)).isEmpty();
    }

    @Test
    void basePrice_shouldPreferClientPriceType_whenItIsNotDefault() {
        var product = productWithPrices(price(RETAIL, "100.00", true), price(WHOLESALE, "80.00", false));

        assertThat(priceSelector.basePrice(product, WHOLESALE)).contains(new BigDecimal("80.00"));
    }

    @Test
    void unitPricesByPriceType_shouldKeyEveryPriceTypeAndDefault_whenProductHasDefaultPrice() {
        var product = productWithPrices(price(RETAIL, "100.00", true), price(WHOLESALE, "80.00", false));

        var result = priceSelector.unitPricesByPriceType(product, new BigDecimal("2"));

        assertThat(result)
                .containsOnlyKeys(RETAIL, WHOLESALE, PriceSelector.DEFAULT_PRICE_TYPE_KEY)
                .containsEntry(RETAIL, new BigDecimal("200.00"))
                .containsEntry(WHOLESALE, new BigDecimal("160.00"))
                .containsEntry(PriceSelector.DEFAULT_PRICE_TYPE_KEY, new BigDecimal("200.00"));
    }

    @Test
    void unitPricesByPriceType_shouldReturnEmpty_whenProductHasNoPrices() {
        var product = productWithoutPrices();

        assertThat(priceSelector.unitPricesByPriceType(product, BigDecimal.ONE)).isEmpty();
    }

    @Test
    void forClient_shouldReturnClientPrice_whenPriceTypePresent() {
        var prices = Map.of(WHOLESALE, new BigDecimal("80.00"),
                PriceSelector.DEFAULT_PRICE_TYPE_KEY, new BigDecimal("100.00"));

        assertThat(priceSelector.forClient(prices, WHOLESALE)).contains(new BigDecimal("80.00"));
    }

    @Test
    void forClient_shouldReturnDefaultPrice_whenClientPriceTypeAbsent() {
        var prices = Map.of(PriceSelector.DEFAULT_PRICE_TYPE_KEY, new BigDecimal("100.00"));

        assertThat(priceSelector.forClient(prices, UNKNOWN)).contains(new BigDecimal("100.00"));
    }

    @Test
    void forClient_shouldReturnEmpty_whenNoClientAndNoDefaultPrice() {
        var prices = Map.of(WHOLESALE, new BigDecimal("80.00"));

        assertThat(priceSelector.forClient(prices, UNKNOWN)).isEmpty();
    }

    @Test
    void forClient_shouldReturnEmpty_whenClientPricePresentButNoDefaultPrice() {
        var prices = Map.of(WHOLESALE, new BigDecimal("80.00"));

        assertThat(priceSelector.forClient(prices, WHOLESALE)).isEmpty();
    }

    @Test
    void basePrice_shouldReturnEmpty_whenProductHasClientPriceButNoDefaultPrice() {
        var product = productWithPrices(price(WHOLESALE, "80.00", false));

        assertThat(priceSelector.basePrice(product, WHOLESALE)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"9999999999.99,true", "0.00,true", "10000000000.00,false", "99999999999.00,false"})
    void fitsMoneyLimit_shouldTellWhetherIntegerPartHasAtMostTenDigits_whenPriceGiven(String price, boolean expected) {
        assertThat(priceSelector.fitsMoneyLimit(new BigDecimal(price))).isEqualTo(expected);
    }

    private Optional<BigDecimal> unitPriceFor(ProductItem product, String priceTypeId, String coefficient) {
        return priceSelector
                .basePrice(product, priceTypeId)
                .map(base -> priceSelector.unitPrice(base, new BigDecimal(coefficient)));
    }

    private static PriceItem price(String priceTypeId, String value, boolean isDefault) {
        return new PriceItem(priceTypeId, value, isDefault);
    }
}
