package com.ssafy.market.product.dto.request;

public record ProductSaleReplaceRequest(
    ProductRegistrationInput product,
    SaleRegistrationInput sale,
    Integer productVersion,
    Integer saleVersion) {}
