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
}
