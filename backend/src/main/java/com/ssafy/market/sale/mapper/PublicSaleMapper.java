package com.ssafy.market.sale.mapper;

import com.ssafy.market.sale.domain.HomeSaleQuery;
import com.ssafy.market.sale.domain.SaleListQuery;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PublicSaleMapper {
  List<SaleSummaryRow> findPublicSales(SaleListQuery query);

  List<SaleSummaryRow> findHomeSales(HomeSaleQuery query);
}
