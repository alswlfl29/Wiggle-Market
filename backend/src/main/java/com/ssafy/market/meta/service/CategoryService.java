package com.ssafy.market.meta.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.dto.response.CategoryChildResponse;
import com.ssafy.market.meta.dto.response.CategoryItemResponse;
import com.ssafy.market.meta.dto.response.CategoryListResponse;
import com.ssafy.market.meta.mapper.CategoryMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CategoryService {

  private final CategoryMapper categoryMapper;

  public CategoryListResponse getCategories() {
    List<Category> allCategories;
    try {
      allCategories = categoryMapper.findAllOrdered();
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "카테고리 목록을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    Map<Long, Category> topLevelById = new LinkedHashMap<>();
    Map<Long, List<CategoryChildResponse>> childrenByParentId = new LinkedHashMap<>();

    for (Category category : allCategories) {
      if (category.parentId() == null) {
        topLevelById.put(category.id(), category);
        childrenByParentId.put(category.id(), new ArrayList<>());
      }
    }

    for (Category category : allCategories) {
      if (category.parentId() == null) {
        continue;
      }
      List<CategoryChildResponse> children = childrenByParentId.get(category.parentId());
      if (children != null) {
        children.add(
            new CategoryChildResponse(
                String.valueOf(category.id()),
                category.code(),
                category.name(),
                category.displayOrder()));
      }
    }

    List<CategoryItemResponse> items = new ArrayList<>(topLevelById.size());
    for (Category top : topLevelById.values()) {
      List<CategoryChildResponse> children =
          List.copyOf(childrenByParentId.getOrDefault(top.id(), List.of()));
      items.add(
          new CategoryItemResponse(
              String.valueOf(top.id()), top.code(), top.name(), top.displayOrder(), children));
    }

    return new CategoryListResponse(List.copyOf(items));
  }

  /** 대분류 선택 시 하위 품목까지, 품목 선택 시 해당 품목 ID 목록을 반환한다. 미존재 시 빈 목록. */
  public List<Long> findCategoryIdsIncludingChildren(long categoryId) {
    List<Category> allCategories = categoryMapper.findAllOrdered();
    boolean exists = false;
    List<Long> matched = new ArrayList<>();
    for (Category category : allCategories) {
      if (category.id() == categoryId) {
        exists = true;
        matched.add(category.id());
      } else if (category.parentId() != null && category.parentId() == categoryId) {
        matched.add(category.id());
      }
    }
    return exists ? List.copyOf(matched) : List.of();
  }
}
