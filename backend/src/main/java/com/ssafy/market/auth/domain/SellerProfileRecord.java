package com.ssafy.market.auth.domain;

import java.time.LocalDateTime;

public record SellerProfileRecord(
    long memberId,
    String legalName,
    String birthDateEnc,
    String postalCode,
    String roadAddressEnc,
    String detailAddressEnc,
    String displayName,
    String storeUrl,
    String introduction,
    String customerPhone,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
