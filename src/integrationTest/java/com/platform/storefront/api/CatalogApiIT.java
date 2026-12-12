package com.platform.storefront.api;

import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.ItemFixtures.product;
import static com.platform.storefront.support.SupplierEvents.BASE_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.BOX_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static com.platform.storefront.support.SupplierEvents.WHOLESALE_PRICE_TYPE_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.FolderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

class CatalogApiIT extends IntegrationTest {

    private static final String GROCERIES = "Groceries";
    private static final String GROCERIES_ID = FolderIds.of(Folders.ROOT_ID, GROCERIES);
    private static final String BAKERY = "Bakery";
    private static final String BAKERY_ID = FolderIds.of(GROCERIES_ID, BAKERY);
    private static final String OILS = "Oils";
    private static final String OILS_ID = FolderIds.of(GROCERIES_ID, OILS);
    private static final String BEVERAGES = "Beverages";
    private static final String BEVERAGES_ID = FolderIds.of(Folders.ROOT_ID, BEVERAGES);
    private static final String HALF_BOX_UNIT_ID = "c3e8a5d1-6f2b-4a97-8d40-1b5e9c7f2a36";
    private static final String UNKNOWN_PRICE_TYPE_ID = "5b0f7d3e-8c1a-4e62-9f47-a2d6c8e1b053";
    private static final String PRODUCTS_URI = "/folders/{folderId}/products";

    @Autowired
    private FolderRepository folderRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ClientRepository clientRepository;

    private ClientItem wholesaleClient;

    @BeforeEach
    void setUp() {
        saveFolder(GROCERIES_ID, GROCERIES, Folders.ROOT_ID);
        saveFolder(OILS_ID, OILS, GROCERIES_ID);
        wholesaleClient = newClient(WHOLESALE_PRICE_TYPE_ID);
        clientRepository.save(wholesaleClient);
    }

    @Test
    void getFolderTree_shouldReturnNestedFolders_whenFoldersExist() {
        saveFolder(BAKERY_ID, BAKERY, GROCERIES_ID);
        saveFolder(BEVERAGES_ID, BEVERAGES, Folders.ROOT_ID);

        var result = get(asClient(wholesaleClient), "/folders");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result)).isEqualTo(jsonMapper.valueToTree(Map.of("folders", List.of(
                folderNode(BEVERAGES_ID, BEVERAGES, List.of()),
                folderNode(GROCERIES_ID, GROCERIES, List.of(
                        folderNode(BAKERY_ID, BAKERY, List.of()),
                        folderNode(OILS_ID, OILS, List.of())))))));
    }

    @Test
    void getFolderTree_shouldServeCachedTree_whenFolderAddedAfterFirstRead() {
        get(asClient(wholesaleClient), "/folders");
        saveFolder(BEVERAGES_ID, BEVERAGES, Folders.ROOT_ID);

        var result = get(asClient(wholesaleClient), "/folders");

        assertThat(body(result).get("folders").findValuesAsString("name")).containsExactly(GROCERIES, OILS);
    }

    @Test
    void listFolderProducts_shouldReturnSortedPageWithCursor_whenFolderHasMoreThanOnePage() {
        saveProduct("Cherry oil");
        saveProduct("Apricot oil");
        saveProduct("Banana oil");

        var firstPage = body(listProducts(2, Optional.empty()));
        var secondPage = body(listProducts(2, Optional.of(firstPage.get("nextCursor").asString())));

        assertThat(List.of(names(firstPage), names(secondPage)))
                .containsExactly(List.of("Apricot oil", "Banana oil"), List.of("Cherry oil"));
    }

    @Test
    void listFolderProducts_shouldSortIgnoringCase_whenNamesDifferInCase() {
        saveProduct("banana oil");
        saveProduct("Cherry oil");
        saveProduct("Apricot oil");

        var page = body(listProducts(20, Optional.empty()));

        assertThat(names(page)).containsExactly("Apricot oil", "banana oil", "Cherry oil");
    }

    @Test
    void listFolderProducts_shouldOmitProduct_whenUnitPriceExceedsMoneyLimit() {
        saveProduct("Apricot oil");
        productRepository.createIfAbsent(product(UUID.randomUUID().toString(), OILS_ID, "Banana oil",
                List.of(unit(BOX_UNIT_ID, "box", "1000000000", false)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true),
                        new PriceItem(WHOLESALE_PRICE_TYPE_ID, "790.00", false))));

        var page = body(listProducts(20, Optional.empty()));

        assertThat(names(page)).containsExactly("Apricot oil");
    }

    @Test
    void listFolderProducts_shouldReturnLaterProducts_whenFirstStoredPageFiltersToNothing() {
        saveUnsellableProduct("Apricot oil");
        saveUnsellableProduct("Banana oil");
        saveProduct("Cherry oil");

        var page = body(listProducts(1, Optional.empty()));

        assertThat(names(page)).containsExactly("Cherry oil");
        assertThat(page.has("nextCursor")).isFalse();
    }

    @Test
    void listFolderProducts_shouldReturnLaterProductsFromCache_whenFirstStoredPageFiltersToNothing() {
        saveUnsellableProduct("Apricot oil");
        var bananaId = saveProduct("Banana oil");
        saveProduct("Cherry oil");
        listProducts(1, Optional.empty());
        renameInDynamoDbOnly(bananaId, "Blueberry oil");

        var cachedPage = body(listProducts(1, Optional.empty()));

        assertThat(names(cachedPage)).containsExactly("Banana oil");
        assertThat(cachedPage.get("nextCursor").asString()).isNotBlank();
    }

    @Test
    void listFolderProducts_shouldOmitNextCursor_whenPageIsLast() {
        saveProduct("Apricot oil");

        var page = body(listProducts(2, Optional.empty()));

        assertThat(page.propertyNames()).containsExactly("items");
    }

    @Test
    void listFolderProducts_shouldShowClientPrice_whenClientPriceTypePresent() {
        saveProduct("Sunflower oil");

        var result = listProducts(20, Optional.empty());

        assertThat(unitPrices(body(result).get("items").get(0))).containsExactly("790.00", "9480.00");
    }

    @Test
    void listFolderProducts_shouldAnswer404_whenFolderUnknown() {
        var result = get(asClient(wholesaleClient), PRODUCTS_URI, BEVERAGES_ID);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listFolderProducts_shouldAnswer400_whenLimitAboveMaximum() {
        var result = listProducts(101, Optional.empty());

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void listFolderProducts_shouldAnswer400_whenCursorInvalid() {
        var result = listProducts(20, Optional.of("not-a-cursor"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void getProduct_shouldShowClientPrice_whenClientPriceTypePresent() {
        var productId = saveProduct("Sunflower oil");

        var result = get(asClient(wholesaleClient), "/products/{productId}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result)).isEqualTo(jsonMapper.valueToTree(Map.of(
                "id", productId,
                "name", "Sunflower oil",
                "description", "Description of Sunflower oil",
                "folderId", OILS_ID,
                "units", List.of(
                        unitNode(BASE_UNIT_ID, "bottle", "1", true, "790.00"),
                        unitNode(BOX_UNIT_ID, "box", "12", false, "9480.00")))));
    }

    @Test
    void getProduct_shouldShowDefaultPriceTimesCoefficient_whenClientPriceTypeMissing() {
        var productId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(productId, OILS_ID, "Olive oil",
                List.of(unit(BASE_UNIT_ID, "bottle", "1", true), unit(BOX_UNIT_ID, "box", "12", false),
                        unit(HALF_BOX_UNIT_ID, "half box", "0.5", false)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.13", true),
                        new PriceItem(WHOLESALE_PRICE_TYPE_ID, "700.00", false))));
        var retailClient = newClient(UNKNOWN_PRICE_TYPE_ID);
        clientRepository.save(retailClient);

        var result = get(asClient(retailClient), "/products/{productId}", productId);

        assertThat(unitPrices(body(result))).containsExactly("850.13", "10201.56", "425.07");
    }

    @Test
    void getProduct_shouldAnswer404_whenProductHasNoPriceForCaller() {
        var productId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(productId, OILS_ID, "Olive oil",
                List.of(unit(BASE_UNIT_ID, "bottle", "1", true)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", false))));

        var result = get(asClient(wholesaleClient), "/products/{productId}", productId);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void getProduct_shouldAnswer404Problem_whenProductHasCallerPriceButNoDefaultPrice() {
        var productId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(productId, OILS_ID, "Olive oil",
                List.of(unit(BASE_UNIT_ID, "bottle", "1", true)),
                List.of(new PriceItem(WHOLESALE_PRICE_TYPE_ID, "790.00", false))));

        var result = get(asClient(wholesaleClient), "/products/{productId}", productId);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result.getResponse().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).get("detail").asString()).isEqualTo("Product " + productId + " was not found.");
    }

    @Test
    void getProduct_shouldAnswer404_whenProductUnknown() {
        var result = get(asClient(wholesaleClient), "/products/{productId}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult listProducts(int limit, Optional<String> cursor) {
        var request = mvc.get()
                .uri(PRODUCTS_URI, OILS_ID)
                .with(asClient(wholesaleClient))
                .param("limit", Integer.toString(limit));
        cursor.ifPresent(value -> request.param("cursor", value));
        return request.exchange();
    }

    private void saveFolder(String folderId, String name, String parentId) {
        folderRepository.createIfAbsent(new FolderItem(folderId, name, parentId));
    }

    private String saveProduct(String name) {
        var productId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(productId, OILS_ID, name,
                List.of(unit(BASE_UNIT_ID, "bottle", "1", true), unit(BOX_UNIT_ID, "box", "12", false)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true),
                        new PriceItem(WHOLESALE_PRICE_TYPE_ID, "790.00", false))));
        return productId;
    }

    private void renameInDynamoDbOnly(String productId, String name) {
        var stored = productRepository.find(productId).orElseThrow();
        productRepository.replaceIfVersion(stored.toBuilder()
                .storefrontName(name)
                .version(stored.getVersion() + 1)
                .build(), stored.getVersion());
    }

    private void saveUnsellableProduct(String name) {
        productRepository.createIfAbsent(product(UUID.randomUUID().toString(), OILS_ID, name,
                List.of(unit(BOX_UNIT_ID, "box", "1000000000", false)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true))));
    }

    private static UnitItem unit(String unitId, String name, String coefficient, boolean isBase) {
        return new UnitItem(unitId, name, coefficient, isBase);
    }

    private static Map<String, Object> folderNode(String id, String name, List<Map<String, Object>> children) {
        return Map.of("id", id, "name", name, "children", children);
    }

    private static Map<String, Object> unitNode(String unitId, String name, String coefficient, boolean isBase,
            String unitPrice) {
        return Map.of("unitId", unitId, "name", name, "coefficient", coefficient, "base", isBase, "unitPrice",
                unitPrice);
    }

    private static List<String> names(JsonNode page) {
        return StreamSupport.stream(page.get("items").spliterator(), false)
                .map(product -> product.get("name").asString())
                .toList();
    }

    private static List<String> unitPrices(JsonNode product) {
        return product.get("units").findValuesAsString("unitPrice");
    }
}
