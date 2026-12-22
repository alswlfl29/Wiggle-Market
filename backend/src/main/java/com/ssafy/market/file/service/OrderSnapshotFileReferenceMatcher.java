package com.ssafy.market.file.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class OrderSnapshotFileReferenceMatcher {

  private final JsonMapper jsonMapper;

  public boolean referencesFile(String productSnapshotJson, long fileId) {
    if (productSnapshotJson == null || productSnapshotJson.isBlank()) {
      return false;
    }
    JsonNode root;
    try {
      root = jsonMapper.readTree(productSnapshotJson);
    } catch (JacksonException ex) {
      return false;
    }
    if (root == null || !root.isObject()) {
      return false;
    }

    String fileIdStr = Long.toString(fileId);
    String expectedPath = "/api/v1/files/" + fileIdStr + "/content";

    if (matchesGallery(root.get("gallery"), fileIdStr, expectedPath)) {
      return true;
    }
    return matchesDescriptionDoc(root.get("description_doc"), fileIdStr, expectedPath);
  }

  private boolean matchesGallery(JsonNode gallery, String fileIdStr, String expectedPath) {
    if (gallery == null || !gallery.isArray()) {
      return false;
    }
    for (JsonNode item : gallery) {
      if (item == null || !item.isObject()) {
        continue;
      }
      if (matchesExactString(item.get("id"), fileIdStr)
          || matchesExactString(item.get("content_url"), expectedPath)
          || matchesExactString(item.get("content_path"), expectedPath)) {
        return true;
      }
    }
    return false;
  }

  private boolean matchesDescriptionDoc(JsonNode node, String fileIdStr, String expectedPath) {
    if (node == null || node.isNull()) {
      return false;
    }
    if (node.isObject()) {
      if (matchesExactString(node.get("type"), "image")) {
        JsonNode attrs = node.get("attrs");
        if (attrs != null && attrs.isObject()) {
          if (matchesExactString(attrs.get("src"), expectedPath)
              || matchesExactString(attrs.get("file_id"), fileIdStr)) {
            return true;
          }
        }
      }
      JsonNode content = node.get("content");
      if (content != null && content.isArray()) {
        for (JsonNode child : content) {
          if (matchesDescriptionDoc(child, fileIdStr, expectedPath)) {
            return true;
          }
        }
      }
    } else if (node.isArray()) {
      for (JsonNode child : node) {
        if (matchesDescriptionDoc(child, fileIdStr, expectedPath)) {
          return true;
        }
      }
    }
    return false;
  }

  private boolean matchesExactString(JsonNode node, String expected) {
    if (node == null || !node.isString()) {
      return false;
    }
    return expected.equals(node.asString().trim());
  }
}
