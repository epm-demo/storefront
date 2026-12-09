package com.platform.storefront.service.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.service.payload.ProductChangedPayload;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductItemsTest {

    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c9e2f0-5a1d-4c38-9e67-0d4b8a3f1c54");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final String FOLDER_ID = "c2a8e6d4-3f1b-4a5c-9d7e-8b0f2a4c6e81";
    private static final String STOREFRONT_NAME = "Sunflower oil, 1 l";

    @Test
    void created_shouldPlaceProductInGivenFolder_whenPlacementAdvised() {
        var placement = new Placement.NewFolderPlacement(STOREFRONT_NAME, "Refined oil.", "root", List.of("Oils"));

        var product = ProductItems.created(change(4, true), placement, FOLDER_ID);

        assertThat(product)
                .extracting(ProductItem::getProductId, ProductItem::getStorefrontName, ProductItem::getDescription,
                        ProductItem::getFolderId, ProductItem::getBrowseFolderId, ProductItem::getVersion)
                .containsExactly(PRODUCT_ID.toString(), STOREFRONT_NAME, "Refined oil.", FOLDER_ID, FOLDER_ID, 4L);
    }

    @Test
    void refreshed_shouldMapUnitsAndPrices_whenSupplierDataChanges() {
        var product = ProductItems.refreshed(stored(), change(5, false));

        assertThat(product.getUnits()).containsExactly(new UnitItem(BOX_UNIT_ID.toString(), "box", "12", false));
        assertThat(product.getPrices()).containsExactly(new PriceItem(PRICE_TYPE_ID.toString(), "9600.00", false));
    }

    @Test
    void refreshed_shouldUseStorefrontNameAsBrowseName_whenDefaultPricePresent() {
        var product = ProductItems.refreshed(stored(), change(5, true));

        assertThat(product.browseName()).contains("sunflower oil, 1 l");
    }

    @Test
    void refreshed_shouldKeepDisplayNameUnchanged_whenBrowseNameIsNormalized() {
        var product = ProductItems.refreshed(stored(), change(5, true));

        assertThat(product.getStorefrontName()).isEqualTo(STOREFRONT_NAME);
    }

    @Test
    void sortKey_shouldLowerCaseWithRootLocale_whenNameHasMixedCase() {
        assertThat(ProductItems.sortKey("TITLE Apple")).isEqualTo("title apple");
    }

    @Test
    void refreshed_shouldLeaveBrowseNameEmpty_whenDefaultPriceMissing() {
        var product = ProductItems.refreshed(stored(), change(5, false));

        assertThat(product.browseName()).isEmpty();
    }

    private static ProductItem stored() {
        return ProductItem.builder()
                .productId(PRODUCT_ID.toString())
                .storefrontName(STOREFRONT_NAME)
                .description("Kept description.")
                .folderId(FOLDER_ID)
                .version(4L)
                .browseFolderId(FOLDER_ID)
                .browseName(STOREFRONT_NAME)
                .build();
    }

    private static ProductChangedPayload change(long version, boolean isDefaultPrice) {
        return new ProductChangedPayload(PRODUCT_ID, "SKU-1001",
                UUID.fromString("e4a07c19-3b5d-4f82-9c16-1d8b6a2f5e73"),
                "Cooking oils", "SUNFLOWER OIL 1L PET", version,
                List.of(new ProductChangedPayload.Unit(BOX_UNIT_ID, "box", "12", false)),
                List.of(new ProductChangedPayload.Price(PRICE_TYPE_ID, "9600.00", isDefaultPrice)));
    }
}
