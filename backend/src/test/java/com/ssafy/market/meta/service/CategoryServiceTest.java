package com.ssafy.market.meta.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.dto.response.CategoryItemResponse;
import com.ssafy.market.meta.dto.response.CategoryListResponse;
import com.ssafy.market.meta.mapper.CategoryMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

  @Mock private CategoryMapper categoryMapper;

  private CategoryService categoryService;

  @BeforeEach
  void setUp() {
    categoryService = new CategoryService(categoryMapper);
  }

  @Test
  void returnsTwoLevelCategoryHierarchyInDisplayOrder() {
    when(categoryMapper.findAllOrdered())
        .thenReturn(
            List.of(
                new Category(1L, null, "MOBILITY", "외출·이동", 1),
                new Category(2L, null, "FEEDING", "수유·이유식", 2),
                new Category(101L, 1L, "STROLLER", "유모차", 1),
                new Category(102L, 1L, "CAR_SEAT", "카시트", 2),
                new Category(201L, 2L, "FEEDING_BOTTLE", "젖병·젖꼭지", 1),
                // 3단계 이하 데이터는 META-01 2단계 계약에 따라 노출하지 않는다
                new Category(1001L, 101L, "DOUBLE_STROLLER", "쌍둥이 유모차", 1)));

    CategoryListResponse response = categoryService.getCategories();

    assertThat(response.items()).hasSize(2);
    CategoryItemResponse first = response.items().get(0);
    assertThat(first.id()).isEqualTo("1");
    assertThat(first.code()).isEqualTo("MOBILITY");
    assertThat(first.name()).isEqualTo("외출·이동");
    assertThat(first.displayOrder()).isEqualTo(1);
    assertThat(first.children()).hasSize(2);
    assertThat(first.children().get(0).id()).isEqualTo("101");
    assertThat(first.children().get(0).code()).isEqualTo("STROLLER");
    assertThat(first.children().get(1).id()).isEqualTo("102");

    CategoryItemResponse second = response.items().get(1);
    assertThat(second.id()).isEqualTo("2");
    assertThat(second.children()).hasSize(1);
    assertThat(second.children().get(0).code()).isEqualTo("FEEDING_BOTTLE");
  }

  @Test
  void throwsServiceUnavailableWhenDatabaseLookupFails() {
    when(categoryMapper.findAllOrdered())
        .thenThrow(new DataAccessResourceFailureException("db down"));

    assertThatThrownBy(() -> categoryService.getCategories())
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiException = (ApiException) ex;
          assertThat(apiException.errorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE);
        });
  }
}
