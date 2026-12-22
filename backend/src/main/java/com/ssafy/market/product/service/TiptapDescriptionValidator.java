package com.ssafy.market.product.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.product.domain.ValidatedTiptapDescription;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Component
@RequiredArgsConstructor
public class TiptapDescriptionValidator {

  public static final int MAX_BYTES = 1024 * 1024; // 1 MiB
  public static final int MAX_IMAGE_NODES = 100;
  private static final int MAX_DEPTH = 64;
  private static final int MAX_ALT_TITLE_LENGTH = 500;

  private static final String FIELD_DESCRIPTION_DOC = "product.description_doc";

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final Pattern INTERNAL_FILE_URL_PATTERN =
      Pattern.compile("^/api/v1/files/([1-9][0-9]*)/content$");

  private static final Set<String> DOC_CHILD_TYPES =
      Set.of("paragraph", "heading", "bulletList", "orderedList", "image");
  private static final Set<String> INLINE_CHILD_TYPES = Set.of("text", "hardBreak", "image");
  private static final Set<String> LIST_ITEM_CHILD_TYPES =
      Set.of("paragraph", "heading", "bulletList", "orderedList", "image");
  private static final Set<String> ALLOWED_MARKS = Set.of("bold");
  private static final Set<String> ALLOWED_IMAGE_ATTRS = Set.of("file_id", "src", "alt", "title");

  private final JsonMapper jsonMapper;

  public ValidatedTiptapDescription validate(JsonNode rawDoc) {
    if (rawDoc == null || !rawDoc.isObject()) {
      throw invalid("REQUIRED", "상품 상세설명(description_doc)은 Tiptap JSON 객체여야 합니다.");
    }

    String rawSerialized = serialize(rawDoc);
    if (rawSerialized.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw invalid("MAX_SIZE_EXCEEDED", "상품 상세설명 본문 용량은 1MiB 이하여야 합니다.");
    }

    String rootType = textProperty(rawDoc, "type");
    if (!"doc".equals(rootType)) {
      throw invalid("INVALID_STRUCTURE", "description_doc 최상위 노드의 type은 'doc'이어야 합니다.");
    }
    ensureOnlyAllowedProperties(rawDoc, Set.of("type", "content"));

    ValidationContext context = new ValidationContext();
    ObjectNode normalizedRoot = jsonMapper.createObjectNode();
    normalizedRoot.put("type", "doc");

    JsonNode contentNode = rawDoc.get("content");
    if (contentNode != null && !contentNode.isNull()) {
      if (!contentNode.isArray()) {
        throw invalid("INVALID_STRUCTURE", "description_doc content는 배열이어야 합니다.");
      }
      ArrayNode normalizedChildren = validateChildren(contentNode, DOC_CHILD_TYPES, 1, context);
      normalizedRoot.set("content", normalizedChildren);
    } else {
      normalizedRoot.set("content", jsonMapper.createArrayNode());
    }

    String normalizedSerialized = serialize(normalizedRoot);
    if (normalizedSerialized.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw invalid("MAX_SIZE_EXCEEDED", "상품 상세설명 본문 용량은 1MiB 이하여야 합니다.");
    }

    return new ValidatedTiptapDescription(
        normalizedRoot, normalizedSerialized, List.copyOf(context.distinctImageFileIds));
  }

  private ArrayNode validateChildren(
      JsonNode childrenArray, Set<String> allowedTypes, int depth, ValidationContext context) {
    if (depth > MAX_DEPTH) {
      throw invalid("INVALID_STRUCTURE", "description_doc 중첩 깊이가 허용 한도를 초과했습니다.");
    }
    ArrayNode normalized = jsonMapper.createArrayNode();
    for (JsonNode child : childrenArray) {
      if (child == null || !child.isObject()) {
        throw invalid("INVALID_STRUCTURE", "description_doc 노드는 JSON 객체여야 합니다.");
      }
      String nodeType = textProperty(child, "type");
      if (nodeType == null || !allowedTypes.contains(nodeType)) {
        throw invalid(
            "UNSUPPORTED_NODE",
            "허용되지 않은 문서 노드가 포함되어 있습니다: " + (nodeType == null ? "(unknown)" : nodeType));
      }
      normalized.add(validateNode(child, nodeType, depth, context));
    }
    return normalized;
  }

  private ObjectNode validateNode(
      JsonNode node, String nodeType, int depth, ValidationContext context) {
    return switch (nodeType) {
      case "paragraph" ->
          validateSimpleContainer(node, "paragraph", INLINE_CHILD_TYPES, depth, context);
      case "heading" -> validateHeading(node, depth, context);
      case "bulletList" ->
          validateSimpleContainer(node, "bulletList", Set.of("listItem"), depth, context);
      case "orderedList" -> validateOrderedList(node, depth, context);
      case "listItem" ->
          validateSimpleContainer(node, "listItem", LIST_ITEM_CHILD_TYPES, depth, context);
      case "hardBreak" -> validateHardBreak(node);
      case "text" -> validateText(node);
      case "image" -> validateImage(node, context);
      default -> throw invalid("UNSUPPORTED_NODE", "허용되지 않은 문서 노드가 포함되어 있습니다: " + nodeType);
    };
  }

  private ObjectNode validateSimpleContainer(
      JsonNode node,
      String type,
      Set<String> allowedChildTypes,
      int depth,
      ValidationContext context) {
    ensureOnlyAllowedProperties(node, Set.of("type", "content", "attrs"));
    ensureEmptyOrNullAttrs(node);

    ObjectNode out = jsonMapper.createObjectNode();
    out.put("type", type);
    JsonNode content = node.get("content");
    if (content != null && !content.isNull()) {
      if (!content.isArray()) {
        throw invalid("INVALID_STRUCTURE", type + " 노드의 content는 배열이어야 합니다.");
      }
      out.set("content", validateChildren(content, allowedChildTypes, depth + 1, context));
    }
    return out;
  }

  private ObjectNode validateHeading(JsonNode node, int depth, ValidationContext context) {
    ensureOnlyAllowedProperties(node, Set.of("type", "content", "attrs"));
    ObjectNode out = jsonMapper.createObjectNode();
    out.put("type", "heading");

    JsonNode attrs = node.get("attrs");
    if (attrs != null && !attrs.isNull()) {
      if (!attrs.isObject()) {
        throw invalid("INVALID_STRUCTURE", "heading attrs는 JSON 객체여야 합니다.");
      }
      ensureOnlyAllowedProperties(attrs, Set.of("level"));
      JsonNode levelNode = attrs.get("level");
      if (levelNode != null && !levelNode.isNull()) {
        if (!levelNode.isIntegralNumber() || levelNode.intValue() < 1 || levelNode.intValue() > 6) {
          throw invalid("INVALID_STRUCTURE", "heading level은 1~6 사이의 정수여야 합니다.");
        }
        ObjectNode outAttrs = jsonMapper.createObjectNode();
        outAttrs.put("level", levelNode.intValue());
        out.set("attrs", outAttrs);
      }
    }

    JsonNode content = node.get("content");
    if (content != null && !content.isNull()) {
      if (!content.isArray()) {
        throw invalid("INVALID_STRUCTURE", "heading content는 배열이어야 합니다.");
      }
      out.set("content", validateChildren(content, INLINE_CHILD_TYPES, depth + 1, context));
    }
    return out;
  }

  private ObjectNode validateOrderedList(JsonNode node, int depth, ValidationContext context) {
    ensureOnlyAllowedProperties(node, Set.of("type", "content", "attrs"));
    ObjectNode out = jsonMapper.createObjectNode();
    out.put("type", "orderedList");

    JsonNode attrs = node.get("attrs");
    if (attrs != null && !attrs.isNull()) {
      if (!attrs.isObject()) {
        throw invalid("INVALID_STRUCTURE", "orderedList attrs는 JSON 객체여야 합니다.");
      }
      ensureOnlyAllowedProperties(attrs, Set.of("start"));
      JsonNode startNode = attrs.get("start");
      if (startNode != null && !startNode.isNull()) {
        if (!startNode.isIntegralNumber() || startNode.intValue() < 1) {
          throw invalid("INVALID_STRUCTURE", "orderedList start는 1 이상의 정수여야 합니다.");
        }
        ObjectNode outAttrs = jsonMapper.createObjectNode();
        outAttrs.put("start", startNode.intValue());
        out.set("attrs", outAttrs);
      }
    }

    JsonNode content = node.get("content");
    if (content != null && !content.isNull()) {
      if (!content.isArray()) {
        throw invalid("INVALID_STRUCTURE", "orderedList content는 배열이어야 합니다.");
      }
      out.set("content", validateChildren(content, Set.of("listItem"), depth + 1, context));
    }
    return out;
  }

  private ObjectNode validateHardBreak(JsonNode node) {
    ensureOnlyAllowedProperties(node, Set.of("type", "attrs"));
    ensureEmptyOrNullAttrs(node);
    ObjectNode out = jsonMapper.createObjectNode();
    out.put("type", "hardBreak");
    return out;
  }

  private ObjectNode validateText(JsonNode node) {
    ensureOnlyAllowedProperties(node, Set.of("type", "text", "marks"));
    JsonNode textNode = node.get("text");
    if (textNode == null || !textNode.isString()) {
      throw invalid("INVALID_STRUCTURE", "text 노드는 문자열 text 속성이 필수입니다.");
    }

    ObjectNode out = jsonMapper.createObjectNode();
    out.put("type", "text");
    out.put("text", textNode.stringValue());

    JsonNode marksNode = node.get("marks");
    if (marksNode != null && !marksNode.isNull()) {
      if (!marksNode.isArray()) {
        throw invalid("INVALID_STRUCTURE", "text 노드의 marks는 배열이어야 합니다.");
      }
      ArrayNode outMarks = jsonMapper.createArrayNode();
      for (JsonNode mark : marksNode) {
        if (mark == null || !mark.isObject()) {
          throw invalid("UNSUPPORTED_MARK", "허용되지 않은 텍스트 서식(mark)입니다.");
        }
        ensureOnlyAllowedProperties(mark, Set.of("type", "attrs"));
        ensureEmptyOrNullAttrs(mark);
        String markType = textProperty(mark, "type");
        if (markType == null || !ALLOWED_MARKS.contains(markType)) {
          throw invalid("UNSUPPORTED_MARK", "허용되지 않은 텍스트 서식(mark)입니다: " + markType);
        }
        ObjectNode outMark = jsonMapper.createObjectNode();
        outMark.put("type", markType);
        outMarks.add(outMark);
      }
      if (!outMarks.isEmpty()) {
        out.set("marks", outMarks);
      }
    }
    return out;
  }

  private ObjectNode validateImage(JsonNode node, ValidationContext context) {
    ensureOnlyAllowedProperties(node, Set.of("type", "attrs"));
    context.imageNodeCount++;
    if (context.imageNodeCount > MAX_IMAGE_NODES) {
      throw invalid("MAX_IMAGES_EXCEEDED", "본문 이미지는 최대 100개까지 첨부할 수 있습니다.");
    }

    JsonNode attrs = node.get("attrs");
    if (attrs == null || !attrs.isObject()) {
      throw invalid("INVALID_IMAGE_ATTRS", "이미지 노드의 attrs가 올바르지 않습니다.");
    }
    ensureOnlyAllowedProperties(attrs, ALLOWED_IMAGE_ATTRS);

    String rawFileId = optionalStringAttr(attrs, "file_id");
    String rawSrc = optionalStringAttr(attrs, "src");

    String resolvedIdFromSrc = null;
    if (rawSrc != null) {
      Matcher matcher = INTERNAL_FILE_URL_PATTERN.matcher(rawSrc);
      if (!matcher.matches()) {
        throw invalid("EXTERNAL_IMAGE_NOT_ALLOWED", "외부 이미지 URL 또는 허용되지 않은 이미지 경로는 사용할 수 없습니다.");
      }
      resolvedIdFromSrc = matcher.group(1);
    }

    String resolvedIdStr;
    if (rawFileId != null) {
      if (!POSITIVE_ID_PATTERN.matcher(rawFileId).matches()) {
        throw invalid("INVALID_IMAGE_ATTRS", "이미지 file_id는 양의 정수 문자열이어야 합니다.");
      }
      if (resolvedIdFromSrc != null && !rawFileId.equals(resolvedIdFromSrc)) {
        throw invalid("INVALID_IMAGE_ATTRS", "이미지 file_id와 src 경로의 파일 ID가 일치하지 않습니다.");
      }
      resolvedIdStr = rawFileId;
    } else if (resolvedIdFromSrc != null) {
      resolvedIdStr = resolvedIdFromSrc;
    } else {
      throw invalid("INVALID_IMAGE_ATTRS", "이미지 노드에는 file_id가 필수입니다.");
    }

    long fileId;
    try {
      fileId = Long.parseLong(resolvedIdStr);
    } catch (NumberFormatException ex) {
      throw invalid("INVALID_IMAGE_ATTRS", "허용 범위를 벗어난 이미지 file_id입니다.");
    }

    String alt = optionalStringAttr(attrs, "alt");
    if (alt != null && alt.codePointCount(0, alt.length()) > MAX_ALT_TITLE_LENGTH) {
      throw invalid("MAX_LENGTH_EXCEEDED", "이미지 alt 텍스트는 500자 이하로 입력해 주세요.");
    }
    String title = optionalStringAttr(attrs, "title");
    if (title != null && title.codePointCount(0, title.length()) > MAX_ALT_TITLE_LENGTH) {
      throw invalid("MAX_LENGTH_EXCEEDED", "이미지 title 텍스트는 500자 이하로 입력해 주세요.");
    }

    context.distinctImageFileIds.add(fileId);

    ObjectNode outAttrs = jsonMapper.createObjectNode();
    outAttrs.put("file_id", resolvedIdStr);
    outAttrs.put("src", "/api/v1/files/" + resolvedIdStr + "/content");
    if (alt != null) {
      outAttrs.put("alt", alt);
    }
    if (title != null) {
      outAttrs.put("title", title);
    }

    ObjectNode out = jsonMapper.createObjectNode();
    out.put("type", "image");
    out.set("attrs", outAttrs);
    return out;
  }

  private String optionalStringAttr(JsonNode attrs, String key) {
    JsonNode value = attrs.get(key);
    if (value == null || value.isNull()) {
      return null;
    }
    if (!value.isString()) {
      throw invalid("INVALID_IMAGE_ATTRS", "이미지 속성 '" + key + "'는 문자열이어야 합니다.");
    }
    String trimmed = value.stringValue().trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private void ensureEmptyOrNullAttrs(JsonNode node) {
    JsonNode attrs = node.get("attrs");
    if (attrs == null || attrs.isNull()) {
      return;
    }
    if (!attrs.isObject() || !attrs.propertyNames().isEmpty()) {
      throw invalid("UNSUPPORTED_ATTRS", "허용되지 않은 노드 속성이 포함되어 있습니다.");
    }
  }

  private void ensureOnlyAllowedProperties(JsonNode objectNode, Set<String> allowed) {
    for (String property : objectNode.propertyNames()) {
      if (!allowed.contains(property)) {
        throw invalid("UNSUPPORTED_PROPERTY", "허용되지 않은 문서 속성이 포함되어 있습니다: " + property);
      }
    }
  }

  private String textProperty(JsonNode node, String key) {
    JsonNode value = node.get(key);
    if (value == null || !value.isString()) {
      return null;
    }
    return value.stringValue();
  }

  private String serialize(JsonNode node) {
    try {
      return jsonMapper.writeValueAsString(node);
    } catch (JacksonException ex) {
      throw invalid("INVALID_STRUCTURE", "description_doc 직렬화에 실패했습니다.");
    }
  }

  private ApiException invalid(String code, String message) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        "입력값을 확인해 주세요.",
        List.of(new FieldErrorItem(FIELD_DESCRIPTION_DOC, code, message)));
  }

  private static final class ValidationContext {
    int imageNodeCount = 0;
    final Set<Long> distinctImageFileIds = new LinkedHashSet<>();
  }
}
