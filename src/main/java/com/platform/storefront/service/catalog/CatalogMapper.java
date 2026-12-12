package com.platform.storefront.service.catalog;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.CachedProduct;
import com.platform.storefront.cache.CachedUnit;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.dto.FolderNodeDto;
import com.platform.storefront.dto.FolderTreeDto;
import com.platform.storefront.dto.ProductDto;
import com.platform.storefront.dto.ProductPageDto;
import com.platform.storefront.dto.ProductUnitDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CatalogMapper {

    private final PriceSelector priceSelector;

    public FolderTreeDto toTreeDto(List<CachedFolder> folders) {
        return new FolderTreeDto(folders.stream().map(this::toNodeDto).toList());
    }

    public CachedProduct toCached(ProductItem product) {
        var units = Optional.ofNullable(product.getUnits())
                .orElse(List.of())
                .stream()
                .map(unit -> toCachedUnit(product, unit))
                .toList();
        return new CachedProduct(
                UUID.fromString(product.getProductId()),
                product.getStorefrontName(),
                product.getDescription(),
                UUID.fromString(product.getFolderId()),
                units);
    }

    public ProductPageDto toPageDto(CachedPage page, String clientPriceTypeId) {
        var items = page.items()
                .stream()
                .map(product -> toDto(product, clientPriceTypeId))
                .flatMap(Optional::stream)
                .toList();
        var dto = new ProductPageDto(items);
        page.nextCursor().ifPresent(dto::setNextCursor);
        return dto;
    }

    public Optional<ProductDto> toDto(CachedProduct product, String clientPriceTypeId) {
        var units = product.units()
                .stream()
                .map(unit -> toUnitDto(unit, clientPriceTypeId))
                .toList();
        if (units.stream().anyMatch(Optional::isEmpty)) {
            return Optional.empty();
        }
        return Optional.of(new ProductDto(
                product.id(),
                product.name(),
                product.description(),
                product.folderId(),
                units.stream().flatMap(Optional::stream).toList()));
    }

    private FolderNodeDto toNodeDto(CachedFolder folder) {
        return new FolderNodeDto(
                folder.id(),
                folder.name(),
                folder.children().stream().map(this::toNodeDto).toList());
    }

    private CachedUnit toCachedUnit(ProductItem product, UnitItem unit) {
        var coefficient = new BigDecimal(unit.getCoefficient());
        return new CachedUnit(
                UUID.fromString(unit.getUnitId()),
                unit.getName(),
                coefficient,
                unit.isBase(),
                priceSelector.unitPricesByPriceType(product, coefficient));
    }

    private Optional<ProductUnitDto> toUnitDto(CachedUnit unit, String clientPriceTypeId) {
        return priceSelector
                .forClient(unit.pricesByPriceType(), clientPriceTypeId)
                .filter(priceSelector::fitsMoneyLimit)
                .map(price -> new ProductUnitDto(
                        unit.unitId(),
                        unit.name(),
                        unit.coefficient().toPlainString(),
                        unit.base(),
                        price.toPlainString()));
    }
}
