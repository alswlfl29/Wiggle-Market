package com.ssafy.market.meta.domain;

public enum CertificationType {
  SAFETY_CERTIFICATION,
  SAFETY_CONFIRMATION,
  SUPPLIER_CONFORMITY,
  NOT_APPLICABLE;

  public static CertificationType fromCodeOrNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return CertificationType.valueOf(value.trim());
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }
}
