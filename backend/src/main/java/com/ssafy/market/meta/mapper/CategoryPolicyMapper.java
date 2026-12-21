package com.ssafy.market.meta.mapper;

import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.CategoryProductField;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CategoryPolicyMapper {

  List<CategoryProductField> findProductFieldsByCategoryId(@Param("categoryId") Long categoryId);

  List<CategoryNoticeField> findNoticeFieldsByCategoryId(@Param("categoryId") Long categoryId);

  List<CategoryCertificationType> findCertificationTypesByCategoryId(
      @Param("categoryId") Long categoryId);
}
