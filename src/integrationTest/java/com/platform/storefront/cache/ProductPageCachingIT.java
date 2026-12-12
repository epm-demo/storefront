package com.platform.storefront.cache;

import static com.platform.storefront.support.ItemFixtures.PRICE_TYPE_ID;
import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.ItemFixtures.product;
import static com.platform.storefront.support.SupplierEvents.BASE_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static com.platform.storefront.support.SupplierEvents.WHOLESALE_PRICE_TYPE_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.FolderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class ProductPageCachingIT extends IntegrationTest {

    private static final String FOLDER_ID = FolderIds.of(Folders.ROOT_ID, "Cooking oils");
    private static final String PRODUCTS_URI = "/folders/{folderId}/products";
    private static final String NAME = "Sunflower oil";

    @Autowired
    private FolderRepository folderRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ClientRepository clientRepository;

    private ClientItem wholesaleClient;
    private ProductItem stored;

    @BeforeEach
    void setUp() {
        folderRepository.createIfAbsent(new FolderItem(FOLDER_ID, "Cooking oils", Folders.ROOT_ID));
        wholesaleClient = newClient(WHOLESALE_PRICE_TYPE_ID);
        clientRepository.save(wholesaleClient);
        stored = product(UUID.randomUUID().toString(), FOLDER_ID, NAME,
                List.of(new UnitItem(BASE_UNIT_ID, "bottle", "1", true)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true),
                        new PriceItem(WHOLESALE_PRICE_TYPE_ID, "790.00", false)));
        productRepository.createIfAbsent(stored);
    }

    @Test
    void listFolderProducts_shouldServeFromCache_whenPageCached() {
        listProducts(wholesaleClient);
        renameInDynamoDbOnly("Renamed oil");

        var page = listProducts(wholesaleClient);

        assertThat(firstProduct(page).get("name").asString()).isEqualTo(NAME);
    }

    @Test
    void listFolderProducts_shouldServeOwnPriceFromCache_whenPageCachedByClientOfOtherPriceType() {
        listProducts(wholesaleClient);
        renameInDynamoDbOnly("Renamed oil");
        var retailClient = newClient(DEFAULT_PRICE_TYPE_ID);
        clientRepository.save(retailClient);

        var page = listProducts(retailClient);

        assertThat(List.of(firstProduct(page).get("name").asString(), unitPrice(page)))
                .containsExactly(NAME, "850.00");
    }

    @Test
    void productChanged_shouldEvictFolderPages_whenProductWritten() {
        var retailClient = newClient(PRICE_TYPE_ID);
        clientRepository.save(retailClient);
        listProducts(retailClient);
        var change = ProductChange.newProduct(stored.getProductId()).withVersion(2).withDefaultPrice("900.00");

        publishEvent(change.envelope());
        awaitConsumed();

        assertThat(unitPrice(listProducts(retailClient))).isEqualTo("900.00");
    }

    private void renameInDynamoDbOnly(String name) {
        var renamed = stored.toBuilder().storefrontName(name).version(stored.getVersion() + 1).build();
        productRepository.replaceIfVersion(renamed, stored.getVersion());
    }

    private JsonNode listProducts(ClientItem caller) {
        return body(get(asClient(caller), PRODUCTS_URI, FOLDER_ID));
    }

    private static JsonNode firstProduct(JsonNode page) {
        return page.get("items").get(0);
    }

    private static String unitPrice(JsonNode page) {
        return firstProduct(page).get("units").get(0).get("unitPrice").asString();
    }
}
