package com.ssafy.market.file.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OrderSnapshotFileReferenceMatcherTest {

  private final OrderSnapshotFileReferenceMatcher matcher =
      new OrderSnapshotFileReferenceMatcher(JsonMapper.builder().build());

  @Test
  void matchesGalleryIdAndContentUrlAndDescriptionDocImages() {
    String snapshot =
        """
        {
          "name": "블록 501 세트",
          "gallery": [
            {
              "id": "502",
              "content_url": "/api/v1/files/502/content"
            }
          ],
          "description_doc": {
            "type": "doc",
            "content": [
              {
                "type": "paragraph",
                "content": [
                  { "type": "text", "text": "파일 503 안내" }
                ]
              },
              {
                "type": "image",
                "attrs": {
                  "src": "/api/v1/files/504/content",
                  "alt": "상세 이미지"
                }
              },
              {
                "type": "image",
                "attrs": {
                  "file_id": "505"
                }
              }
            ]
          }
        }
        """;

    assertThat(matcher.referencesFile(snapshot, 502L)).isTrue();
    assertThat(matcher.referencesFile(snapshot, 504L)).isTrue();
    assertThat(matcher.referencesFile(snapshot, 505L)).isTrue();
    assertThat(matcher.referencesFile(snapshot, 501L)).isFalse();
    assertThat(matcher.referencesFile(snapshot, 503L)).isFalse();
    assertThat(matcher.referencesFile("not-json", 502L)).isFalse();
  }
}
