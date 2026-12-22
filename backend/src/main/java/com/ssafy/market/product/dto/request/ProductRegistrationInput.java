package com.ssafy.market.product.dto.request;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

public record ProductRegistrationInput(
    String categoryId,
    String name,
    String modelName,
    String derivativeModel,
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
    List<String> galleryImageIds) {}
