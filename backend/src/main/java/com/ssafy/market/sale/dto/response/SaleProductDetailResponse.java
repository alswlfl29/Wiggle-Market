package com.ssafy.market.sale.dto.response;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

public record SaleProductDetailResponse(
    String id,
    String categoryId,
    String name,
    String modelName,
    String sellerSku,
    String brand,
    String manufacturer,
    String manufacturedDate,
    String manufactureDatePrecision,
    Map<String, Object> attributeValues,
    Map<String, Object> noticeValues,
    String qualityAssurance,
    JsonNode descriptionDoc,
    String certificationType,
    String certificationNumber,
    List<String> galleryImageIds,
    List<SaleFileImageResponse> gallery) {}
