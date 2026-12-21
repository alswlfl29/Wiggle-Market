package com.ssafy.market.product.dto.response;

import java.util.List;

public record CertificationOfficialRecordResponse(
    String recordId,
    String certificationNumber,
    String firstCertificationNumber,
    String certificationDivision,
    String certificationStatusRaw,
    String certificationStatus,
    String certificationOrgan,
    String certifiedOn,
    String registeredOn,
    String productName,
    String brandName,
    String modelName,
    List<String> derivationModels,
    String categoryName,
    String importDivision,
    String manufacturer,
    String manufacturerCountry,
    String importer,
    List<String> imageUrls) {}
