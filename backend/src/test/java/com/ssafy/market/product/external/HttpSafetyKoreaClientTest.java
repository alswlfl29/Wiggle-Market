package com.ssafy.market.product.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class HttpSafetyKoreaClientTest {

  private static final String BASE_URL = "https://www.safetykorea.kr/openapi/api";
  private static final String AUTH_KEY = "test-secret-auth-key";
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-21T01:00:00Z"), ZoneOffset.UTC);

  private final JsonMapper jsonMapper = JsonMapper.builder().build();

  private HttpSafetyKoreaClient createClient(
      RestClient.Builder builder, List<Long> recordedDelays, String authKey) {
    SafetyKoreaProperties props =
        new SafetyKoreaProperties(authKey, BASE_URL, 5000, 5000, 3, "2000,4000");
    return new HttpSafetyKoreaClient(
        props, builder.build(), jsonMapper, FIXED_CLOCK, recordedDelays::add);
  }

  @Test
  void certificationDetailReturnsSuccessForStringOrNumericResultCode() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    server
        .expect(requestTo(BASE_URL + "/cert/certificationDetail.json?certNum=CB067R3162-6001"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("AuthKey", AUTH_KEY))
        .andRespond(
            withSuccess(
                """
                {"resultCode":"2000","resultMsg":"OK","resultData":{"certUid":123,"certNum":"CB067R3162-6001","certState":"적합"}}
                """,
                MediaType.APPLICATION_JSON));

    SafetyKoreaApiResult result = client.fetchCertificationDetail("CB067R3162-6001");

    assertThat(result.status()).isEqualTo(SafetyKoreaStatus.SUCCESS);
    assertThat(result.externalResultCode()).isEqualTo("2000");
    assertThat(result.attempts()).isEqualTo(1);
    assertThat(result.resultData().get("certNum").stringValue()).isEqualTo("CB067R3162-6001");
    assertThat(delays).isEmpty();
    server.verify();
  }

  @Test
  void returnsEmptyWithoutRetryOn2004AndDomesticEmptyArray() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    server
        .expect(requestTo(BASE_URL + "/cert/certificationDetail.json?certNum=NONEXISTENT"))
        .andRespond(
            withSuccess(
                """
                {"resultCode":"2004","resultMsg":"Data not found.","resultData":null}
                """,
                MediaType.APPLICATION_JSON));

    server
        .expect(
            requestTo(
                BASE_URL
                    + "/recall/recallList.json?conditionKey=certNum&conditionValue=NONEXISTENT"))
        .andRespond(
            withSuccess(
                """
                {"resultCode":"2000","resultMsg":"OK","resultData":[]}
                """,
                MediaType.APPLICATION_JSON));

    SafetyKoreaApiResult certResult = client.fetchCertificationDetail("NONEXISTENT");
    SafetyKoreaApiResult domesticResult = client.fetchDomesticRecalls("certNum", "NONEXISTENT");

    assertThat(certResult.status()).isEqualTo(SafetyKoreaStatus.EMPTY);
    assertThat(certResult.externalResultCode()).isEqualTo("2004");
    assertThat(certResult.attempts()).isEqualTo(1);

    assertThat(domesticResult.status()).isEqualTo(SafetyKoreaStatus.EMPTY);
    assertThat(domesticResult.externalResultCode()).isEqualTo("2000");
    assertThat(domesticResult.attempts()).isEqualTo(1);
    assertThat(delays).isEmpty();
    server.verify();
  }

  @Test
  void doesNotRetryOn4000Or4005ClientErrors() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    server
        .expect(requestTo(BASE_URL + "/cert/certificationDetail.json?certNum=CB01"))
        .andRespond(
            withSuccess(
                """
                {"resultCode":"4000","resultMsg":"It's invalid Auth Key.","resultData":null}
                """,
                MediaType.APPLICATION_JSON));

    SafetyKoreaApiResult result = client.fetchCertificationDetail("CB01");

    assertThat(result.status()).isEqualTo(SafetyKoreaStatus.ERROR);
    assertThat(result.externalResultCode()).isEqualTo("4000");
    assertThat(result.attempts()).isEqualTo(1);
    assertThat(delays).isEmpty();
    server.verify();
  }

  @Test
  void retriesUpToThreeAttemptsWith2sAnd4sDelaysOnTransientFailures() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    server
        .expect(requestTo(BASE_URL + "/cert/certificationDetail.json?certNum=CB01"))
        .andRespond(
            withSuccess(
                """
                {"resultCode":"5000","resultMsg":"Internal Server Error","resultData":null}
                """,
                MediaType.APPLICATION_JSON));
    server
        .expect(requestTo(BASE_URL + "/cert/certificationDetail.json?certNum=CB01"))
        .andRespond(withServerError());
    server
        .expect(requestTo(BASE_URL + "/cert/certificationDetail.json?certNum=CB01"))
        .andRespond(request -> {
          throw new ResourceAccessException("Read timed out");
        });

    SafetyKoreaApiResult result = client.fetchCertificationDetail("CB01");

    assertThat(result.status()).isEqualTo(SafetyKoreaStatus.ERROR);
    assertThat(result.attempts()).isEqualTo(3);
    assertThat(delays).containsExactly(2000L, 4000L);
    server.verify();
  }

  @Test
  void stopsRetryingOnceSecondAttemptSucceeds() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    server
        .expect(
            requestTo(
                BASE_URL
                    + "/recall/fRecallList.json?conditionKey=recallModelName&conditionValue=BB-001"))
        .andRespond(withServerError());
    server
        .expect(
            requestTo(
                BASE_URL
                    + "/recall/fRecallList.json?conditionKey=recallModelName&conditionValue=BB-001"))
        .andRespond(
            withSuccess(
                """
                {"resultCode":2004,"resultMsg":"Data not found.","resultData":null}
                """,
                MediaType.APPLICATION_JSON));

    SafetyKoreaApiResult result = client.fetchForeignRecalls("recallModelName", "BB-001");

    assertThat(result.status()).isEqualTo(SafetyKoreaStatus.EMPTY);
    assertThat(result.externalResultCode()).isEqualTo("2004");
    assertThat(result.attempts()).isEqualTo(2);
    assertThat(delays).containsExactly(2000L);
    server.verify();
  }

  @Test
  void rejectsDisallowedConditionKeysBeforeCallingUpstream() {
    RestClient.Builder builder = RestClient.builder();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    assertThatThrownBy(() -> client.fetchDomesticRecalls("invalidKey", "test"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> client.fetchDomesticRecalls("all", "완구"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> client.fetchForeignRecalls("certNum", "CB067R3162-6001"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> client.fetchDomesticRecalls("recallModelName", "A"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void safelyEncodesSpecialAndTemplateCharactersInQueryValues() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient client = createClient(builder, delays, AUTH_KEY);

    server
        .expect(
            requestTo(
                BASE_URL
                    + "/recall/recallList.json?conditionKey=recallModelName&conditionValue=A%26B%2BC%20%7B1%7D"))
        .andRespond(
            withSuccess(
                """
                {"resultCode":"2000","resultMsg":"OK","resultData":[]}
                """,
                MediaType.APPLICATION_JSON));

    SafetyKoreaApiResult result = client.fetchDomesticRecalls("recallModelName", "A&B+C {1}");

    assertThat(result.status()).isEqualTo(SafetyKoreaStatus.EMPTY);
    server.verify();
  }

  @Test
  void returnsImmediateErrorWhenAuthKeyMissingAndNeverExposesAuthKeyInToString() {
    SafetyKoreaProperties props =
        new SafetyKoreaProperties(AUTH_KEY, BASE_URL, 5000, 5000, 3, "2000,4000");
    assertThat(props.toString()).doesNotContain(AUTH_KEY);

    RestClient.Builder builder = RestClient.builder();
    List<Long> delays = new ArrayList<>();
    HttpSafetyKoreaClient unconfigured = createClient(builder, delays, "");

    SafetyKoreaApiResult result = unconfigured.fetchCertificationDetail("CB01");

    assertThat(result.status()).isEqualTo(SafetyKoreaStatus.ERROR);
    assertThat(result.attempts()).isZero();
    assertThat(result.externalResultCode()).isNull();
    assertThat(delays).isEmpty();
  }
}
