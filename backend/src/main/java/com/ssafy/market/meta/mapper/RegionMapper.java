package com.ssafy.market.meta.mapper;

import com.ssafy.market.meta.domain.Region;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RegionMapper {

  List<Region> findSidoRegions();

  List<Region> findChildrenByParentId(@Param("parentId") Long parentId);

  Optional<Region> findById(@Param("id") Long id);

  Optional<Region> findByCode(@Param("code") String code);

  List<Region> findAncestorsOrderedFromRoot(@Param("regionId") Long regionId);

  List<Long> findDescendantIds(@Param("rootId") Long rootId);

  List<Long> findSelectableDescendantIdsByName(@Param("name") String name);
}
