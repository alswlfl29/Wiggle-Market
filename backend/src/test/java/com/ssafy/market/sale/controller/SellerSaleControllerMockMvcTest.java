package com.ssafy.market.sale.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.masking.SellerMaskedRecipientView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.order.dto.response.OrderPaymentOperationResponse;
import com.ssafy.market.order.dto.response.OrderStatusCountsResponse;
import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.question.dto.response.QuestionResponse;
import com.ssafy.market.sale.dto.response.SaleSummaryResponse;
import com.ssafy.market.sale.dto.response.SellerOrderDetailResponse;
import com.ssafy.market.sale.dto.response.SellerOrderSummaryResponse;
import com.ssafy.market.sale.dto.response.SellerSaleIndexResponse;
import com.ssafy.market.sale.dto.response.SellerSaleListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleOrderListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleQuestionListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleStatusCountsResponse;
import com.ssafy.market.sale.service.SellerSaleQueryService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = SellerSaleController.class)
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
class SellerSaleControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";

  @Autowired private MockMvc mockMvc;
  @Autowired private MemberJwtService jwtService;

  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SellerSaleQueryService sellerSaleQueryService;

  @Test
  void returns401WithoutAuthAnd403ForNonSellerRoles() throws Exception {
    mockMvc
        .perform(get("/api/v1/seller/sales").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    String memberToken = jwtService.issue(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    mockMvc
        .perform(
            get("/api/v1/seller/sales")
                .cookie(new Cookie("wm_auth", memberToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    String adminToken = jwtService.issue(99L);
    when(memberRoleMapper.findCurrentRole(99L)).thenReturn(Optional.of("ADMIN"));

    mockMvc
        .perform(
            get("/api/v1/seller/sales/801/orders")
                .cookie(new Cookie("wm_auth", adminToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void returnsProduct01SellerSalesContract() throws Exception {
    String sellerToken = jwtService.issue(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    SellerSaleIndexResponse item =
        new SellerSaleIndexResponse(
            "801",
            "601",
            "아기 블록 기본 세트",
            "11",
            sampleSeller(),
            sampleImage(),
            24000L,
            3000L,
            "2026-12-14T00:00:00.000000Z",
            "2026-12-14T09:00:00.000000Z",
            "ON_SALE",
            28,
            new OrderStatusCountsResponse(1L, 1L, 0L, 0L, 0L, 0L),
            new QuestionCounts(1L, 0L, 1L));
    SellerSaleListResponse response =
        new SellerSaleListResponse(
            List.of(item),
            1,
            20,
            false,
            new SellerSaleStatusCountsResponse(1L, 0L, 1L, 0L, 0L, 0L));

    when(sellerSaleQueryService.searchMySales(
            eq(20L),
            eq("블록"),
            eq("ON_SALE"),
            eq("HAS_ANSWERED"),
            eq(null),
            eq(null),
            eq(1),
            eq(20)))
        .thenReturn(response);

    mockMvc
        .perform(
            get("/api/v1/seller/sales")
                .param("q", "블록")
                .param("display_status", "ON_SALE")
                .param("question_filter", "HAS_ANSWERED")
                .param("page", "1")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items[0].id").value("801"))
        .andExpect(jsonPath("$.data.items[0].product_id").value("601"))
        .andExpect(jsonPath("$.data.items[0].display_status").value("ON_SALE"))
        .andExpect(jsonPath("$.data.items[0].order_counts.payment_pending").value(1))
        .andExpect(jsonPath("$.data.items[0].question_counts.answered").value(1))
        .andExpect(jsonPath("$.data.page").value(1))
        .andExpect(jsonPath("$.data.size").value(20))
        .andExpect(jsonPath("$.data.has_next").value(false))
        .andExpect(jsonPath("$.data.counts.all").value(1))
        .andExpect(jsonPath("$.data.counts.on_sale").value(1))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void returnsProduct06SellerSaleOrdersContractWithMaskedBuyerAndNoRawPii() throws Exception {
    String sellerToken = jwtService.issue(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    SellerOrderSummaryResponse orderItem =
        new SellerOrderSummaryResponse(
            "901",
            "TEST-20261214-000901",
            "801",
            "아기 블록 기본 세트",
            1,
            24000L,
            3000L,
            27000L,
            "PAYMENT_PENDING",
            "READY",
            "HELD",
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:30:00.000000Z",
            null,
            null,
            "김*시");
    SellerSaleOrderListResponse response =
        new SellerSaleOrderListResponse(
            List.of(orderItem),
            1,
            20,
            false,
            sampleSaleSummary(),
            new OrderStatusCountsResponse(1L, 1L, 0L, 0L, 0L, 0L));

    when(sellerSaleQueryService.getSaleOrders(
            eq(20L),
            eq("801"),
            eq("TEST"),
            eq(null),
            eq(null),
            eq("PAYMENT_PENDING"),
            eq(1),
            eq(20)))
        .thenReturn(response);

    mockMvc
        .perform(
            get("/api/v1/seller/sales/801/orders")
                .param("q", "TEST")
                .param("status", "PAYMENT_PENDING")
                .param("page", "1")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items[0].id").value("901"))
        .andExpect(jsonPath("$.data.items[0].order_number").value("TEST-20261214-000901"))
        .andExpect(jsonPath("$.data.items[0].buyer_name_masked").value("김*시"))
        .andExpect(jsonPath("$.data.items[0].phone").doesNotExist())
        .andExpect(jsonPath("$.data.items[0].road_address").doesNotExist())
        .andExpect(jsonPath("$.data.sale.id").value("801"))
        .andExpect(jsonPath("$.data.counts.all").value(1))
        .andExpect(jsonPath("$.data.counts.payment_pending").value(1));
  }

  @Test
  void returnsProduct08SellerSaleQuestionsContractAnd404ForOtherSellersSale() throws Exception {
    String sellerToken = jwtService.issue(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    QuestionResponse question =
        new QuestionResponse(
            "1201",
            "801",
            new QuestionResponse.Author("7", "육아친구"),
            "보관함 크기가 궁금합니다",
            "블록을 모두 넣은 보관함 크기를 알려 주세요.",
            "ANSWERED",
            new QuestionResponse.Answer(
                "1251",
                "가로 30cm, 세로 20cm, 높이 15cm입니다.",
                "2026-12-14T01:00:00.000000Z",
                "2026-12-14T01:00:00.000000Z"),
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:00:00.000000Z",
            false,
            false);
    SellerSaleQuestionListResponse response =
        new SellerSaleQuestionListResponse(
            List.of(question), 1, 20, false, sampleSaleSummary(), new QuestionCounts(1L, 0L, 1L));

    when(sellerSaleQueryService.getSaleQuestions(
            eq(20L), eq("801"), eq(null), eq(null), eq(null), eq("ANSWERED"), eq(1), eq(20)))
        .thenReturn(response);

    mockMvc
        .perform(
            get("/api/v1/seller/sales/801/questions")
                .param("answer_status", "ANSWERED")
                .param("page", "1")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items[0].id").value("1201"))
        .andExpect(jsonPath("$.data.items[0].answer_status").value("ANSWERED"))
        .andExpect(jsonPath("$.data.items[0].can_edit").value(false))
        .andExpect(jsonPath("$.data.items[0].can_delete").value(false))
        .andExpect(jsonPath("$.data.sale.id").value("801"))
        .andExpect(jsonPath("$.data.counts.all").value(1))
        .andExpect(jsonPath("$.data.counts.answered").value(1));

    when(sellerSaleQueryService.getSaleQuestions(
            eq(20L), eq("999"), eq(null), eq(null), eq(null), eq(null), eq(null), eq(null)))
        .thenThrow(new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    mockMvc
        .perform(
            get("/api/v1/seller/sales/999/questions")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
  }

  @Test
  void returnsProduct07SellerOrderDetailAndEnforcesRoleAndOwnershipAndNoCancelCommand()
      throws Exception {
    mockMvc
        .perform(get("/api/v1/seller/sales/801/orders/901").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    String memberToken = jwtService.issue(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(
            get("/api/v1/seller/sales/801/orders/901")
                .cookie(new Cookie("wm_auth", memberToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    String adminToken = jwtService.issue(99L);
    when(memberRoleMapper.findCurrentRole(99L)).thenReturn(Optional.of("ADMIN"));
    mockMvc
        .perform(
            get("/api/v1/seller/sales/801/orders/901")
                .cookie(new Cookie("wm_auth", adminToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    String sellerToken = jwtService.issue(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    JsonNode snapshot =
        JsonMapper.builder()
            .build()
            .readTree(
                """
                {
                  "name": "아기 블록 기본 세트",
                  "model_name": "BLK-01",
                  "brand": "꼬물토이",
                  "attribute_values": {"material": "원목"},
                  "gallery": [],
                  "description_doc": {"type": "doc", "content": []},
                  "notice_fields": [],
                  "seller": {"id": "20", "display_name": "꼬물 장난감 상점"}
                }
                """);
    SellerOrderDetailResponse detail =
        new SellerOrderDetailResponse(
            "901",
            "TEST-20261214-000901",
            "801",
            "아기 블록 기본 세트",
            2,
            24000L,
            3000L,
            51000L,
            "CANCELLED",
            "CANCELLED",
            "RELEASED",
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:30:00.000000Z",
            "2026-12-14T01:05:00.000000Z",
            "2026-12-14T01:10:00.000000Z",
            snapshot,
            "결제 완료 후 2영업일 이내 출고됩니다.",
            new SellerMaskedRecipientView(
                "김*시", "010-****-5678", "서울특별시 강남구 역삼동", "서울특별시 강남구 테헤란로 ***", "***"),
            new OrderPaymentOperationResponse(
                "701",
                "CANCEL",
                "BUYER",
                "SUCCEEDED",
                null,
                "2026-12-14T01:10:00.000000Z",
                "2026-12-14T01:09:00.000000Z",
                "2026-12-14T01:10:00.000000Z"));

    when(sellerSaleQueryService.getSaleOrderDetail(eq(20L), eq("801"), eq("901")))
        .thenReturn(detail);

    mockMvc
        .perform(
            get("/api/v1/seller/sales/801/orders/901")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.order_number").value("TEST-20261214-000901"))
        .andExpect(jsonPath("$.data.sale_id").value("801"))
        .andExpect(jsonPath("$.data.product_name").value("아기 블록 기본 세트"))
        .andExpect(jsonPath("$.data.quantity").value(2))
        .andExpect(jsonPath("$.data.unit_price").value(24000))
        .andExpect(jsonPath("$.data.delivery_fee").value(3000))
        .andExpect(jsonPath("$.data.total_amount").value(51000))
        .andExpect(jsonPath("$.data.status").value("CANCELLED"))
        .andExpect(jsonPath("$.data.payment_status").value("CANCELLED"))
        .andExpect(jsonPath("$.data.allocation_state").value("RELEASED"))
        .andExpect(jsonPath("$.data.product_snapshot.name").value("아기 블록 기본 세트"))
        .andExpect(jsonPath("$.data.dispatch_notice").value("결제 완료 후 2영업일 이내 출고됩니다."))
        .andExpect(jsonPath("$.data.recipient_masked.name").value("김*시"))
        .andExpect(jsonPath("$.data.recipient_masked.phone").value("010-****-5678"))
        .andExpect(jsonPath("$.data.recipient_masked.region_path").value("서울특별시 강남구 역삼동"))
        .andExpect(
            jsonPath("$.data.recipient_masked.road_address_masked").value("서울특별시 강남구 테헤란로 ***"))
        .andExpect(jsonPath("$.data.recipient_masked.detail_address_masked").value("***"))
        .andExpect(jsonPath("$.data.latest_operation.kind").value("CANCEL"))
        .andExpect(jsonPath("$.data.latest_operation.status").value("SUCCEEDED"))
        .andExpect(content().string(not(containsString("postal_code"))))
        .andExpect(content().string(not(containsString("delivery_request"))))
        .andExpect(content().string(not(containsString("can_cancel"))))
        .andExpect(jsonPath("$.meta.server_time", matchesPattern(UTC_MICROS_REGEX)));

    when(sellerSaleQueryService.getSaleOrderDetail(eq(20L), eq("802"), eq("901")))
        .thenThrow(new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    mockMvc
        .perform(
            get("/api/v1/seller/sales/802/orders/901")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    mockMvc
        .perform(
            post("/api/v1/seller/sales/801/orders/901/cancel")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound());
  }

  private static PublicSellerProfileView sampleSeller() {
    return new PublicSellerProfileView(
        "20",
        "꼬물 장난감 상점",
        "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
        "0212345678",
        "https://example.com/store/20");
  }

  private static FileSummaryResponse sampleImage() {
    return new FileSummaryResponse(
        "501",
        "PRODUCT_GALLERY",
        "image/jpeg",
        184320L,
        "/api/v1/files/501/content",
        "2026-12-14T01:00:00.000000Z");
  }

  private static SaleSummaryResponse sampleSaleSummary() {
    return new SaleSummaryResponse(
        "801",
        "601",
        "아기 블록 기본 세트",
        "11",
        sampleSeller(),
        sampleImage(),
        24000L,
        3000L,
        "2026-12-14T00:00:00.000000Z",
        "2026-12-14T09:00:00.000000Z",
        "ON_SALE",
        28);
  }
}
