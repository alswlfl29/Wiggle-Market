package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record RegistrationPolicyResponse(
    @JsonProperty("category") PolicyCategoryResponse category,
    @JsonProperty("product_fields") List<FieldDefinitionResponse> productFields,
    @JsonProperty("notice_group_code") String noticeGroupCode,
    @JsonProperty("notice_fields") List<FieldDefinitionResponse> noticeFields,
    @JsonProperty("certification_types") List<CertificationTypePolicyResponse> certificationTypes,
    @JsonProperty("policy_ready") boolean policyReady) {}
