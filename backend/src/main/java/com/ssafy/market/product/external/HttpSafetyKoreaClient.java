package com.ssafy.market.product.external;

import com.ssafy.market.common.web.ServerTime;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("!bootstrap")
public class HttpSafetyKoreaClient implements SafetyKoreaClient {

  private static final Logger log = LoggerFactory.getLogger(HttpSafetyKoreaClient.class);

  public static final String ENDPOINT_CERTIFICATION_DETAIL = "/cert/certificationDetail.json";
  public static final String ENDPOINT_DOMESTIC_RECALL = "/recall/recallList.json";
  public static final String ENDPOINT_FOREIGN_RECALL = "/recall/fRecallList.json";

  private static final String HEADER_AUTH_KEY = "AuthKey";
  private static final String CODE_SUCCESS = "2000";
  private static final String CODE_NOT_FOUND = "2004";
  private static final String CODE_SERVER_ERROR = "5000";

  private static final Set<String> ALLOWED_DOMESTIC_KEYS =
      Set.of(
          "certNum",
          "recallModelName",
          "recallProductName",
          "recallBrandName",
          "makerName",
          "recallUid");

  private static final Set<String> ALLOWED_FOREIGN_KEYS =
      Set.of("recallModelName", "recallProductName", "recallBrandName", "makerName", "fRecallUid");

  private final SafetyKoreaProperties properties;
  private final RestClient restClient;
  private final JsonMapper jsonMapper;
  private final Clock clock;
  private final RetrySleeper retrySleeper;

  @Autowired
  public HttpSafetyKoreaClient(
      SafetyKoreaProperties properties, JsonMapper jsonMapper, Clock clock) {
    this(properties, buildRestClient(properties), jsonMapper, clock, Thread::sleep);
  }

  HttpSafetyKoreaClient(
      SafetyKoreaProperties properties,
      RestClient restClient,
      JsonMapper jsonMapper,
      Clock clock,
      RetrySleeper retrySleeper) {
    this.properties = properties;
    this.restClient = restClient;
    this.jsonMapper = jsonMapper;
    this.clock = clock;
    this.retrySleeper = retrySleeper;
  }

  @Override
  public SafetyKoreaApiResult fetchCertificationDetail(String certNum) {
    String value = requireValue("certNum", certNum, 1);
    URI uri =
        UriComponentsBuilder.fromUriString(properties.baseUrl() + ENDPOINT_CERTIFICATION_DETAIL)
            .queryParam("certNum", "{certNum}")
            .encode()
            .buildAndExpand(value)
            .toUri();
    return executeWithRetry("SAFETY-01", uri);
  }

  @Override
  public SafetyKoreaApiResult fetchDomesticRecalls(String conditionKey, String conditionValue) {
    String key = requireAllowedKey("SAFETY-02", conditionKey, ALLOWED_DOMESTIC_KEYS);
    int minLen = ("certNum".equals(key) || "recallUid".equals(key)) ? 1 : 2;
    String value = requireValue(key, conditionValue, minLen);
    URI uri =
        UriComponentsBuilder.fromUriString(properties.baseUrl() + ENDPOINT_DOMESTIC_RECALL)
            .queryParam("conditionKey", "{key}")
            .queryParam("conditionValue", "{value}")
            .encode()
            .buildAndExpand(key, value)
            .toUri();
    return executeWithRetry("SAFETY-02", uri);
  }

  @Override
  public SafetyKoreaApiResult fetchForeignRecalls(String conditionKey, String conditionValue) {
    String key = requireAllowedKey("SAFETY-03", conditionKey, ALLOWED_FOREIGN_KEYS);
    int minLen = "fRecallUid".equals(key) ? 1 : 2;
    String value = requireValue(key, conditionValue, minLen);
    URI uri =
        UriComponentsBuilder.fromUriString(properties.baseUrl() + ENDPOINT_FOREIGN_RECALL)
            .queryParam("conditionKey", "{key}")
            .queryParam("conditionValue", "{value}")
            .encode()
            .buildAndExpand(key, value)
            .toUri();
    return executeWithRetry("SAFETY-03", uri);
  }

  private SafetyKoreaApiResult executeWithRetry(String apiId, URI uri) {
    if (!properties.isConfigured()) {
      log.warn("SafetyKorea API {} skipped because auth key or base URL is not configured", apiId);
      return new SafetyKoreaApiResult(
          SafetyKoreaStatus.ERROR, null, null, ServerTime.now(clock), 0);
    }

    int maxAttempts = properties.maxAttempts();
    String lastExternalCode = null;

    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      AttemptOutcome outcome = executeOnce(apiId, uri);
      lastExternalCode = outcome.externalResultCode();
      if (!outcome.retryable() || attempt == maxAttempts) {
        return new SafetyKoreaApiResult(
            outcome.status(),
            outcome.externalResultCode(),
            outcome.resultData(),
            ServerTime.now(clock),
            attempt);
      }

      long delayMs = properties.retryDelayForAttempt(attempt - 1);
      log.warn(
          "SafetyKorea API {} attempt {}/{} failed (externalCode={}), retrying in {}ms",
          apiId,
          attempt,
          maxAttempts,
          lastExternalCode,
          delayMs);
      if (!sleepBeforeRetry(delayMs)) {
        return new SafetyKoreaApiResult(
            SafetyKoreaStatus.ERROR, lastExternalCode, null, ServerTime.now(clock), attempt);
      }
    }

    return new SafetyKoreaApiResult(
        SafetyKoreaStatus.ERROR, lastExternalCode, null, ServerTime.now(clock), maxAttempts);
  }

  private AttemptOutcome executeOnce(String apiId, URI uri) {
    String rawBody;
    try {
      rawBody =
          restClient
              .get()
              .uri(uri)
              .header(HEADER_AUTH_KEY, properties.authKey())
              .accept(MediaType.APPLICATION_JSON)
              .retrieve()
              .body(String.class);
    } catch (RestClientResponseException ex) {
      boolean retryable = ex.getStatusCode().is5xxServerError();
      log.warn(
          "SafetyKorea API {} HTTP status {} (retryable={})", apiId, ex.getStatusCode(), retryable);
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, null, null, retryable);
    } catch (RestClientException ex) {
      log.warn(
          "SafetyKorea API {} network/timeout error: {}", apiId, ex.getClass().getSimpleName());
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, null, null, true);
    }

    if (rawBody == null || rawBody.isBlank()) {
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, null, null, true);
    }

    JsonNode root;
    try {
      root = jsonMapper.readTree(rawBody);
    } catch (JacksonException ex) {
      log.warn("SafetyKorea API {} returned invalid JSON", apiId);
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, null, null, false);
    }

    if (root == null || !root.isObject()) {
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, null, null, false);
    }

    String resultCode = normalizeResultCode(root.get("resultCode"));
    if (resultCode == null) {
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, null, null, false);
    }

    if (CODE_NOT_FOUND.equals(resultCode)) {
      return new AttemptOutcome(SafetyKoreaStatus.EMPTY, resultCode, null, false);
    }

    if (CODE_SUCCESS.equals(resultCode)) {
      JsonNode resultData = root.get("resultData");
      if (isEmptyResultData(resultData)) {
        return new AttemptOutcome(SafetyKoreaStatus.EMPTY, resultCode, null, false);
      }
      return new AttemptOutcome(SafetyKoreaStatus.SUCCESS, resultCode, resultData, false);
    }

    if (CODE_SERVER_ERROR.equals(resultCode)) {
      return new AttemptOutcome(SafetyKoreaStatus.ERROR, resultCode, null, true);
    }

    return new AttemptOutcome(SafetyKoreaStatus.ERROR, resultCode, null, false);
  }

  private boolean sleepBeforeRetry(long delayMs) {
    if (delayMs <= 0L) {
      return true;
    }
    try {
      retrySleeper.sleep(delayMs);
      return true;
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  private static RestClient buildRestClient(SafetyKoreaProperties properties) {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(Duration.ofMillis(properties.connectTimeoutMs()));
    requestFactory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));
    return RestClient.builder().requestFactory(requestFactory).build();
  }

  private static String normalizeResultCode(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    String raw;
    if (node.isString()) {
      raw = node.stringValue();
    } else if (node.isNumber()) {
      raw = node.asString();
    } else {
      return null;
    }
    String trimmed = raw == null ? "" : raw.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private static boolean isEmptyResultData(JsonNode resultData) {
    if (resultData == null || resultData.isNull()) {
      return true;
    }
    if (resultData.isArray()) {
      return resultData.isEmpty();
    }
    if (resultData.isObject()) {
      return resultData.isEmpty();
    }
    return false;
  }

  private static String requireAllowedKey(String apiId, String key, Set<String> allowed) {
    String trimmed = key == null ? "" : key.trim();
    if (!allowed.contains(trimmed)) {
      throw new IllegalArgumentException(
          "Disallowed SafetyKorea " + apiId + " conditionKey: " + trimmed);
    }
    return trimmed;
  }

  private static String requireValue(String key, String value, int minLength) {
    String trimmed = value == null ? "" : value.trim();
    if (trimmed.codePointCount(0, trimmed.length()) < minLength) {
      throw new IllegalArgumentException(
          "SafetyKorea query value too short for " + key + " (min=" + minLength + ")");
    }
    return trimmed;
  }

  private record AttemptOutcome(
      SafetyKoreaStatus status,
      String externalResultCode,
      JsonNode resultData,
      boolean retryable) {}
}
