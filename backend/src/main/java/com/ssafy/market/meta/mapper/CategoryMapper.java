package com.ssafy.market.meta.mapper;

import com.ssafy.market.meta.domain.Category;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CategoryMapper {

  List<Category> findAllOrdered();

  Optional<Category> findById(@Param("id") Long id);
}
