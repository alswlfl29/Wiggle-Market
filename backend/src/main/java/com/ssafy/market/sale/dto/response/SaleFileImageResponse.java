package com.ssafy.market.sale.dto.response;

import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.sale.domain.ProductGalleryImageRecord;
import java.time.ZoneOffset;

public record SaleFileImageResponse(
    String id,
    String purpose,
    String mimeType,
    long byteSize,
    String contentUrl,
    String createdAt) {

  public static SaleFileImageResponse from(ProductGalleryImageRecord image) {
    return new SaleFileImageResponse(
        String.valueOf(image.fileId()),
        image.purpose(),
        image.mimeType(),
        image.byteSize(),
        "/api/v1/files/" + image.fileId() + "/content",
        ServerTime.format(image.createdAt().toInstant(ZoneOffset.UTC)));
  }
}
