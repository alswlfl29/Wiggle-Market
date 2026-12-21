package com.ssafy.market.meta.dto.response;

import java.util.List;

public record RegistrationPolicyResponse(
    PolicyCategoryResponse category,
    List<FieldDefinitionResponse> productFields,
    String noticeGroupCode,
    List<FieldDefinitionResponse> noticeFields,
    List<CertificationTypePolicyResponse> certificationTypes,
    boolean policyReady) {}
