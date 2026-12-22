package com.ssafy.market.product.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorCode;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.product.dto.request.ProductSaleReplaceRequest;
import com.ssafy.market.product.dto.response.SellerSaleRegistrationResponse;
import com.ssafy.market.product.error.ProductErrorCode;
import com.ssafy.market.product.service.ProductSaleRegistrationService;
import com.ssafy.market.sale.dto.response.SaleFileImageResponse;
import com.ssafy.market.sale.dto.response.SaleProductDetailResponse;
import com.ssafy.market.sale.dto.response.SaleViewerContextResponse;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = ProductSaleRegistrationController.class)
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  MemberJwtService.class,
  SignedCsrfService.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class
})
@TestPropertySource(
    properties = {
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.allowed-origins=http://127.0.0.1:5173"
    })
class ProductSaleRegistrationControllerMockMvcTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";

  @Autowired private MockMvc mockMvc;
  @Autowired private MemberJwtService jwtService;
  @Autowired private SignedCsrfService csrfService;
  @Autowired private JsonMapper jsonMapper;

  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private ProductSaleRegistrationService registrationService;

  @Test
  void returns201CreatedSellerSaleForSeller() throws Exception {
    String token = jwtService.issue(20L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    SellerSaleRegistrationResponse response = sampleResponse(1, 1);
    when(registrationService.register(eq(20L), any())).thenReturn(response);

    mockMvc
        .perform(
            post("/api/v1/seller/sales")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "product": {
                        "category_id": "11",
                        "name": "아기 블록 기본 세트",
                        "model_name": "BB-001",
                        "quality_assurance": "품질보증 1년",
                        "description_doc": { "type": "doc", "content": [] },
                        "certification_type": "SAFETY_CONFIRMATION",
                        "certification_number": "CB061R0000-6001",
                        "gallery_image_ids": ["501"]
                      },
                      "sale": {
                        "unit_price": 24000,
                        "supply_quantity": 30,
                        "per_member_limit": 2,
                        "starts_at": "2026-12-22T02:00:00Z",
                        "ends_at": "2026-12-22T09:00:00Z",
                        "delivery_fee": 3000,
                        "dispatch_notice": "결제 완료 후 2영업일 이내 출고합니다."
                      }
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.id").value("801"))
        .andExpect(jsonPath("$.data.product_id").value("601"))
        .andExpect(jsonPath("$.data.display_status").value("SCHEDULED"))
        .andExpect(jsonPath("$.data.product_version").value(1))
        .andExpect(jsonPath("$.data.sale_version").value(1))
        .andExpect(jsonPath("$.data.can_edit").value(true))
        .andExpect(jsonPath("$.data.representative_image.id").value("501"))
        .andExpect(jsonPath("$.meta.server_time", matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void rejectsUnauthenticatedWith401AndMemberRoleWith403() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/seller/sales")
                .header("Origin", ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    String token = jwtService.issue(7L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    mockMvc
        .perform(
            post("/api/v1/seller/sales")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void mapsDomainErrorsToExpectedHttpStatuses() throws Exception {
    String token = jwtService.issue(20L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    when(registrationService.register(eq(20L), any()))
        .thenThrow(new ApiException(CommonErrorCode.FILE_ACCESS_DENIED));
    mockMvc
        .perform(
            post("/api/v1/seller/sales")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FILE_ACCESS_DENIED"));

    when(registrationService.register(eq(20L), any()))
        .thenThrow(new ApiException(ProductErrorCode.PRODUCT_CHECK_REJECTED));
    mockMvc
        .perform(
            post("/api/v1/seller/sales")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.error.code").value("PRODUCT_CHECK_REJECTED"));

    when(registrationService.register(eq(20L), any()))
        .thenThrow(new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE));
    mockMvc
        .perform(
            post("/api/v1/seller/sales")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));
  }

  @Test
  void returns200AndBindsBothVersionsForReplacement() throws Exception {
    String token = jwtService.issue(20L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    when(registrationService.replace(eq(20L), eq("801"), any())).thenReturn(sampleResponse(4, 6));
    mockMvc
        .perform(
            put("/api/v1/seller/sales/801")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"product\":{},\"sale\":{},\"product_version\":3,\"sale_version\":5}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.product_version").value(4))
        .andExpect(jsonPath("$.data.sale_version").value(6))
        .andExpect(jsonPath("$.data.can_edit").value(true));
    ArgumentCaptor<ProductSaleReplaceRequest> request =
        ArgumentCaptor.forClass(ProductSaleReplaceRequest.class);
    verify(registrationService).replace(eq(20L), eq("801"), request.capture());
    org.assertj.core.api.Assertions.assertThat(request.getValue().productVersion()).isEqualTo(3);
    org.assertj.core.api.Assertions.assertThat(request.getValue().saleVersion()).isEqualTo(5);
  }

  @Test
  void replacementEnforcesAuthenticationRoleAndCsrf() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/seller/sales/801")
                .header("Origin", ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnauthorized());
    String token = jwtService.issue(7L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(
            put("/api/v1/seller/sales/801")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(
            put("/api/v1/seller/sales/801")
                .header("Origin", ORIGIN)
                .cookie(new Cookie("wm_auth", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void replacementMapsConflictCheckAndOwnershipErrors() throws Exception {
    String token = jwtService.issue(20L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    for (ErrorCode code :
        List.of(
            CommonErrorCode.INVALID_INPUT,
            CommonErrorCode.RESOURCE_NOT_FOUND,
            CommonErrorCode.VERSION_CONFLICT,
            ProductErrorCode.SALE_NOT_EDITABLE,
            ProductErrorCode.PRODUCT_CHECK_REJECTED,
            CommonErrorCode.SERVICE_UNAVAILABLE)) {
      when(registrationService.replace(eq(20L), eq("801"), any()))
          .thenThrow(new ApiException(code));
      mockMvc
          .perform(
              put("/api/v1/seller/sales/801")
                  .header("Origin", ORIGIN)
                  .header("X-CSRF-Token", csrf)
                  .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().is(code.httpStatus().value()))
          .andExpect(jsonPath("$.error.code").value(code.code()));
    }
  }

  @Test
  void replacementRejectsUnknownFieldsAndMalformedVersions() throws Exception {
    String token = jwtService.issue(20L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    for (String payload : List.of("{\"assessment\":{}}", "{\"product_version\":{}}")) {
      mockMvc
          .perform(
              put("/api/v1/seller/sales/801")
                  .header("Origin", ORIGIN)
                  .header("X-CSRF-Token", csrf)
                  .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(payload))
          .andExpect(status().isBadRequest());
    }
  }

  private SellerSaleRegistrationResponse sampleResponse(int productVersion, int saleVersion) {
    String ts = "2026-12-22T01:00:00.000000Z";
    SaleFileImageResponse image =
        new SaleFileImageResponse(
            "501", "PRODUCT_GALLERY", "image/jpeg", 184320L, "/api/v1/files/501/content", ts);
    return new SellerSaleRegistrationResponse(
        "801",
        "601",
        "아기 블록 기본 세트",
        "11",
        new PublicSellerProfileView(
            "20", "꼬물 장난감 상점", "소개", "0212345678", "https://example.com/store/20"),
        image,
        24000L,
        3000L,
        "2026-12-22T02:00:00.000000Z",
        "2026-12-22T09:00:00.000000Z",
        "SCHEDULED",
        30,
        new SaleProductDetailResponse(
            "601",
            "11",
            "아기 블록 기본 세트",
            "BB-001",
            "BB001",
            "꼬물토이",
            "꼬물완구",
            "2026-10",
            "MONTH",
            Map.of("material", "합성수지"),
            Map.of("country_of_origin", "대한민국"),
            "품질보증 1년",
            jsonMapper.readTree("{\"type\":\"doc\",\"content\":[]}"),
            "SAFETY_CONFIRMATION",
            "CB061R0000-6001",
            List.of("501"),
            List.of(image)),
        2,
        "결제 완료 후 2영업일 이내 출고합니다.",
        new SaleViewerContextResponse(null, null, List.of(), "ROLE_NOT_ALLOWED", "SELLER"),
        productVersion,
        saleVersion,
        30,
        0,
        0,
        true,
        ts,
        ts);
  }
}
