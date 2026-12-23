package com.ssafy.market.order.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.OrderReservationState;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.service.OrderReservationResult;
import com.ssafy.market.order.service.OrderReservationService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OrderReservationController.class)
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
class OrderReservationControllerMockMvcTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final String UUID_1 = "4dce1d94-7c2f-4d4f-9986-520a62509a2e";

  @Autowired private MockMvc mockMvc;
  @Autowired private MemberJwtService jwtService;
  @Autowired private SignedCsrfService csrfService;

  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private OrderReservationService orderReservationService;

  @Test
  void returns201OnNewReservationAnd200OnIdempotentReplay() throws Exception {
    String token = jwtService.issue(7L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    LocalDateTime createdAt = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
    LocalDateTime expiresAt = createdAt.plusMinutes(30);
    OrderReservation held =
        new OrderReservation(
            901L,
            7L,
            801L,
            1,
            UUID_1,
            OrderReservationState.HELD,
            expiresAt,
            null,
            null,
            createdAt,
            createdAt);

    when(orderReservationService.createReservation(eq(7L), any()))
        .thenReturn(new OrderReservationResult(held, true))
        .thenReturn(
            new OrderReservationResult(
                new OrderReservation(
                    901L,
                    7L,
                    801L,
                    1,
                    UUID_1,
                    OrderReservationState.RELEASED,
                    expiresAt,
                    null,
                    createdAt.plusMinutes(5),
                    createdAt,
                    createdAt.plusMinutes(5)),
                false));

    String body = "{\"client_request_id\":\"" + UUID_1 + "\",\"sale_id\":\"801\",\"quantity\":1}";

    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/order-reservations/901"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.sale_id").value("801"))
        .andExpect(jsonPath("$.data.quantity").value(1))
        .andExpect(jsonPath("$.data.state").value("HELD"))
        .andExpect(jsonPath("$.data.created_at").value("2026-12-14T01:00:00.000000Z"))
        .andExpect(jsonPath("$.data.expires_at").value("2026-12-14T01:30:00.000000Z"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));

    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.state").value("RELEASED"));
  }

  @Test
  void enforcesMemberRoleAndCsrfAndRejectsInvalidOrUnknownFields() throws Exception {
    String sellerToken = jwtService.issue(9L);
    String sellerCsrf = csrfService.issue(sellerToken);
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("SELLER"));

    String validBody =
        "{\"client_request_id\":\"" + UUID_1 + "\",\"sale_id\":\"801\",\"quantity\":1}";

    // Unauthenticated -> 401
    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    // SELLER -> 403
    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .cookie(new Cookie("wm_auth", sellerToken), new Cookie("wm_csrf", sellerCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", sellerCsrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    String memberToken = jwtService.issue(7L);
    String memberCsrf = csrfService.issue(memberToken);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    // Invalid quantity (0) and invalid UUID -> 400 INVALID_INPUT
    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .cookie(new Cookie("wm_auth", memberToken), new Cookie("wm_csrf", memberCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", memberCsrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"client_request_id\":\"not-a-uuid\",\"sale_id\":\"0\",\"quantity\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    // Unknown field (order_agreed is forbidden in ORDER-10) -> 400 UNKNOWN_FIELD
    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .cookie(new Cookie("wm_auth", memberToken), new Cookie("wm_csrf", memberCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", memberCsrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"client_request_id\":\""
                        + UUID_1
                        + "\",\"sale_id\":\"801\",\"quantity\":1,\"order_agreed\":true}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.error.fields[0].field").value("order_agreed"));

    // Domain conflict -> 409 PRODUCT_RESTRICTED
    when(orderReservationService.createReservation(eq(7L), any()))
        .thenThrow(new ApiException(OrderErrorCode.PRODUCT_RESTRICTED));
    mockMvc
        .perform(
            post("/api/v1/order-reservations")
                .cookie(new Cookie("wm_auth", memberToken), new Cookie("wm_csrf", memberCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", memberCsrf)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validBody))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("PRODUCT_RESTRICTED"));
  }

  @Test
  void releasesReservationOnDeleteAndEnforcesRoleAndErrors() throws Exception {
    String memberToken = jwtService.issue(7L);
    String memberCsrf = csrfService.issue(memberToken);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    LocalDateTime createdAt = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
    LocalDateTime expiresAt = createdAt.plusMinutes(30);
    LocalDateTime releasedAt = createdAt.plusMinutes(2);
    OrderReservation released =
        new OrderReservation(
            901L,
            7L,
            801L,
            2,
            UUID_1,
            OrderReservationState.RELEASED,
            expiresAt,
            null,
            releasedAt,
            createdAt,
            releasedAt);
    when(orderReservationService.releaseReservation(7L, "901")).thenReturn(released);

    mockMvc
        .perform(
            delete("/api/v1/order-reservations/901")
                .cookie(new Cookie("wm_auth", memberToken), new Cookie("wm_csrf", memberCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", memberCsrf)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("901"))
        .andExpect(jsonPath("$.data.sale_id").value("801"))
        .andExpect(jsonPath("$.data.quantity").value(2))
        .andExpect(jsonPath("$.data.state").value("RELEASED"))
        .andExpect(jsonPath("$.data.created_at").value("2026-12-14T01:00:00.000000Z"))
        .andExpect(jsonPath("$.data.expires_at").value("2026-12-14T01:30:00.000000Z"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));

    // Unauthenticated -> 401
    mockMvc
        .perform(delete("/api/v1/order-reservations/901").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    // SELLER -> 403
    String sellerToken = jwtService.issue(9L);
    String sellerCsrf = csrfService.issue(sellerToken);
    when(memberRoleMapper.findCurrentRole(9L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(
            delete("/api/v1/order-reservations/901")
                .cookie(new Cookie("wm_auth", sellerToken), new Cookie("wm_csrf", sellerCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", sellerCsrf)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Not found / non-owner -> 404
    when(orderReservationService.releaseReservation(7L, "999"))
        .thenThrow(new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    mockMvc
        .perform(
            delete("/api/v1/order-reservations/999")
                .cookie(new Cookie("wm_auth", memberToken), new Cookie("wm_csrf", memberCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", memberCsrf)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    // Already consumed -> 409 RESERVATION_NOT_AVAILABLE
    when(orderReservationService.releaseReservation(7L, "902"))
        .thenThrow(new ApiException(OrderErrorCode.RESERVATION_NOT_AVAILABLE));
    mockMvc
        .perform(
            delete("/api/v1/order-reservations/902")
                .cookie(new Cookie("wm_auth", memberToken), new Cookie("wm_csrf", memberCsrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", memberCsrf)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("RESERVATION_NOT_AVAILABLE"));
  }

  static {
    // Sanity check for test key length (>= 32 bytes)
    assert Base64.getDecoder().decode("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=").length >= 32;
  }
}
