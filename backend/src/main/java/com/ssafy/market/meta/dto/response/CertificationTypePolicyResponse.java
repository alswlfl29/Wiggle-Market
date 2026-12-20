package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CertificationTypePolicyResponse(
    @JsonProperty("certification_type") String certificationType,
    @JsonProperty("number_required") boolean numberRequired,
    @JsonProperty("lookup_supported") boolean lookupSupported,
    @JsonProperty("allow_cert_empty") boolean allowCertEmpty,
    @JsonProperty("allow_unsupported") boolean allowUnsupported,
    @JsonProperty("match_required") boolean matchRequired,
    @JsonProperty("guidance") String guidance) {}
