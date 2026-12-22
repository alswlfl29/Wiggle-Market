package com.ssafy.market.product.mapper;

import com.ssafy.market.product.domain.ProductCheckInsertRow;
import com.ssafy.market.product.domain.ProductEditTarget;
import com.ssafy.market.product.domain.ProductImageInsertRow;
import com.ssafy.market.product.domain.ProductInsertCommand;
import com.ssafy.market.product.domain.SaleEditTarget;
import com.ssafy.market.product.domain.SaleInsertCommand;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProductRegistrationMapper {

  Optional<ProductEditTarget> findProductForEdit(
      @Param("productId") long productId, @Param("lock") boolean lock);

  Optional<SaleEditTarget> findSaleForEdit(
      @Param("saleId") long saleId, @Param("lock") boolean lock);

  Optional<Long> findOrderForEdit(@Param("saleId") long saleId, @Param("lock") boolean lock);

  int updateProduct(
      @Param("product") ProductInsertCommand product,
      @Param("version") int version,
      @Param("now") LocalDateTime now);

  int updateSale(
      @Param("sale") SaleInsertCommand sale,
      @Param("version") int version,
      @Param("now") LocalDateTime now);

  void deleteProductImages(@Param("productId") long productId);

  void deleteProductDescriptionImages(@Param("productId") long productId);

  void deleteProductChecks(@Param("productId") long productId);

  void insertProduct(ProductInsertCommand command);

  void insertProductImages(@Param("images") List<ProductImageInsertRow> images);

  void insertProductDescriptionImages(
      @Param("productId") long productId, @Param("fileIds") List<Long> fileIds);

  void insertProductChecks(@Param("checks") List<ProductCheckInsertRow> checks);

  void insertSale(SaleInsertCommand command);
}
