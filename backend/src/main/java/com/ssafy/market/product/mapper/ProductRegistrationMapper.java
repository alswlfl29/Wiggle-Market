package com.ssafy.market.product.mapper;

import com.ssafy.market.product.domain.ProductCheckInsertRow;
import com.ssafy.market.product.domain.ProductImageInsertRow;
import com.ssafy.market.product.domain.ProductInsertCommand;
import com.ssafy.market.product.domain.SaleInsertCommand;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProductRegistrationMapper {

  void insertProduct(ProductInsertCommand command);

  void insertProductImages(@Param("images") List<ProductImageInsertRow> images);

  void insertProductDescriptionImages(
      @Param("productId") long productId, @Param("fileIds") List<Long> fileIds);

  void insertProductChecks(@Param("checks") List<ProductCheckInsertRow> checks);

  void insertSale(SaleInsertCommand command);
}
