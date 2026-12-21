package com.ssafy.market.product.service;

import com.ssafy.market.product.dto.response.CertificationOfficialRecordResponse;
import com.ssafy.market.product.dto.response.DomesticRecallOfficialRecordResponse;
import com.ssafy.market.product.dto.response.ForeignRecallOfficialRecordResponse;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class SafetyKoreaRecordNormalizer {

  private static final Pattern COMPACT_DATE_PATTERN = Pattern.compile("^\\d{8}$");
  private static final Pattern COMPACT_DATETIME_PREFIX_PATTERN = Pattern.compile("^\\d{8}\\d{6}$");
  private static final Pattern MODEL_PREFIX_PATTERN = Pattern.compile("^\\s*\\(\\s*모델명\\s*\\)\\s*");
  private static final Pattern MULTI_SPACE_PATTERN = Pattern.compile("\\s+");

  private static final Set<String> NON_CERT_NUMBER_PLACEHOLDERS =
      Set.of("-", "없음", "해당없음", "공급자적합성", "공급자적합성확인", "미대상");

  private static final Set<String> INVALID_CERT_STATES =
      Set.of(
          "안전인증취소",
          "안전확인신고 효력상실",
          "안전인증표시 사용금지 2개월",
          "안전인증표시 사용금지 4개월",
          "안전확인신고표시 사용금지 2개월",
          "개선명령",
          "반납",
          "청문실시",
          "기간만료");

  public CertificationOfficialRecordResponse normalizeCertification(JsonNode data) {
    if (data == null || !data.isObject()) {
      return null;
    }
    String recordId = textOrStringNumber(data.get("certUid"));
    String certNumber = trimToNull(textOrNull(data.get("certNum")));
    String firstCertNumber = normalizeNullableValue(textOrNull(data.get("firstCertNum")));
    String certDiv = trimToNull(textOrNull(data.get("certDiv")));
    String certStateRaw = trimToNull(textOrNull(data.get("certState")));
    String certStatus = mapCertificationStatus(certStateRaw);
    String certOrgan = trimToNull(textOrNull(data.get("certOrganName")));
    String certifiedOn = normalizeDate(textOrNull(data.get("certDate")));
    String registeredOn = normalizeDate(textOrNull(data.get("signDate")));
    String productName = normalizeNullableValue(textOrNull(data.get("productName")));
    String brandName = normalizeNullableValue(textOrNull(data.get("brandName")));
    String modelName = normalizeNullableValue(textOrNull(data.get("modelName")));
    List<String> derivationModels = extractStringList(data.get("derivationModels"));
    String categoryName = normalizeNullableValue(textOrNull(data.get("categoryName")));
    String importDivision = normalizeNullableValue(textOrNull(data.get("importDiv")));
    String manufacturer = normalizeNullableValue(textOrNull(data.get("makerName")));
    if (manufacturer == null) {
      manufacturer = extractFirstFactoryMakerName(data.get("factories"));
    }
    String manufacturerCountry = normalizeNullableValue(textOrNull(data.get("makerCntryName")));
    String importer = normalizeNullableValue(textOrNull(data.get("importerName")));
    List<String> imageUrls = extractStringList(data.get("certificationImageUrls"));

    return new CertificationOfficialRecordResponse(
        recordId,
        certNumber,
        firstCertNumber,
        certDiv,
        certStateRaw,
        certStatus,
        certOrgan,
        certifiedOn,
        registeredOn,
        productName,
        brandName,
        modelName,
        derivationModels,
        categoryName,
        importDivision,
        manufacturer,
        manufacturerCountry,
        importer,
        imageUrls);
  }

  public List<DomesticRecallOfficialRecordResponse> normalizeDomesticRecalls(JsonNode data) {
    if (data == null || data.isNull()) {
      return List.of();
    }
    List<DomesticRecallOfficialRecordResponse> results = new ArrayList<>();
    if (data.isArray()) {
      for (JsonNode item : data) {
        DomesticRecallOfficialRecordResponse record = normalizeSingleDomesticRecall(item);
        if (record != null) {
          results.add(record);
        }
      }
    } else if (data.isObject()) {
      DomesticRecallOfficialRecordResponse record = normalizeSingleDomesticRecall(data);
      if (record != null) {
        results.add(record);
      }
    }
    return List.copyOf(results);
  }

  public List<ForeignRecallOfficialRecordResponse> normalizeForeignRecalls(JsonNode data) {
    if (data == null || data.isNull()) {
      return List.of();
    }
    List<ForeignRecallOfficialRecordResponse> results = new ArrayList<>();
    if (data.isArray()) {
      for (JsonNode item : data) {
        ForeignRecallOfficialRecordResponse record = normalizeSingleForeignRecall(item);
        if (record != null) {
          results.add(record);
        }
      }
    } else if (data.isObject()) {
      ForeignRecallOfficialRecordResponse record = normalizeSingleForeignRecall(data);
      if (record != null) {
        results.add(record);
      }
    }
    return List.copyOf(results);
  }

  public static String normalizeForComparison(String raw) {
    if (raw == null) {
      return null;
    }
    String cleaned = MODEL_PREFIX_PATTERN.matcher(raw).replaceFirst("");
    cleaned = MULTI_SPACE_PATTERN.matcher(cleaned.trim()).replaceAll(" ");
    if (cleaned.isEmpty() || "-".equals(cleaned)) {
      return null;
    }
    return cleaned.toUpperCase(Locale.ROOT);
  }

  private DomesticRecallOfficialRecordResponse normalizeSingleDomesticRecall(JsonNode item) {
    if (item == null || !item.isObject()) {
      return null;
    }
    String recordId = textOrStringNumber(item.get("recallUid"));
    String productName = normalizeNullableValue(textOrNull(item.get("recallProductName")));
    String brandName = normalizeNullableValue(textOrNull(item.get("recallBrandName")));
    String modelNameRaw = normalizeNullableValue(textOrNull(item.get("recallModelName")));
    List<String> modelNames = splitCommaSeparated(modelNameRaw);
    List<String> certificationNumbers = splitCertNumbers(textOrNull(item.get("certNum")));
    String categoryName = normalizeNullableValue(textOrNull(item.get("categoryName")));
    if (categoryName == null) {
      categoryName = normalizeNullableValue(textOrNull(item.get("productItemName")));
    }
    String recallType = normalizeNullableValue(textOrNull(item.get("recallTypeName")));
    String recallMeans = normalizeNullableValue(textOrNull(item.get("recallMeans")));
    String companyDivision = normalizeNullableValue(textOrNull(item.get("recallCmpnyDivName")));
    if (companyDivision == null) {
      companyDivision = normalizeNullableValue(textOrNull(item.get("recallCmpnDivName")));
    }
    String companyName = normalizeNullableValue(textOrNull(item.get("recallCmpnyName")));
    String manufacturer = normalizeNullableValue(textOrNull(item.get("makerName")));
    String makingCountry = normalizeNullableValue(textOrNull(item.get("makingCntryName")));
    String publishedOn = normalizeDate(textOrNull(item.get("publishDate")));
    String hazardSummary = normalizeMultiline(textOrNull(item.get("harmDscr")));
    String accidentInfo = normalizeMultiline(textOrNull(item.get("accidentCaseDscr")));
    String consumerAction = normalizeMultiline(textOrNull(item.get("publishActionDscr")));

    return new DomesticRecallOfficialRecordResponse(
        recordId,
        "DOMESTIC",
        productName,
        brandName,
        modelNames,
        modelNameRaw,
        certificationNumbers,
        categoryName,
        recallType,
        recallMeans,
        companyDivision,
        companyName,
        manufacturer,
        makingCountry,
        publishedOn,
        hazardSummary,
        accidentInfo,
        consumerAction);
  }

  private ForeignRecallOfficialRecordResponse normalizeSingleForeignRecall(JsonNode item) {
    if (item == null || !item.isObject()) {
      return null;
    }
    String recordId = textOrStringNumber(item.get("fRecallUid"));
    String productName = normalizeNullableValue(textOrNull(item.get("recallProductName")));
    String brandName = normalizeNullableValue(textOrNull(item.get("recallBrandName")));
    String modelNameRaw = normalizeNullableValue(textOrNull(item.get("recallModelName")));
    List<String> modelNames = splitCommaSeparated(modelNameRaw);
    String manufacturer = normalizeNullableValue(textOrNull(item.get("makerName")));
    if ("회사정보없음".equals(manufacturer)) {
      manufacturer = null;
    }
    String makingCountry = normalizeNullableValue(textOrNull(item.get("makingCntryName")));
    String recallType = normalizeNullableValue(textOrNull(item.get("recallTypeName")));
    String recallMeans = normalizeNullableValue(textOrNull(item.get("recallMeans")));
    String publishedCountry = normalizeNullableValue(textOrNull(item.get("recallPblshCntryName")));
    String publishedOrgan = normalizeNullableValue(textOrNull(item.get("recallPblshOrgnName")));
    String publishedOn = normalizeDate(textOrNull(item.get("publishDate")));
    String registeredOn = normalizeDate(textOrNull(item.get("signDttm")));
    String hazardSummary = normalizeMultiline(textOrNull(item.get("violateDscr")));
    String accidentInfo = normalizeMultiline(textOrNull(item.get("accidentCaseDscr")));
    String consumerAction = normalizeMultiline(textOrNull(item.get("publishActionDscr")));
    String productDescription = normalizeMultiline(textOrNull(item.get("recallProductDscr")));
    String referenceUrl = normalizeNullableValue(textOrNull(item.get("recallUrl")));
    if (referenceUrl == null) {
      referenceUrl = normalizeNullableValue(textOrNull(item.get("recallurl")));
    }
    List<String> imageUrls = splitCommaSeparated(textOrNull(item.get("imageUrl")));

    return new ForeignRecallOfficialRecordResponse(
        recordId,
        "FOREIGN",
        productName,
        brandName,
        modelNames,
        modelNameRaw,
        manufacturer,
        makingCountry,
        recallType,
        recallMeans,
        publishedCountry,
        publishedOrgan,
        publishedOn,
        registeredOn,
        hazardSummary,
        accidentInfo,
        consumerAction,
        productDescription,
        referenceUrl,
        imageUrls);
  }

  private static String mapCertificationStatus(String rawState) {
    if (rawState == null) {
      return "UNKNOWN";
    }
    if ("적합".equals(rawState)) {
      return "VALID";
    }
    if (INVALID_CERT_STATES.contains(rawState)
        || rawState.contains("취소")
        || rawState.contains("효력상실")
        || rawState.contains("사용금지")
        || rawState.contains("만료")
        || rawState.contains("반납")
        || rawState.contains("개선명령")
        || rawState.contains("청문실시")) {
      return "INVALID";
    }
    return "UNKNOWN";
  }

  private static String extractFirstFactoryMakerName(JsonNode factories) {
    if (factories == null || !factories.isArray() || factories.isEmpty()) {
      return null;
    }
    JsonNode first = factories.get(0);
    if (first == null || !first.isObject()) {
      return null;
    }
    return normalizeNullableValue(textOrNull(first.get("makerName")));
  }

  private static List<String> extractStringList(JsonNode arrayNode) {
    if (arrayNode == null || !arrayNode.isArray()) {
      return List.of();
    }
    LinkedHashSet<String> items = new LinkedHashSet<>();
    for (JsonNode element : arrayNode) {
      String value = normalizeNullableValue(textOrNull(element));
      if (value != null) {
        items.add(value);
      }
    }
    return List.copyOf(items);
  }

  private static List<String> splitCommaSeparated(String raw) {
    if (raw == null || raw.isBlank()) {
      return List.of();
    }
    LinkedHashSet<String> items = new LinkedHashSet<>();
    for (String part : raw.split(",")) {
      String cleaned = normalizeNullableValue(part);
      if (cleaned != null) {
        items.add(cleaned);
      }
    }
    return List.copyOf(items);
  }

  private static List<String> splitCertNumbers(String raw) {
    if (raw == null || raw.isBlank()) {
      return List.of();
    }
    LinkedHashSet<String> items = new LinkedHashSet<>();
    for (String part : raw.split(",")) {
      String cleaned = trimToNull(part);
      if (cleaned != null && !NON_CERT_NUMBER_PLACEHOLDERS.contains(cleaned)) {
        items.add(cleaned);
      }
    }
    return List.copyOf(items);
  }

  private static String normalizeDate(String raw) {
    String cleaned = normalizeNullableValue(raw);
    if (cleaned == null) {
      return null;
    }
    if (COMPACT_DATE_PATTERN.matcher(cleaned).matches()) {
      return cleaned.substring(0, 4)
          + "-"
          + cleaned.substring(4, 6)
          + "-"
          + cleaned.substring(6, 8);
    }
    if (COMPACT_DATETIME_PREFIX_PATTERN.matcher(cleaned).matches()) {
      return cleaned.substring(0, 4)
          + "-"
          + cleaned.substring(4, 6)
          + "-"
          + cleaned.substring(6, 8);
    }
    return cleaned;
  }

  private static String normalizeMultiline(String raw) {
    if (raw == null) {
      return null;
    }
    String normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
    if (normalized.isEmpty() || "-".equals(normalized)) {
      return null;
    }
    return normalized;
  }

  private static String normalizeNullableValue(String raw) {
    String trimmed = trimToNull(raw);
    if (trimmed == null || "-".equals(trimmed)) {
      return null;
    }
    return trimmed;
  }

  private static String textOrStringNumber(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    if (node.isString()) {
      return trimToNull(node.stringValue());
    }
    if (node.isNumber()) {
      return trimToNull(node.asString());
    }
    return null;
  }

  private static String textOrNull(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    if (node.isString()) {
      return node.stringValue();
    }
    if (node.isNumber()) {
      return node.asString();
    }
    return null;
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
