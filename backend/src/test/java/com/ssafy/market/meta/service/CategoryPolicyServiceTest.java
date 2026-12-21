package com.ssafy.market.meta.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.DatePrecision;
import com.ssafy.market.meta.domain.ProductPolicySubmission;
import com.ssafy.market.meta.dto.response.RegistrationPolicyResponse;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.mapper.CategoryMapper;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.json.JsonMapper;

class CategoryPolicyServiceTest {

  private CategoryMapper categoryMapper;
  private CategoryPolicyMapper categoryPolicyMapper;
  private CategoryPolicyService service;

  @BeforeEach
  void setUp() {
    categoryMapper = mock(CategoryMapper.class);
    categoryPolicyMapper = mock(CategoryPolicyMapper.class);
    CategoryPolicyValidator validator = new CategoryPolicyValidator(JsonMapper.builder().build());
    service = new CategoryPolicyService(categoryMapper, categoryPolicyMapper, validator);
  }

  @Test
  void returnsIncompletePolicyOnReadAndBlocksOnSubmission() {
    Category unverified = new Category(201L, 2L, "FEEDING_BOTTLE", "젖병·젖꼭지", 1);
    when(categoryMapper.findById(201L)).thenReturn(Optional.of(unverified));
    when(categoryPolicyMapper.findProductFieldsByCategoryId(201L)).thenReturn(List.of());
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(201L)).thenReturn(List.of());
    when(categoryPolicyMapper.findCertificationTypesByCategoryId(201L)).thenReturn(List.of());

    RegistrationPolicyResponse response = service.getRegistrationPolicy("201");
    assertThat(response.policyReady()).isFalse();
    assertThat(response.noticeGroupCode()).isNull();

    ProductPolicySubmission submission =
        new ProductPolicySubmission(
            Map.of(),
            DatePrecision.MONTH,
            Map.of(),
            Map.of(),
            CertificationType.SAFETY_CONFIRMATION,
            "CB132R070-4001");
    assertThatThrownBy(() -> service.validateProductSubmission(201L, submission))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);
  }

  @Test
  void rejectsInvalidCategoryIdAndPropagatesServiceUnavailableOnDbFailure() {
    assertThatThrownBy(() -> service.getRegistrationPolicy("0"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    assertThatThrownBy(() -> service.loadValidatedPolicy(-1L))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    when(categoryMapper.findById(101L))
        .thenThrow(new DataAccessResourceFailureException("db down"));
    assertThatThrownBy(() -> service.getRegistrationPolicy("101"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE);
  }
}
