package com.ssafy.market.meta.domain;

import java.util.Map;

/** 품목별 등록 정책에 따라 서버가 검증할 상품 기본 컬럼·JSON 속성·고시·인증 입력 스냅샷. */
public record ProductPolicySubmission(
    Map<String, Object> baseFields,
    DatePrecision manufactureDatePrecision,
    Map<String, Object> attributeValues,
    Map<String, Object> noticeValues,
    CertificationType certificationType,
    String certificationNumber) {}
