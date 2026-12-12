package com.platform.storefront.service.exceptions;

public class InvalidRequestException extends CodedException {

    private InvalidRequestException(String code, Object... arguments) {
        super(code, arguments);
    }

    public static InvalidRequestException unknownProduct(String productId) {
        return new InvalidRequestException("error.bad-request.unknown-product", productId);
    }

    public static InvalidRequestException unknownUnit(String productId, String unitId) {
        return new InvalidRequestException("error.bad-request.unknown-unit", productId, unitId);
    }

    public static InvalidRequestException productNotAvailable(String productId) {
        return new InvalidRequestException("error.bad-request.product-not-available", productId);
    }

    public static InvalidRequestException unitPriceTooLarge(String productId, String unitId) {
        return new InvalidRequestException("error.bad-request.unit-price-too-large", productId, unitId);
    }

    public static InvalidRequestException lineTotalTooLarge(String productId, String unitId) {
        return new InvalidRequestException("error.bad-request.line-total-too-large", productId, unitId);
    }

    public static InvalidRequestException orderTotalTooLarge() {
        return new InvalidRequestException("error.bad-request.order-total-too-large");
    }

    public static InvalidRequestException invalidReportPeriod(String from, String to) {
        return new InvalidRequestException("error.bad-request.report-period", from, to);
    }
}
