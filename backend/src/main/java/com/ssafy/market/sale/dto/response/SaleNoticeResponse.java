package com.ssafy.market.sale.dto.response;

import java.util.List;

public record SaleNoticeResponse(
    String saleId,
    String noticeGroupCode,
    List<SaleNoticeFieldResponse> fields,
    String qualityAssurance) {}
