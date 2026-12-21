package com.ssafy.market.meta.dto.response;

public record CertificationTypePolicyResponse(
    String certificationType,
    boolean numberRequired,
    boolean lookupSupported,
    boolean allowCertEmpty,
    boolean allowUnsupported,
    boolean matchRequired,
    String guidance) {}
