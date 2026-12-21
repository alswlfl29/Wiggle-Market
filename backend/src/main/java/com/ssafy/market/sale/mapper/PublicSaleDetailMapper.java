package com.ssafy.market.sale.mapper;

import com.ssafy.market.sale.domain.MemberSaleUsageRecord;
import com.ssafy.market.sale.domain.ProductCheckRecord;
import com.ssafy.market.sale.domain.ProductGalleryImageRecord;
import com.ssafy.market.sale.domain.PublicSaleDetailRecord;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PublicSaleDetailMapper {

  Optional<PublicSaleDetailRecord> findSaleDetailById(@Param("saleId") long saleId);

  List<ProductGalleryImageRecord> findProductGalleryImages(@Param("productId") long productId);

  List<ProductCheckRecord> findProductChecks(@Param("productId") long productId);

  Optional<MemberSaleUsageRecord> findMemberSaleUsage(
      @Param("saleId") long saleId, @Param("memberId") long memberId);

  List<Long> findPendingOrderIds(@Param("saleId") long saleId, @Param("buyerId") long buyerId);
}
