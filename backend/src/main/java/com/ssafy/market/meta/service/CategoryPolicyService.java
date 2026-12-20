package com.ssafy.market.meta.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.CategoryProductField;
import com.ssafy.market.meta.domain.ParsedFieldDefinition;
import com.ssafy.market.meta.domain.ProductPolicySubmission;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.dto.response.CertificationTypePolicyResponse;
import com.ssafy.market.meta.dto.response.FieldDefinitionResponse;
import com.ssafy.market.meta.dto.response.PolicyCategoryResponse;
import com.ssafy.market.meta.dto.response.RegistrationPolicyResponse;
import com.ssafy.market.meta.mapper.CategoryMapper;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CategoryPolicyService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");

  private final CategoryMapper categoryMapper;
  private final CategoryPolicyMapper categoryPolicyMapper;
  private final CategoryPolicyValidator categoryPolicyValidator;

  /** META-02: 품목별 등록 정책(속성·고시·인증) 조회. 미완성 품목은 policy_ready=false로 반환한다. */
  public RegistrationPolicyResponse getRegistrationPolicy(String rawCategoryId) {
    Long categoryId = parsePositiveCategoryId(rawCategoryId);
    ValidatedCategoryPolicy validated = loadValidatedPolicy(categoryId);
    return toResponse(validated);
  }

  /** 내부 도메인 서비스(상품 등록·수정·사전 검사)용 품목 정책 조회. */
  public ValidatedCategoryPolicy loadValidatedPolicy(Long categoryId) {
    if (categoryId == null || categoryId <= 0) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("category_id", "INVALID_FORMAT", "양의 정수 품목 ID를 입력해 주세요.")));
    }

    Category category;
    List<CategoryProductField> productFields;
    List<CategoryNoticeField> noticeFields;
    List<CategoryCertificationType> certificationTypes;
    try {
      category =
          categoryMapper
              .findById(categoryId)
              .orElseThrow(
                  () -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "품목을 찾을 수 없습니다."));
      productFields = categoryPolicyMapper.findProductFieldsByCategoryId(categoryId);
      noticeFields = categoryPolicyMapper.findNoticeFieldsByCategoryId(categoryId);
      certificationTypes = categoryPolicyMapper.findCertificationTypesByCategoryId(categoryId);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "품목별 등록 정책을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    return categoryPolicyValidator.validateDefinition(
        category, productFields, noticeFields, certificationTypes);
  }

  /** 서버 측 상품 등록·수정 입력 검증. 미완성 품목은 422 CATEGORY_POLICY_INVALID로 차단한다. */
  public ValidatedCategoryPolicy validateProductSubmission(
      Long categoryId, ProductPolicySubmission submission) {
    ValidatedCategoryPolicy policy = loadValidatedPolicy(categoryId);
    categoryPolicyValidator.validateSubmission(policy, submission);
    return policy;
  }

  private Long parsePositiveCategoryId(String rawCategoryId) {
    String trimmed = rawCategoryId == null ? "" : rawCategoryId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("category_id", "INVALID_FORMAT", "양의 정수 품목 ID를 입력해 주세요.")));
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("category_id", "INVALID_FORMAT", "허용 범위를 벗어난 품목 ID입니다.")));
    }
  }

  private RegistrationPolicyResponse toResponse(ValidatedCategoryPolicy policy) {
    Category category = policy.category();
    PolicyCategoryResponse categoryDto =
        new PolicyCategoryResponse(
            String.valueOf(category.id()),
            category.code(),
            category.name(),
            category.parentId() == null ? null : String.valueOf(category.parentId()));

    List<FieldDefinitionResponse> productFieldDtos =
        policy.productFields().stream().map(this::toFieldResponse).toList();
    List<FieldDefinitionResponse> noticeFieldDtos =
        policy.noticeFields().stream().map(this::toFieldResponse).toList();
    List<CertificationTypePolicyResponse> certificationDtos =
        policy.certificationTypes().stream()
            .map(item ->
                new CertificationTypePolicyResponse(
                    item.certificationType().name(),
                    item.numberRequired(),
                    item.lookupSupported(),
                    item.allowCertEmpty(),
                    item.allowUnsupported(),
                    item.matchRequired(),
                    item.guidance()))
            .toList();

    return new RegistrationPolicyResponse(
        categoryDto,
        productFieldDtos,
        policy.noticeGroupCode(),
        noticeFieldDtos,
        certificationDtos,
        policy.policyReady());
  }

  private FieldDefinitionResponse toFieldResponse(ParsedFieldDefinition field) {
    return new FieldDefinitionResponse(
        field.fieldKey(),
        field.label(),
        field.valueType().name(),
        field.required(),
        field.sourceField(),
        field.validation(),
        field.displayOrder());
  }
}
