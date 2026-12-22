package com.ssafy.market.order.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class HttpTossPaymentClientTest {

  private static final String BASE_URL = "https://api.tosspayments.com";
  private static final String SECRET_KEY = "test_sk_dummy_key";
  private static final String PAYMENT_KEY = "tpay_secret_key_901";
  private static final String ORDER_NUMBER = "TEST-20261214-000901";
  private static final String IDEMPOTENCY_KEY = "approve-901-req-1";

  private MockRestServiceServer mockServer;
  private HttpTossPaymentClient client;
  private JsonMapper jsonMapper;

  @BeforeEach
  void setUp() {
    jsonMapper = JsonMapper.builder().build();
    RestClient.Builder builder = RestClient.builder();
    mockServer = MockRestServiceServer.bindTo(builder).build();
    TossPaymentProperties properties = new TossPaymentProperties(SECRET_KEY, BASE_URL, 3000, 5000);
    client = new HttpTossPaymentClient(properties, builder.build(), jsonMapper);
  }

  @Test
  void confirmsPaymentSuccessfullyWhenDoneAndFieldsMatch() {
    String expectedAuth =
        "Basic "
            + Base64.getEncoder()
                .encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/confirm"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header(HttpHeaders.AUTHORIZATION, expectedAuth))
        .andExpect(header("Idempotency-Key", IDEMPOTENCY_KEY))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.paymentKey").value(PAYMENT_KEY))
        .andExpect(jsonPath("$.orderId").value(ORDER_NUMBER))
        .andExpect(jsonPath("$.amount").value(27000))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "TEST-20261214-000901",
                  "status": "DONE",
                  "totalAmount": 27000,
                  "approvedAt": "2026-12-14T10:15:30+09:00"
                }
                """,
                MediaType.APPLICATION_JSON));

    TossConfirmResult result =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    mockServer.verify();
    assertThat(result.outcome()).isEqualTo(TossConfirmOutcome.APPROVED);
    assertThat(result.approvedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 1, 15, 30));
    assertThat(result.providerErrorCode()).isNull();
  }

  @Test
  void treatsUnverified2xxResponseAsUnknownInsteadOfApprovedOrFailed() {
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/confirm"))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "TEST-20261214-000901",
                  "status": "IN_PROGRESS",
                  "totalAmount": 27000
                }
                """,
                MediaType.APPLICATION_JSON));

    TossConfirmResult result =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(result.outcome()).isEqualTo(TossConfirmOutcome.UNKNOWN);
    assertThat(result.providerErrorCode()).isEqualTo("UNVERIFIED_APPROVAL_RESPONSE");
  }

  @Test
  void classifiesClear4xxDeclineAsRejected() {
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/confirm"))
        .andRespond(
            withBadRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    """
                    {
                      "code": "REJECT_CARD_COMPANY",
                      "message": "카드사에서 승인이 거절되었습니다."
                    }
                    """));

    TossConfirmResult result =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(result.outcome()).isEqualTo(TossConfirmOutcome.REJECTED);
    assertThat(result.providerErrorCode()).isEqualTo("REJECT_CARD_COMPANY");
  }

  @Test
  void keepsAlreadyProcessedAndUncertainErrorsAsUnknown() {
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/confirm"))
        .andRespond(
            withBadRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    """
                    {
                      "code": "ALREADY_PROCESSED_PAYMENT",
                      "message": "이미 처리된 결제 입니다."
                    }
                    """));

    TossConfirmResult alreadyProcessed =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(alreadyProcessed.outcome()).isEqualTo(TossConfirmOutcome.UNKNOWN);
    assertThat(alreadyProcessed.providerErrorCode()).isEqualTo("ALREADY_PROCESSED_PAYMENT");

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/confirm"))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

    TossConfirmResult rateLimited =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(rateLimited.outcome()).isEqualTo(TossConfirmOutcome.UNKNOWN);
    assertThat(rateLimited.providerErrorCode()).isEqualTo("HTTP_429");

    mockServer.reset();
    mockServer.expect(requestTo(BASE_URL + "/v1/payments/confirm")).andRespond(withServerError());

    TossConfirmResult serverError =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(serverError.outcome()).isEqualTo(TossConfirmOutcome.UNKNOWN);
    assertThat(serverError.providerErrorCode()).isEqualTo("HTTP_500");

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/confirm"))
        .andRespond(request -> {
          throw new IOException("Read timed out");
        });

    TossConfirmResult networkError =
        client.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(networkError.outcome()).isEqualTo(TossConfirmOutcome.UNKNOWN);
    assertThat(networkError.providerErrorCode()).isEqualTo("NETWORK_ERROR");
  }

  @Test
  void returnsUnknownWhenSecretKeyIsNotConfiguredAndMasksToString() {
    TossPaymentProperties unconfigured = new TossPaymentProperties("", BASE_URL, 3000, 5000);
    HttpTossPaymentClient unconfiguredClient =
        new HttpTossPaymentClient(unconfigured, RestClient.builder().build(), jsonMapper);

    TossConfirmResult result =
        unconfiguredClient.confirmPayment(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY));

    assertThat(result.outcome()).isEqualTo(TossConfirmOutcome.UNKNOWN);
    assertThat(result.providerErrorCode()).isEqualTo("TOSS_NOT_CONFIGURED");
    assertThat(unconfigured.toString()).doesNotContain(SECRET_KEY);
    assertThat(
            new TossConfirmCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L, IDEMPOTENCY_KEY).toString())
        .doesNotContain(PAYMENT_KEY);
  }

  @Test
  void lookupPaymentReturnsApprovedCancelledAndNotApprovedAcrossTerminalResponses() {
    String expectedAuth =
        "Basic "
            + Base64.getEncoder()
                .encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));

    // DONE via GET /v1/payments/{paymentKey}
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header(HttpHeaders.AUTHORIZATION, expectedAuth))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "TEST-20261214-000901",
                  "status": "DONE",
                  "totalAmount": 27000,
                  "approvedAt": "2026-12-14T10:15:30+09:00"
                }
                """,
                MediaType.APPLICATION_JSON));

    TossPaymentLookupResult approved =
        client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    mockServer.verify();
    assertThat(approved.outcome()).isEqualTo(TossPaymentLookupOutcome.APPROVED);
    assertThat(approved.paymentKey()).isEqualTo(PAYMENT_KEY);
    assertThat(approved.approvedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 1, 15, 30));

    // CANCELED via GET /v1/payments/orders/{orderId} (uses last canceledAt from cancels array)
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/orders/" + ORDER_NUMBER))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header(HttpHeaders.AUTHORIZATION, expectedAuth))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "TEST-20261214-000901",
                  "status": "CANCELED",
                  "totalAmount": 27000,
                  "balanceAmount": 0,
                  "approvedAt": "2026-12-14T10:15:30+09:00",
                  "cancels": [
                    {"canceledAt": "2026-12-14T10:16:00+09:00"},
                    {"canceledAt": "2026-12-14T10:20:45+09:00"}
                  ]
                }
                """,
                MediaType.APPLICATION_JSON));

    TossPaymentLookupResult cancelled =
        client.lookupPayment(new TossPaymentLookupCommand(null, ORDER_NUMBER, 27_000L));
    mockServer.verify();
    assertThat(cancelled.outcome()).isEqualTo(TossPaymentLookupOutcome.CANCELLED);
    assertThat(cancelled.paymentKey()).isEqualTo(PAYMENT_KEY);
    assertThat(cancelled.cancelledAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 1, 20, 45));

    // ABORTED and EXPIRED -> NOT_APPROVED
    for (String terminalFailStatus : new String[] {"ABORTED", "EXPIRED"}) {
      mockServer.reset();
      mockServer
          .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
          .andRespond(
              withSuccess(
                  """
                  {
                    "paymentKey": "tpay_secret_key_901",
                    "orderId": "TEST-20261214-000901",
                    "status": "%s",
                    "totalAmount": 27000
                  }
                  """
                      .formatted(terminalFailStatus),
                  MediaType.APPLICATION_JSON));

      TossPaymentLookupResult notApproved =
          client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
      assertThat(notApproved.outcome()).isEqualTo(TossPaymentLookupOutcome.NOT_APPROVED);
      assertThat(notApproved.providerErrorCode()).isEqualTo(terminalFailStatus);
    }

    // 404 + NOT_FOUND_PAYMENT -> NOT_APPROVED("NOT_FOUND_PAYMENT")
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/orders/" + ORDER_NUMBER))
        .andRespond(
            withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    """
                    {
                      "code": "NOT_FOUND_PAYMENT",
                      "message": "존재하지 않는 결제 입니다."
                    }
                    """));

    TossPaymentLookupResult notFound =
        client.lookupPayment(new TossPaymentLookupCommand(null, ORDER_NUMBER, 27_000L));
    assertThat(notFound.outcome()).isEqualTo(TossPaymentLookupOutcome.NOT_APPROVED);
    assertThat(notFound.providerErrorCode()).isEqualTo("NOT_FOUND_PAYMENT");
  }

  @Test
  void lookupPaymentReturnsUnknownForNonTerminalUncertainMismatchAndUnconfiguredCases() {
    for (String nonTerminalStatus : new String[] {"IN_PROGRESS", "READY"}) {
      mockServer.reset();
      mockServer
          .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
          .andRespond(
              withSuccess(
                  """
                  {
                    "paymentKey": "tpay_secret_key_901",
                    "orderId": "TEST-20261214-000901",
                    "status": "%s",
                    "totalAmount": 27000
                  }
                  """
                      .formatted(nonTerminalStatus),
                  MediaType.APPLICATION_JSON));

      TossPaymentLookupResult result =
          client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
      assertThat(result.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
      assertThat(result.providerErrorCode()).isEqualTo(nonTerminalStatus);
    }

    // 404 with other code or empty body -> UNKNOWN
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(
            withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":\"OTHER_NOT_FOUND\"}"));
    TossPaymentLookupResult other404 =
        client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    assertThat(other404.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
    assertThat(other404.providerErrorCode()).isEqualTo("OTHER_NOT_FOUND");

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(withStatus(HttpStatus.NOT_FOUND));
    TossPaymentLookupResult empty404 =
        client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    assertThat(empty404.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
    assertThat(empty404.providerErrorCode()).isEqualTo("HTTP_404");

    // 429, 500, ResourceAccessException -> UNKNOWN
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
    assertThat(
            client
                .lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L))
                .outcome())
        .isEqualTo(TossPaymentLookupOutcome.UNKNOWN);

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(withServerError());
    assertThat(
            client
                .lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L))
                .outcome())
        .isEqualTo(TossPaymentLookupOutcome.UNKNOWN);

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(request -> {
          throw new IOException("Read timed out");
        });
    TossPaymentLookupResult networkError =
        client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    assertThat(networkError.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
    assertThat(networkError.providerErrorCode()).isEqualTo("NETWORK_ERROR");

    // orderId mismatch -> UNKNOWN
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "OTHER-ORDER",
                  "status": "DONE",
                  "totalAmount": 27000
                }
                """,
                MediaType.APPLICATION_JSON));
    TossPaymentLookupResult orderMismatch =
        client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    assertThat(orderMismatch.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
    assertThat(orderMismatch.providerErrorCode()).isEqualTo("UNVERIFIED_LOOKUP_RESPONSE");

    // totalAmount mismatch -> UNKNOWN
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "TEST-20261214-000901",
                  "status": "DONE",
                  "totalAmount": 100
                }
                """,
                MediaType.APPLICATION_JSON));
    TossPaymentLookupResult amountMismatch =
        client.lookupPayment(new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    assertThat(amountMismatch.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
    assertThat(amountMismatch.providerErrorCode()).isEqualTo("UNVERIFIED_LOOKUP_RESPONSE");

    // unconfigured -> UNKNOWN
    TossPaymentProperties unconfigured = new TossPaymentProperties("", BASE_URL, 3000, 5000);
    HttpTossPaymentClient unconfiguredClient =
        new HttpTossPaymentClient(unconfigured, RestClient.builder().build(), jsonMapper);
    TossPaymentLookupResult unconfiguredResult =
        unconfiguredClient.lookupPayment(
            new TossPaymentLookupCommand(PAYMENT_KEY, ORDER_NUMBER, 27_000L));
    assertThat(unconfiguredResult.outcome()).isEqualTo(TossPaymentLookupOutcome.UNKNOWN);
    assertThat(unconfiguredResult.providerErrorCode()).isEqualTo("TOSS_NOT_CONFIGURED");
  }

  @Test
  void cancelPaymentClassifiesCancelledRejectedAndUnknownResponses() {
    String cancelIdempotencyKey = "cancel-901-req-1";
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY + "/cancel"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Idempotency-Key", cancelIdempotencyKey))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.cancelReason").value("구매자 전체 취소"))
        .andExpect(jsonPath("$.cancelAmount").value(27000))
        .andRespond(
            withSuccess(
                """
                {
                  "paymentKey": "tpay_secret_key_901",
                  "orderId": "TEST-20261214-000901",
                  "status": "CANCELED",
                  "totalAmount": 27000,
                  "balanceAmount": 0,
                  "cancels": [
                    {"canceledAt": "2026-12-14T10:25:00+09:00"}
                  ]
                }
                """,
                MediaType.APPLICATION_JSON));

    TossCancelResult cancelled =
        client.cancelPayment(
            new TossCancelCommand(
                PAYMENT_KEY, ORDER_NUMBER, 27_000L, "구매자 전체 취소", cancelIdempotencyKey));
    mockServer.verify();
    assertThat(cancelled.outcome()).isEqualTo(TossCancelOutcome.CANCELLED);
    assertThat(cancelled.cancelledAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 14, 1, 25, 0));

    // Clear 4xx decline -> REJECTED
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY + "/cancel"))
        .andRespond(
            withBadRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    """
                    {
                      "code": "NOT_CANCELABLE_AMOUNT",
                      "message": "취소 할 수 없는 금액 입니다."
                    }
                    """));
    TossCancelResult rejected =
        client.cancelPayment(
            new TossCancelCommand(
                PAYMENT_KEY, ORDER_NUMBER, 27_000L, "구매자 전체 취소", cancelIdempotencyKey));
    assertThat(rejected.outcome()).isEqualTo(TossCancelOutcome.REJECTED);
    assertThat(rejected.providerErrorCode()).isEqualTo("NOT_CANCELABLE_AMOUNT");

    // ALREADY_CANCELED_PAYMENT -> UNKNOWN
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY + "/cancel"))
        .andRespond(
            withBadRequest()
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    """
                    {
                      "code": "ALREADY_CANCELED_PAYMENT",
                      "message": "이미 취소된 결제 입니다."
                    }
                    """));
    TossCancelResult alreadyCancelled =
        client.cancelPayment(
            new TossCancelCommand(
                PAYMENT_KEY, ORDER_NUMBER, 27_000L, "구매자 전체 취소", cancelIdempotencyKey));
    assertThat(alreadyCancelled.outcome()).isEqualTo(TossCancelOutcome.UNKNOWN);
    assertThat(alreadyCancelled.providerErrorCode()).isEqualTo("ALREADY_CANCELED_PAYMENT");

    // 429, 500, ResourceAccessException -> UNKNOWN
    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY + "/cancel"))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
    assertThat(
            client
                .cancelPayment(
                    new TossCancelCommand(
                        PAYMENT_KEY, ORDER_NUMBER, 27_000L, "구매자 전체 취소", cancelIdempotencyKey))
                .outcome())
        .isEqualTo(TossCancelOutcome.UNKNOWN);

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY + "/cancel"))
        .andRespond(withServerError());
    assertThat(
            client
                .cancelPayment(
                    new TossCancelCommand(
                        PAYMENT_KEY, ORDER_NUMBER, 27_000L, "구매자 전체 취소", cancelIdempotencyKey))
                .outcome())
        .isEqualTo(TossCancelOutcome.UNKNOWN);

    mockServer.reset();
    mockServer
        .expect(requestTo(BASE_URL + "/v1/payments/" + PAYMENT_KEY + "/cancel"))
        .andRespond(request -> {
          throw new IOException("Read timed out");
        });
    TossCancelResult networkError =
        client.cancelPayment(
            new TossCancelCommand(
                PAYMENT_KEY, ORDER_NUMBER, 27_000L, "구매자 전체 취소", cancelIdempotencyKey));
    assertThat(networkError.outcome()).isEqualTo(TossCancelOutcome.UNKNOWN);
    assertThat(networkError.providerErrorCode()).isEqualTo("NETWORK_ERROR");
  }
}
