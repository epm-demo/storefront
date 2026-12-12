package com.platform.storefront.service.catalog;

import static com.platform.storefront.fixture.ItemFixtures.productBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.CachedProduct;
import com.platform.storefront.cache.CachedUnit;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.dto.ProductUnitDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CatalogMapperTest {

    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final UUID FOLDER_ID = UUID.fromString("c2a8e6d4-3f1b-4a5c-9d7e-8b0f2a4c6e81");
    private static final UUID BASE_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c25d8f-3e1a-4f92-9c06-7a4b0e3d8f23");
    private static final String RETAIL = "retail";
    private static final String WHOLESALE = "wholesale";

    @Spy
    private PriceSelector priceSelector = new PriceSelector();

    @InjectMocks
    private CatalogMapper mapper;

    @Test
    void toTreeDto_shouldMapNestedFolders_whenTreeHasChildren() {
        var child = new CachedFolder(FOLDER_ID, "Oils", List.of());
        var root = new CachedFolder(UUID.randomUUID(), "Grocery", List.of(child));

        var dto = mapper.toTreeDto(List.of(root));

        assertThat(dto.getFolders()).hasSize(1);
        assertThat(dto.getFolders().get(0).getName()).isEqualTo("Grocery");
        assertThat(dto.getFolders().get(0).getChildren()).extracting("id", "name")
                .containsExactly(
                        tuple(FOLDER_ID, "Oils"));
    }

    @Test
    void toCached_shouldPrecomputeUnitPricesPerPriceType_whenProductHasUnitsAndPrices() {
        var product = productItem();

        var cached = mapper.toCached(product);

        assertThat(cached.id()).isEqualTo(PRODUCT_ID);
        assertThat(cached.name()).isEqualTo("Sunflower oil");
        assertThat(cached.folderId()).isEqualTo(FOLDER_ID);
        assertThat(cached.units()).hasSize(2);
        var box = cached.units().get(1);
        assertThat(box.unitId()).isEqualTo(BOX_UNIT_ID);
        assertThat(box.coefficient()).isEqualByComparingTo("12");
        assertThat(box.base()).isFalse();
        assertThat(box.pricesByPriceType().get(WHOLESALE)).isEqualByComparingTo("960.00");
    }

    @Test
    void toCached_shouldProduceNoUnits_whenProductHasNoUnits() {
        var product = productItem();
        product.setUnits(null);

        assertThat(mapper.toCached(product).units()).isEmpty();
    }

    @Test
    void toDto_shouldUseClientPriceTypePrice_whenProductHasIt() {
        var dto = mapper.toDto(mapper.toCached(productItem()), WHOLESALE);

        assertThat(dto).isPresent();
        assertThat(dto.get().getUnits())
                .extracting(ProductUnitDto::getUnitId, ProductUnitDto::getUnitPrice)
                .containsExactly(
                        tuple(BASE_UNIT_ID, "80.00"),
                        tuple(BOX_UNIT_ID, "960.00"));
    }

    @Test
    void toDto_shouldUseDefaultPrice_whenClientPriceTypeMissing() {
        var dto = mapper.toDto(mapper.toCached(productItem()), "vip");

        assertThat(dto.orElseThrow().getUnits())
                .extracting(ProductUnitDto::getUnitPrice)
                .containsExactly("100.00", "1200.00");
    }

    @Test
    void toDto_shouldMapProductFieldsAndUnitFields_whenPriceAvailable() {
        var dto = mapper.toDto(mapper.toCached(productItem()), RETAIL).orElseThrow();

        assertThat(dto.getId()).isEqualTo(PRODUCT_ID);
        assertThat(dto.getName()).isEqualTo("Sunflower oil");
        assertThat(dto.getDescription()).isEqualTo("Refined");
        assertThat(dto.getFolderId()).isEqualTo(FOLDER_ID);
        var box = dto.getUnits().get(1);
        assertThat(box.getName()).isEqualTo("Box");
        assertThat(box.getCoefficient()).isEqualTo("12");
        assertThat(box.getBase()).isFalse();
    }

    @Test
    void toDto_shouldReturnEmpty_whenAnyUnitHasNoPriceForClient() {
        var unit = new CachedUnit(BASE_UNIT_ID, "Piece", BigDecimal.ONE, true, Map.of(WHOLESALE, new BigDecimal("80")));
        var product = new CachedProduct(PRODUCT_ID, "Oil", "d", FOLDER_ID, List.of(unit));

        assertThat(mapper.toDto(product, RETAIL)).isEmpty();
    }

    @Test
    void toDto_shouldReturnEmpty_whenProductHasClientPriceButNoDefaultPrice() {
        var product = productItem();
        product.setPrices(List.of(new PriceItem(WHOLESALE, "80.00", false)));

        assertThat(mapper.toDto(mapper.toCached(product), WHOLESALE)).isEmpty();
    }

    @Test
    void toDto_shouldReturnEmpty_whenClientUnitPriceExceedsMoneyLimit() {
        var product = productItem();
        product.setPrices(List.of(new PriceItem(RETAIL, "900000000.00", true)));

        assertThat(mapper.toDto(mapper.toCached(product), RETAIL)).isEmpty();
    }

    @Test
    void toPageDto_shouldSkipProductsWithoutPrice_whenPageMixesAvailability() {
        var priced = mapper.toCached(productItem());
        var unit = new CachedUnit(BASE_UNIT_ID, "Piece", BigDecimal.ONE, true, Map.of(WHOLESALE, new BigDecimal("80")));
        var unpriced = new CachedProduct(UUID.randomUUID(), "Other", "d", FOLDER_ID, List.of(unit));

        var page = mapper.toPageDto(new CachedPage(List.of(unpriced, priced), Optional.empty()), RETAIL);

        assertThat(page.getItems()).extracting("id").containsExactly(PRODUCT_ID);
    }

    @Test
    void toPageDto_shouldCarryNextCursor_whenPageHasOne() {
        var page = mapper.toPageDto(new CachedPage(List.of(), Optional.of("cursor-1")), RETAIL);

        assertThat(page.getNextCursor()).isEqualTo("cursor-1");
    }

    @Test
    void toPageDto_shouldLeaveNextCursorNull_whenPageHasNone() {
        var page = mapper.toPageDto(new CachedPage(List.of(), Optional.empty()), RETAIL);

        assertThat(page.getNextCursor()).isNull();
    }

    private static ProductItem productItem() {
        return productBuilder(PRODUCT_ID)
                .storefrontName("Sunflower oil")
                .description("Refined")
                .folderId(FOLDER_ID.toString())
                .units(List.of(
                        new UnitItem(BASE_UNIT_ID.toString(), "Piece", "1", true),
                        new UnitItem(BOX_UNIT_ID.toString(), "Box", "12", false)))
                .prices(List.of(
                        new PriceItem(RETAIL, "100.00", true),
                        new PriceItem(WHOLESALE, "80.00", false)))
                .build();
    }
}
