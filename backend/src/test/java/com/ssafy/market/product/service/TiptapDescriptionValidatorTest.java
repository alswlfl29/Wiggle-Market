package com.ssafy.market.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.product.domain.ValidatedTiptapDescription;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class TiptapDescriptionValidatorTest {

  private final JsonMapper jsonMapper = JsonMapper.builder().build();
  private final TiptapDescriptionValidator validator = new TiptapDescriptionValidator(jsonMapper);

  @Test
  void acceptsAllowedStructureAndDeduplicatesImageFileIds() {
    JsonNode doc =
        jsonMapper.readTree(
            """
            {
              "type": "doc",
              "content": [
                {
                  "type": "heading",
                  "attrs": { "level": 2 },
                  "content": [
                    { "type": "text", "text": "상품 특징", "marks": [{ "type": "bold" }] }
                  ]
                },
                {
                  "type": "bulletList",
                  "content": [
                    {
                      "type": "listItem",
                      "content": [
                        {
                          "type": "paragraph",
                          "content": [
                            { "type": "text", "text": "친환경 소재" },
                            { "type": "hardBreak" },
                            { "type": "text", "text": "안전한 마감" }
                          ]
                        }
                      ]
                    }
                  ]
                },
                {
                  "type": "image",
                  "attrs": { "file_id": "511", "alt": "상세 이미지 1" }
                },
                {
                  "type": "image",
                  "attrs": {
                    "file_id": "511",
                    "src": "/api/v1/files/511/content",
                    "title": "동일 이미지 재사용"
                  }
                },
                {
                  "type": "image",
                  "attrs": { "src": "/api/v1/files/512/content" }
                }
              ]
            }
            """);

    ValidatedTiptapDescription result = validator.validate(doc);

    assertThat(result.distinctImageFileIds()).containsExactly(511L, 512L);
    assertThat(result.normalizedDoc().get("content").get(2).get("attrs").get("src").stringValue())
        .isEqualTo("/api/v1/files/511/content");
    assertThat(
            result.normalizedDoc().get("content").get(4).get("attrs").get("file_id").stringValue())
        .isEqualTo("512");
  }

  @Test
  void acceptsExactly100ImageNodesAndRejects101() {
    ObjectNode doc100 = buildImageDoc(100);
    ValidatedTiptapDescription ok = validator.validate(doc100);
    assertThat(ok.distinctImageFileIds()).hasSize(100);

    ObjectNode doc101 = buildImageDoc(101);
    assertThatThrownBy(() -> validator.validate(doc101))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).anyMatch(f -> "MAX_IMAGES_EXCEEDED".equals(f.code()));
        });
  }

  @Test
  void rejectsDocumentExceeding1MiB() {
    String hugeText = "a".repeat(TiptapDescriptionValidator.MAX_BYTES + 100);
    ObjectNode doc = jsonMapper.createObjectNode();
    doc.put("type", "doc");
    ArrayNode content = doc.putArray("content");
    ObjectNode p = content.addObject();
    p.put("type", "paragraph");
    ObjectNode textNode = p.putArray("content").addObject();
    textNode.put("type", "text");
    textNode.put("text", hugeText);

    assertThatThrownBy(() -> validator.validate(doc))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).anyMatch(f -> "MAX_SIZE_EXCEEDED".equals(f.code()));
        });
  }

  @Test
  void rejectsMaliciousHtmlScriptMarkEventAttrAndExternalImageUrls() {
    JsonNode htmlNode =
        jsonMapper.readTree(
            """
            { "type": "doc", "content": [{ "type": "html", "text": "<script>alert(1)</script>" }] }
            """);
    assertInvalidInput(htmlNode);

    JsonNode javascriptMark =
        jsonMapper.readTree(
            """
            {
              "type": "doc",
              "content": [{
                "type": "paragraph",
                "content": [{
                  "type": "text",
                  "text": "click",
                  "marks": [{ "type": "link", "attrs": { "href": "javascript:alert(1)" } }]
                }]
              }]
            }
            """);
    assertInvalidInput(javascriptMark);

    JsonNode externalImage =
        jsonMapper.readTree(
            """
            {
              "type": "doc",
              "content": [{
                "type": "image",
                "attrs": { "file_id": "511", "src": "https://evil.example/a.png" }
              }]
            }
            """);
    assertInvalidInput(externalImage);

    JsonNode dataUriImage =
        jsonMapper.readTree(
            """
            {
              "type": "doc",
              "content": [{
                "type": "image",
                "attrs": { "src": "data:image/png;base64,iVBORw0KGgo=" }
              }]
            }
            """);
    assertInvalidInput(dataUriImage);

    JsonNode eventAttrImage =
        jsonMapper.readTree(
            """
            {
              "type": "doc",
              "content": [{
                "type": "image",
                "attrs": { "file_id": "511", "onerror": "alert(1)" }
              }]
            }
            """);
    assertInvalidInput(eventAttrImage);

    JsonNode mismatchedIds =
        jsonMapper.readTree(
            """
            {
              "type": "doc",
              "content": [{
                "type": "image",
                "attrs": { "file_id": "511", "src": "/api/v1/files/512/content" }
              }]
            }
            """);
    assertInvalidInput(mismatchedIds);
  }

  private void assertInvalidInput(JsonNode doc) {
    assertThatThrownBy(() -> validator.validate(doc))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
  }

  private ObjectNode buildImageDoc(int count) {
    ObjectNode doc = jsonMapper.createObjectNode();
    doc.put("type", "doc");
    ArrayNode content = doc.putArray("content");
    for (int i = 1; i <= count; i++) {
      ObjectNode img = content.addObject();
      img.put("type", "image");
      ObjectNode attrs = img.putObject("attrs");
      attrs.put("file_id", String.valueOf(500 + i));
    }
    return doc;
  }
}
