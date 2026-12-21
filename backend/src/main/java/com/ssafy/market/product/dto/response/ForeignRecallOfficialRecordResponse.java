package com.ssafy.market.product.dto.response;

import java.util.List;

public record ForeignRecallOfficialRecordResponse(
    String recordId,
    String scope,
    String productName,
    String brandName,
    List<String> modelNames,
    String modelNameRaw,
    String manufacturer,
    String makingCountry,
    String recallType,
    String recallMeans,
    String publishedCountry,
    String publishedOrgan,
    String publishedOn,
    String registeredOn,
    String hazardSummary,
    String accidentInfo,
    String consumerAction,
    String productDescription,
    String referenceUrl,
    List<String> imageUrls) {}
