package com.ssafy.market.meta.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.CategoryProductField;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.domain.Region;
import com.ssafy.market.meta.domain.RegionLevel;
import com.ssafy.market.meta.mapper.CategoryMapper;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.meta.mapper.RegionMapper;
import com.ssafy.market.meta.service.CategoryPolicyService;
import com.ssafy.market.meta.service.CategoryPolicyValidator;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.meta.service.RegionService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {CategoryController.class, RegionController.class})
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  CategoryService.class,
  CategoryPolicyService.class,
  CategoryPolicyValidator.class,
  RegionService.class
})
class MetaControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";

  private static final Region SEOUL = new Region(1L, null, "1100000000", "서울특별시", RegionLevel.SIDO);
  private static final Region GANGNAM =
      new Region(110L, 1L, "1168000000", "강남구", RegionLevel.SIGUNGU);
  private static final Region YEOKSAM =
      new Region(1101L, 110L, "1168010100", "역삼동", RegionLevel.DONG);
  private static final Region SEJONG_SIDO =
      new Region(3L, null, "3600000000", "세종특별자치시", RegionLevel.SIDO);
  private static final Region SEJONG_SIGUNGU =
      new Region(310L, 3L, "3611000000", "세종특별자치시", RegionLevel.SIGUNGU);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;
  @MockitoBean private CategoryMapper categoryMapper;
  @MockitoBean private CategoryPolicyMapper categoryPolicyMapper;
  @MockitoBean private RegionMapper regionMapper;

  @Test
  void getCategoriesReturnsTwoLevelTreeWrappedInApiResponse() throws Exception {
    when(categoryMapper.findAllOrdered())
        .thenReturn(
            List.of(
                new Category(1L, null, "MOBILITY", "외출·이동", 1),
                new Category(101L, 1L, "STROLLER", "유모차", 1)));

    mockMvc
        .perform(get("/api/v1/categories").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].id").value("1"))
        .andExpect(jsonPath("$.data.items[0].code").value("MOBILITY"))
        .andExpect(jsonPath("$.data.items[0].name").value("외출·이동"))
        .andExpect(jsonPath("$.data.items[0].display_order").value(1))
        .andExpect(jsonPath("$.data.items[0].children[0].id").value("101"))
        .andExpect(jsonPath("$.data.items[0].children[0].code").value("STROLLER"))
        .andExpect(jsonPath("$.data.items[0].children[0].name").value("유모차"))
        .andExpect(jsonPath("$.data.items[0].children[0].display_order").value(1))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void getCategoriesReturns503WhenDataAccessFails() throws Exception {
    when(categoryMapper.findAllOrdered())
        .thenThrow(new DataAccessResourceFailureException("connection refused"));

    mockMvc
        .perform(get("/api/v1/categories").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));
  }

  @Test
  void getRegionsSupportsSidoRootAndParentChildrenLookup() throws Exception {
    when(regionMapper.findSidoRegions()).thenReturn(List.of(SEOUL));

    mockMvc
        .perform(get("/api/v1/regions").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].id").value("1"))
        .andExpect(jsonPath("$.data.items[0].parent_id").value(nullValue()))
        .andExpect(jsonPath("$.data.items[0].level").value("SIDO"))
        .andExpect(jsonPath("$.data.items[0].path[0].name").value("서울특별시"));

    when(regionMapper.findAncestorsOrderedFromRoot(110L)).thenReturn(List.of(SEOUL, GANGNAM));
    when(regionMapper.findChildrenByParentId(110L)).thenReturn(List.of(YEOKSAM));

    mockMvc
        .perform(
            get("/api/v1/regions").param("parent_id", "110").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].id").value("1101"))
        .andExpect(jsonPath("$.data.items[0].parent_id").value("110"))
        .andExpect(jsonPath("$.data.items[0].code").value("1168010100"))
        .andExpect(jsonPath("$.data.items[0].name").value("역삼동"))
        .andExpect(jsonPath("$.data.items[0].level").value("DONG"))
        .andExpect(jsonPath("$.data.items[0].path.length()").value(3));
  }

  @Test
  void getRegionsReturns404ForMissingParentAnd400ForInvalidParentId() throws Exception {
    when(regionMapper.findAncestorsOrderedFromRoot(999999L)).thenReturn(List.of());

    mockMvc
        .perform(
            get("/api/v1/regions").param("parent_id", "999999").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    mockMvc
        .perform(
            get("/api/v1/regions").param("parent_id", "invalid").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("parent_id"));
  }

  @Test
  void resolveRegionSupportsDongAndSigunguFallbackAndRejectsInvalidRequests() throws Exception {
    when(regionMapper.findByCode("1168010100")).thenReturn(Optional.of(YEOKSAM));
    when(regionMapper.findAncestorsOrderedFromRoot(1101L))
        .thenReturn(List.of(SEOUL, GANGNAM, YEOKSAM));

    mockMvc
        .perform(
            post("/api/v1/regions/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"region_code\":\"1168010100\",\"level\":\"DONG\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("1101"))
        .andExpect(jsonPath("$.data.parent_id").value("110"))
        .andExpect(jsonPath("$.data.code").value("1168010100"))
        .andExpect(jsonPath("$.data.name").value("역삼동"))
        .andExpect(jsonPath("$.data.level").value("DONG"))
        .andExpect(jsonPath("$.data.path[2].name").value("역삼동"));

    when(regionMapper.findByCode("3611000000")).thenReturn(Optional.of(SEJONG_SIGUNGU));
    when(regionMapper.findAncestorsOrderedFromRoot(310L))
        .thenReturn(List.of(SEJONG_SIDO, SEJONG_SIGUNGU));

    mockMvc
        .perform(
            post("/api/v1/regions/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"region_code\":\"3611000000\",\"level\":\"SIGUNGU\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("310"))
        .andExpect(jsonPath("$.data.level").value("SIGUNGU"));

    when(regionMapper.findByCode("9999999999")).thenReturn(Optional.empty());

    mockMvc
        .perform(
            post("/api/v1/regions/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"region_code\":\"9999999999\",\"level\":\"DONG\"}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.error.code").value("REGION_MAPPING_FAILED"));

    mockMvc
        .perform(
            post("/api/v1/regions/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"region_code\":\"1100000000\",\"level\":\"SIDO\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("level"));

    mockMvc
        .perform(
            post("/api/v1/regions/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"region_code\":\"1168010100\",\"level\":\"DONG\",\"road_address\":\"서울특별시 강남구 테헤란로 123\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.error.fields[0].field").value("road_address"));
  }

  @Test
  void getRegistrationPolicyReturnsVerifiedPolicyAndIncompletePolicyAndErrors() throws Exception {
    Category stroller = new Category(101L, 1L, "STROLLER", "유모차", 1);
    when(categoryMapper.findById(101L)).thenReturn(Optional.of(stroller));
    when(categoryPolicyMapper.findProductFieldsByCategoryId(101L))
        .thenReturn(
            List.of(
                new CategoryProductField(
                    1L,
                    101L,
                    "model_name",
                    "모델명",
                    FieldValueType.TEXT,
                    true,
                    "model_name",
                    "{\"max_length\":200}",
                    1),
                new CategoryProductField(
                    2L,
                    101L,
                    "manufactured_on",
                    "제조년월",
                    FieldValueType.MONTH,
                    false,
                    "manufactured_on",
                    "{\"date_precision\":\"MONTH\"}",
                    2),
                new CategoryProductField(
                    3L,
                    101L,
                    "folding_type",
                    "접이 방식",
                    FieldValueType.SELECT,
                    false,
                    null,
                    "{\"options\":[\"원터치\",\"양손\"]}",
                    3)));
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(101L))
        .thenReturn(
            List.of(
                new CategoryNoticeField(
                    1L,
                    101L,
                    "INFANT_GOODS",
                    "name",
                    "품명",
                    FieldValueType.TEXT,
                    true,
                    "name",
                    "{\"max_length\":100}",
                    1),
                new CategoryNoticeField(
                    2L,
                    101L,
                    "INFANT_GOODS",
                    "country_of_origin",
                    "제조국",
                    FieldValueType.TEXT,
                    true,
                    null,
                    "{\"max_length\":100}",
                    2)));
    when(categoryPolicyMapper.findCertificationTypesByCategoryId(101L))
        .thenReturn(
            List.of(
                new CategoryCertificationType(
                    101L,
                    CertificationType.SAFETY_CONFIRMATION,
                    true,
                    true,
                    false,
                    false,
                    true,
                    "해당 제품의 안전확인 신고번호와 공식 모델명을 입력하세요.")));

    mockMvc
        .perform(
            get("/api/v1/categories/101/registration-policy").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.category.id").value("101"))
        .andExpect(jsonPath("$.data.category.code").value("STROLLER"))
        .andExpect(jsonPath("$.data.category.name").value("유모차"))
        .andExpect(jsonPath("$.data.category.parent_id").value("1"))
        .andExpect(jsonPath("$.data.product_fields[0].field_key").value("model_name"))
        .andExpect(jsonPath("$.data.product_fields[0].source_field").value("model_name"))
        .andExpect(jsonPath("$.data.product_fields[1].value_type").value("MONTH"))
        .andExpect(jsonPath("$.data.product_fields[1].validation.date_precision").value("MONTH"))
        .andExpect(jsonPath("$.data.product_fields[2].source_field").value(nullValue()))
        .andExpect(jsonPath("$.data.product_fields[2].validation.options[0]").value("원터치"))
        .andExpect(jsonPath("$.data.notice_group_code").value("INFANT_GOODS"))
        .andExpect(jsonPath("$.data.notice_fields[0].source_field").value("name"))
        .andExpect(jsonPath("$.data.notice_fields[1].source_field").value(nullValue()))
        .andExpect(
            jsonPath("$.data.certification_types[0].certification_type")
                .value("SAFETY_CONFIRMATION"))
        .andExpect(jsonPath("$.data.certification_types[0].number_required").value(true))
        .andExpect(jsonPath("$.data.certification_types[0].lookup_supported").value(true))
        .andExpect(jsonPath("$.data.certification_types[0].allow_cert_empty").value(false))
        .andExpect(jsonPath("$.data.certification_types[0].allow_unsupported").value(false))
        .andExpect(jsonPath("$.data.certification_types[0].match_required").value(true))
        .andExpect(jsonPath("$.data.policy_ready").value(true))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));

    // 미완성 품목 -> 200 OK, policy_ready=false
    Category unverified = new Category(201L, 2L, "FEEDING_BOTTLE", "젖병·젖꼭지", 1);
    when(categoryMapper.findById(201L)).thenReturn(Optional.of(unverified));
    when(categoryPolicyMapper.findProductFieldsByCategoryId(201L)).thenReturn(List.of());
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(201L)).thenReturn(List.of());
    when(categoryPolicyMapper.findCertificationTypesByCategoryId(201L)).thenReturn(List.of());

    mockMvc
        .perform(
            get("/api/v1/categories/201/registration-policy").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.category.id").value("201"))
        .andExpect(jsonPath("$.data.notice_group_code").value(nullValue()))
        .andExpect(jsonPath("$.data.policy_ready").value(false));

    // 대분류 조회 -> 422 CATEGORY_POLICY_INVALID
    Category top = new Category(1L, null, "MOBILITY", "외출·이동", 1);
    when(categoryMapper.findById(1L)).thenReturn(Optional.of(top));
    when(categoryPolicyMapper.findProductFieldsByCategoryId(1L)).thenReturn(List.of());
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(1L)).thenReturn(List.of());
    when(categoryPolicyMapper.findCertificationTypesByCategoryId(1L)).thenReturn(List.of());

    mockMvc
        .perform(get("/api/v1/categories/1/registration-policy").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.error.code").value("CATEGORY_POLICY_INVALID"));

    // 미존재 품목 -> 404 RESOURCE_NOT_FOUND
    when(categoryMapper.findById(999999L)).thenReturn(Optional.empty());
    mockMvc
        .perform(
            get("/api/v1/categories/999999/registration-policy").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    // 잘못된 ID 형식 -> 400 INVALID_INPUT
    mockMvc
        .perform(
            get("/api/v1/categories/invalid/registration-policy")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("category_id"));
  }
}
