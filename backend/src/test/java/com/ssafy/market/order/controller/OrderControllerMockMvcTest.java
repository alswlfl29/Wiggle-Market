package com.ssafy.market.order.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.BuyerOrderAddressView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.order.dto.response.OrderDetailResponse;
import com.ssafy.market.order.dto.response.OrderListResponse;
import com.ssafy.market.order.dto.response.OrderPaymentOperationResponse;
import com.ssafy.market.order.dto.response.OrderResultResponse;
import com.ssafy.market.order.dto.response.OrderStatusCountsResponse;
import com.ssafy.market.order.dto.response.OrderSummaryResponse;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.service.OrderResult;
import com.ssafy.market.order.service.OrderService;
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
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = {OrderController.class, MeOrderController.class})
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
class OrderControllerMockMvcTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final String ORDER_UUID = "9a6800ca-a971-4a47-9b8d-d79d62c012c0";

  @Autowired private MockMvc mockMvc;
  @Autowired private MemberJwtService jwtService;
  @Autowired private SignedCsrfService csrfService;

  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private OrderService orderService;

  @Test
  void returns201OnNewOrderAnd200OnIdempotentReplay() throws Exception {
    String token = jwtService.issue(7L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    OrderResultResponse sample = sampleOrderResult("PAYMENT_PENDING", "READY", "HELD", "READY");
    when(orderService.createOrder(eq(7L), any()))
        .thenReturn(new OrderResult(sample, true))
        .thenReturn(new OrderResult(sample, false));

    String validBody = validCreateOrderJson(ORDER_UUID, true);

    mockMvc
        .perform(
            post("/api/v1/orders")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/orders/901"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.order.id").value("901"))
        .andExpect(jsonPath("$.data.order.order_number").value("TEST-20261214-000901"))
        .andExpect(jsonPath("$.data.order.total_amount").value(27000))
        .andExpect(jsonPath("$.data.order.address.recipient_name").value("김예시"))
        .andExpect(jsonPath("$.data.result").value("READY"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));

    mockMvc
        .perform(
            post("/api/v1/orders")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.order.id").value("901"))
        .andExpect(jsonPath("$.data.result").value("READY"));
  }

  @Test
  void rejectsTamperedAmountFieldUncheckedAgreementAndMapsDomainErrors() throws Exception {
    String token = jwtService.issue(7L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    // Tampered client total_amount field -> 400 UNKNOWN_FIELD
    String tamperedBody =
        """
        {
          "client_request_id": "9a6800ca-a971-4a47-9b8d-d79d62c012c0",
          "reservation_id": "901",
          "sale_id": "801",
          "quantity": 1,
          "total_amount": 100,
          "address": {
            "recipient_name": "김예시",
            "phone": "01012345678",
            "postal_code": "06236",
            "road_address": "서울특별시 강남구 테헤란로 100"
          },
          "order_agreed": true
        }
        """;
    mockMvc
        .perform(
            post("/api/v1/orders")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(tamperedBody))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.error.fields[0].field").value("total_amount"));

    // order_agreed = false -> 400 INVALID_INPUT
    mockMvc
        .perform(
            post("/api/v1/orders")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validCreateOrderJson(ORDER_UUID, false)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    // Domain 422 PAYMENT_AMOUNT_MISMATCH
    when(orderService.createOrder(eq(7L), any()))
        .thenThrow(new ApiException(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH));
    mockMvc
        .perform(
            post("/api/v1/orders")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validCreateOrderJson(ORDER_UUID, true)))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.error.code").value("PAYMENT_AMOUNT_MISMATCH"));
  }

  @Test
  void getsOrderByClientRequestIdAndEnforcesMemberRoleAnd404() throws Exception {
    String token = jwtService.issue(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    when(orderService.getOrderByClientRequestId(7L, ORDER_UUID))
        .thenReturn(sampleOrderResult("PAID", "SUCCEEDED", "SOLD", "CONFIRMED"));

    mockMvc
        .perform(
            get("/api/v1/orders/by-request/" + ORDER_UUID)
                .cookie(new Cookie("wm_auth", token))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.order.id").value("901"))
        .andExpect(jsonPath("$.data.result").value("CONFIRMED"));

    // Other member or missing -> 404 ORDER_REQUEST_NOT_FOUND
    String otherToken = jwtService.issue(8L);
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    when(orderService.getOrderByClientRequestId(8L, ORDER_UUID))
        .thenThrow(new ApiException(CommonErrorCode.ORDER_REQUEST_NOT_FOUND));

    mockMvc
        .perform(
            get("/api/v1/orders/by-request/" + ORDER_UUID)
                .cookie(new Cookie("wm_auth", otherToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("ORDER_REQUEST_NOT_FOUND"));

    // Invalid UUID path variable -> 400 INVALID_INPUT
    when(orderService.getOrderByClientRequestId(7L, "not-a-uuid"))
        .thenThrow(
            new ApiException(
                CommonErrorCode.INVALID_INPUT,
                CommonErrorCode.INVALID_INPUT.defaultMessage(),
                java.util.List.of(
                    new com.ssafy.market.common.error.FieldErrorItem(
                        "client_request_id", "INVALID_FORMAT", "올바른 UUID 형식이어야 합니다."))));
    mockMvc
        .perform(
            get("/api/v1/orders/by-request/not-a-uuid")
                .cookie(new Cookie("wm_auth", token))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("client_request_id"));

    // SELLER -> 403 FORBIDDEN
    String sellerToken = jwtService.issue(9L);
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(
            get("/api/v1/orders/by-request/" + ORDER_UUID)
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void listsMyOrdersWithCountsAndRejectsUnauthenticatedSellerAdminAndInvalidQuery()
      throws Exception {
    String token = jwtService.issue(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    OrderSummaryResponse item =
        new OrderSummaryResponse(
            "901",
            "TEST-20261214-000901",
            "801",
            "아기 블록 기본 세트",
            1,
            24_000L,
            3_000L,
            27_000L,
            "PAYMENT_PENDING",
            "TOSS_TEST",
            "READY",
            "HELD",
            null,
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:00:00.000000Z",
            "2026-12-14T01:30:00.000000Z",
            null,
            null);
    OrderListResponse listResponse =
        new OrderListResponse(
            List.of(item), 1, 20, false, new OrderStatusCountsResponse(3, 1, 1, 0, 1, 0));

    when(orderService.getMyOrders(
            7L, "PAYMENT_PENDING", "2026-12-14T00:00:00Z", "2026-12-15T00:00:00Z", 1, 20))
        .thenReturn(listResponse);

    mockMvc
        .perform(
            get("/api/v1/me/orders")
                .param("status", "PAYMENT_PENDING")
                .param("from", "2026-12-14T00:00:00Z")
                .param("to", "2026-12-15T00:00:00Z")
                .param("page", "1")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", token))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items[0].id").value("901"))
        .andExpect(jsonPath("$.data.items[0].product_name").value("아기 블록 기본 세트"))
        .andExpect(jsonPath("$.data.items[0].payment_provider").value("TOSS_TEST"))
        .andExpect(jsonPath("$.data.page").value(1))
        .andExpect(jsonPath("$.data.size").value(20))
        .andExpect(jsonPath("$.data.has_next").value(false))
        .andExpect(jsonPath("$.data.counts.all").value(3))
        .andExpect(jsonPath("$.data.counts.payment_pending").value(1))
        .andExpect(jsonPath("$.data.counts.paid").value(1))
        .andExpect(jsonPath("$.data.counts.expired").value(1))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));

    // Unauthenticated -> 401
    mockMvc
        .perform(get("/api/v1/me/orders").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    // SELLER -> 403
    String sellerToken = jwtService.issue(9L);
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(
            get("/api/v1/me/orders")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // ADMIN -> 403
    String adminToken = jwtService.issue(10L);
    when(memberRoleMapper.findCurrentRole(10L)).thenReturn(Optional.of("ADMIN"));
    mockMvc
        .perform(
            get("/api/v1/me/orders")
                .cookie(new Cookie("wm_auth", adminToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Invalid query -> 400 INVALID_INPUT
    when(orderService.getMyOrders(7L, "BAD", null, null, null, null))
        .thenThrow(
            new ApiException(
                CommonErrorCode.INVALID_INPUT,
                CommonErrorCode.INVALID_INPUT.defaultMessage(),
                List.of(
                    new com.ssafy.market.common.error.FieldErrorItem(
                        "status", "INVALID_VALUE", "유효하지 않은 주문 상태입니다."))));
    mockMvc
        .perform(
            get("/api/v1/me/orders")
                .param("status", "BAD")
                .cookie(new Cookie("wm_auth", token))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("status"));
  }

  @Test
  void getsMyOrderDetailWithActionsAndHidesForeignOrderAndEnforcesRole() throws Exception {
    String token = jwtService.issue(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    OrderDetailResponse detail =
        sampleOrderDetail(
            "PAYMENT_PENDING",
            "TOSS_TEST",
            "READY",
            "HELD",
            true,
            false,
            false,
            "PAY",
            new OrderPaymentOperationResponse(
                "1601",
                "APPROVE",
                "BUYER",
                "FAILED",
                "CARD_DECLINED",
                "2026-12-14T01:02:00.000000Z",
                "2026-12-14T01:01:00.000000Z",
                "2026-12-14T01:02:00.000000Z"));
    when(orderService.getMyOrderDetail(7L, "901")).thenReturn(detail);

    mockMvc
        .perform(
            get("/api/v1/orders/901")
                .cookie(new Cookie("wm_auth", token))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.product_snapshot.name").value("아기 블록 기본 세트"))
        .andExpect(jsonPath("$.data.dispatch_notice").value("결제 완료 후 2영업일 이내 출고합니다."))
        .andExpect(jsonPath("$.data.address.recipient_name").value("김예시"))
        .andExpect(jsonPath("$.data.address.phone").value("01012345678"))
        .andExpect(jsonPath("$.data.can_pay").value(true))
        .andExpect(jsonPath("$.data.can_cancel").value(false))
        .andExpect(jsonPath("$.data.requires_result_check").value(false))
        .andExpect(jsonPath("$.data.next_action").value("PAY"))
        .andExpect(jsonPath("$.data.latest_operation.error_code").value("CARD_DECLINED"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    // Foreign or missing order -> 404 RESOURCE_NOT_FOUND without leaking address/existence
    String otherToken = jwtService.issue(8L);
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    when(orderService.getMyOrderDetail(8L, "901"))
        .thenThrow(new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    mockMvc
        .perform(
            get("/api/v1/orders/901")
                .cookie(new Cookie("wm_auth", otherToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"))
        .andExpect(jsonPath("$.data").doesNotExist());

    // SELLER -> 403 FORBIDDEN
    String sellerToken = jwtService.issue(9L);
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(
            get("/api/v1/orders/901")
                .cookie(new Cookie("wm_auth", sellerToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // ADMIN -> 403 FORBIDDEN
    String adminToken = jwtService.issue(10L);
    when(memberRoleMapper.findCurrentRole(10L)).thenReturn(Optional.of("ADMIN"));
    mockMvc
        .perform(
            get("/api/v1/orders/901")
                .cookie(new Cookie("wm_auth", adminToken))
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  private static OrderResultResponse sampleOrderResult(
      String status, String paymentStatus, String allocationState, String result) {
    boolean paid = "PAID".equals(status);
    OrderDetailResponse detail =
        sampleOrderDetail(
            status,
            paid ? "NO_CHARGE" : "TOSS_TEST",
            paymentStatus,
            allocationState,
            !paid,
            paid,
            false,
            paid ? "VIEW_ORDER" : "PAY",
            null);
    return new OrderResultResponse(detail, result, null);
  }

  private static OrderDetailResponse sampleOrderDetail(
      String status,
      String paymentProvider,
      String paymentStatus,
      String allocationState,
      boolean canPay,
      boolean canCancel,
      boolean requiresResultCheck,
      String nextAction,
      OrderPaymentOperationResponse latestOperation) {
    return new OrderDetailResponse(
        "901",
        "TEST-20261214-000901",
        "801",
        "아기 블록 기본 세트",
        1,
        24_000L,
        3_000L,
        27_000L,
        status,
        paymentProvider,
        paymentStatus,
        allocationState,
        null,
        "2026-12-14T01:00:00.000000Z",
        "2026-12-14T01:00:00.000000Z",
        "2026-12-14T01:30:00.000000Z",
        "PAID".equals(status) ? "2026-12-14T01:00:00.000000Z" : null,
        null,
        JsonMapper.builder().build().createObjectNode().put("name", "아기 블록 기본 세트"),
        "결제 완료 후 2영업일 이내 출고합니다.",
        new BuyerOrderAddressView(
            "김예시", "01012345678", "06236", "서울특별시 강남구 테헤란로 100", "101동 1001호", "문 앞에 놓아 주세요."),
        latestOperation,
        canPay,
        canCancel,
        requiresResultCheck,
        nextAction,
        List.of());
  }

  private static String validCreateOrderJson(String clientRequestId, boolean orderAgreed) {
    return """
    {
      "client_request_id": "%s",
      "reservation_id": "901",
      "sale_id": "801",
      "quantity": 1,
      "address": {
        "recipient_name": "김예시",
        "phone": "01012345678",
        "postal_code": "06236",
        "road_address": "서울특별시 강남구 테헤란로 100",
        "detail_address": "101동 1001호",
        "delivery_request": "문 앞에 놓아 주세요."
      },
      "order_agreed": %s
    }
    """
        .formatted(clientRequestId, orderAgreed);
  }
}
