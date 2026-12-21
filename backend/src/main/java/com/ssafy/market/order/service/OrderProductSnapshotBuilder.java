package com.ssafy.market.order.service;

import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.order.domain.OrderProductImageRow;
import com.ssafy.market.order.domain.OrderProductSnapshotSource;
import java.time.format.DateTimeFormatter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Component
@RequiredArgsConstructor
public class OrderProductSnapshotBuilder {

  private static final DateTimeFormatter MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");

  private final JsonMapper jsonMapper;
  private final PiiViewMapper piiViewMapper;

  public String buildSnapshotJson(
      OrderProductSnapshotSource source,
      List<OrderProductImageRow> galleryRows,
      List<CategoryNoticeField> noticeDefinitions) {
    ObjectNode root = jsonMapper.createObjectNode();
    root.put("name", source.name());
    putNullableString(root, "model_name", source.modelName());
    putNullableString(root, "brand", source.brand());

    ObjectNode attributeValues = parseObjectNode(source.attributeValuesJson());
    ObjectNode noticeValues = parseObjectNode(source.noticeValuesJson());
    root.set("attribute_values", attributeValues);

    ArrayNode galleryNode = jsonMapper.createArrayNode();
    for (OrderProductImageRow row : galleryRows) {
      FileSummaryResponse summary =
          FileSummaryResponse.of(
              row.fileId(), row.purpose(), row.mimeType(), row.byteSize(), row.createdAt());
      if (summary != null) {
        ObjectNode item = jsonMapper.createObjectNode();
        item.put("id", summary.id());
        item.put("purpose", summary.purpose());
        item.put("mime_type", summary.mimeType());
        item.put("byte_size", summary.byteSize());
        item.put("content_url", summary.contentUrl());
        putNullableString(item, "created_at", summary.createdAt());
        galleryNode.add(item);
      }
    }
    root.set("gallery", galleryNode);

    root.set("description_doc", parseObjectNode(source.descriptionDocJson()));

    ArrayNode noticeFieldsNode = jsonMapper.createArrayNode();
    for (CategoryNoticeField field : noticeDefinitions) {
      ObjectNode item = jsonMapper.createObjectNode();
      item.put("field_key", field.fieldKey());
      item.put("label", field.label());
      String effectiveSourceField = resolveEffectiveSourceField(field);
      JsonNode valueNode = resolveNoticeValue(field, source, attributeValues, noticeValues);
      if (valueNode == null || valueNode.isNull()) {
        item.putNull("value");
      } else {
        item.set("value", valueNode);
      }
      putNullableString(item, "source_field", effectiveSourceField);
      noticeFieldsNode.add(item);
    }
    root.set("notice_fields", noticeFieldsNode);

    PublicSellerProfileView sellerView =
        piiViewMapper.toPublicSellerProfile(
            String.valueOf(source.sellerId()),
            source.sellerDisplayName(),
            source.sellerIntroduction(),
            source.sellerCustomerPhone(),
            source.sellerStoreUrl());
    root.set("seller", jsonMapper.valueToTree(sellerView));

    try {
      return jsonMapper.writeValueAsString(root);
    } catch (JacksonException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }

  public JsonNode parseSnapshot(String snapshotJson) {
    try {
      return jsonMapper.readTree(snapshotJson);
    } catch (JacksonException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }

  public String extractProductName(JsonNode snapshot) {
    if (snapshot == null || !snapshot.hasNonNull("name")) {
      return "";
    }
    return snapshot.get("name").asString("");
  }

  private ObjectNode parseObjectNode(String rawJson) {
    if (rawJson == null || rawJson.isBlank()) {
      return jsonMapper.createObjectNode();
    }
    try {
      JsonNode node = jsonMapper.readTree(rawJson);
      if (node instanceof ObjectNode objectNode) {
        return objectNode;
      }
      return jsonMapper.createObjectNode();
    } catch (JacksonException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }

  private String resolveEffectiveSourceField(CategoryNoticeField field) {
    if (field.sourceField() != null && !field.sourceField().isBlank()) {
      return field.sourceField();
    }
    return "notice_values." + field.fieldKey();
  }

  private JsonNode resolveNoticeValue(
      CategoryNoticeField field,
      OrderProductSnapshotSource source,
      ObjectNode attributeValues,
      ObjectNode noticeValues) {
    String sourceField = field.sourceField();
    if (sourceField == null || sourceField.isBlank()) {
      return noticeValues.get(field.fieldKey());
    }
    if (sourceField.startsWith("attribute_values.")) {
      String key = sourceField.substring("attribute_values.".length());
      return attributeValues.get(key);
    }
    if (sourceField.startsWith("notice_values.")) {
      String key = sourceField.substring("notice_values.".length());
      return noticeValues.get(key);
    }
    String directValue =
        switch (sourceField) {
          case "name" -> source.name();
          case "model_name" -> source.modelName();
          case "derivative_model" -> source.derivativeModel();
          case "seller_sku" -> source.sellerSku();
          case "brand" -> source.brand();
          case "manufacturer" -> source.manufacturer();
          case "manufactured_on" -> formatManufacturedOn(source);
          case "quality_assurance" -> source.qualityAssurance();
          case "certification_type" -> source.certificationType();
          case "certification_number" -> source.certificationNumber();
          case "customer_phone", "seller.customer_phone" -> source.sellerCustomerPhone();
          default -> null;
        };
    if (directValue != null) {
      return jsonMapper.getNodeFactory().stringNode(directValue);
    }
    if (attributeValues.has(sourceField)) {
      return attributeValues.get(sourceField);
    }
    return noticeValues.get(field.fieldKey());
  }

  private String formatManufacturedOn(OrderProductSnapshotSource source) {
    if (source.manufacturedOn() == null) {
      return null;
    }
    if ("MONTH".equals(source.manufactureDatePrecision())) {
      return MONTH_FORMATTER.format(source.manufacturedOn());
    }
    return source.manufacturedOn().toString();
  }

  private static void putNullableString(ObjectNode node, String field, String value) {
    if (value == null) {
      node.putNull(field);
    } else {
      node.put(field, value);
    }
  }
}
