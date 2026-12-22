package com.ssafy.market.product.dto.request;

public record ProductSaleRegisterRequest(
    ProductRegistrationInput product, SaleRegistrationInput sale) {}
