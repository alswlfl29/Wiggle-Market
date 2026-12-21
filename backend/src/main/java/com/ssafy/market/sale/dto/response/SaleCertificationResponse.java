package com.ssafy.market.sale.dto.response;

import java.util.List;

public record SaleCertificationResponse(
    String saleId,
    CertificationSellerInputResponse sellerInput,
    List<Object> checks,
    List<String> guidance) {}
