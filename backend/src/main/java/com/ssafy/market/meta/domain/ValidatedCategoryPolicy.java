package com.ssafy.market.meta.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public record ValidatedCategoryPolicy(
    Category category,
    List<ParsedFieldDefinition> productFields,
    String noticeGroupCode,
    List<ParsedFieldDefinition> noticeFields,
    List<CategoryCertificationType> certificationTypes,
    boolean policyReady,
    List<String> incompleteReasons) {

  public Set<String> allowedAttributeKeys() {
    return productFields.stream()
        .filter(ParsedFieldDefinition::usesJsonStorage)
        .map(ParsedFieldDefinition::fieldKey)
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  public Set<String> allowedNoticeKeys() {
    return noticeFields.stream()
        .filter(ParsedFieldDefinition::usesJsonStorage)
        .map(ParsedFieldDefinition::fieldKey)
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  public Set<String> productSourceFields() {
    return productFields.stream()
        .map(ParsedFieldDefinition::sourceField)
        .filter(value -> value != null)
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  public Set<String> noticeSourceFields() {
    return noticeFields.stream()
        .map(ParsedFieldDefinition::sourceField)
        .filter(value -> value != null)
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  public Optional<DatePrecision> manufactureDatePrecision() {
    return productFields.stream()
        .filter(field -> "manufactured_on".equals(field.sourceField()))
        .map(ParsedFieldDefinition::datePrecision)
        .filter(precision -> precision != null)
        .findFirst();
  }

  public Optional<CategoryCertificationType> findCertificationType(CertificationType type) {
    if (type == null) {
      return Optional.empty();
    }
    return certificationTypes.stream().filter(item -> item.certificationType() == type).findFirst();
  }
}
