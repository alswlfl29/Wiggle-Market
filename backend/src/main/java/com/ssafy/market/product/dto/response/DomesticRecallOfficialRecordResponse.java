package com.ssafy.market.product.dto.response;

import java.util.List;

public record DomesticRecallOfficialRecordResponse(
    String recordId,
    String scope,
    String productName,
    String brandName,
    List<String> modelNames,
    String modelNameRaw,
    List<String> certificationNumbers,
    String categoryName,
    String recallType,
    String recallMeans,
    String companyDivision,
    String companyName,
    String manufacturer,
    String makingCountry,
    String publishedOn,
    String hazardSummary,
    String accidentInfo,
    String consumerAction) {}
