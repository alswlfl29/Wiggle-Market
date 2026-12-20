package com.ssafy.market.meta.mapper;

import com.ssafy.market.meta.domain.Category;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CategoryMapper {

  List<Category> findAllOrdered();
}
