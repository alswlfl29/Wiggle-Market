package com.ssafy.market.meta.domain;

public record CategoryCertificationType(
    Long categoryId,
    CertificationType certificationType,
    boolean numberRequired,
    boolean lookupSupported,
    boolean allowCertEmpty,
    boolean allowUnsupported,
    boolean matchRequired,
    String guidance) {

  public boolean isRegistrablePath() {
    return lookupSupported || allowUnsupported;
  }
}
