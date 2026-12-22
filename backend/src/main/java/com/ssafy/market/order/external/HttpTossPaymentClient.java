package com.ssafy.market.order.external;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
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
public class HttpTossPaymentClient implements TossPaymentClient {

  private static final Logger log = LoggerFactory.getLogger(HttpTossPaymentClient.class);

  public static final String ENDPOINT_CONFIRM = "/v1/payments/confirm";
  public static final String ENDPOINT_LOOKUP_BY_KEY = "/v1/payments/{paymentKey}";
  public static final String ENDPOINT_LOOKUP_BY_ORDER = "/v1/payments/orders/{orderId}";
  public static final String ENDPOINT_CANCEL = "/v1/payments/{paymentKey}/cancel";
  private static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";
  private static final int MAX_ERROR_CODE_LENGTH = 100;
  private static final String NOT_FOUND_PAYMENT_CODE = "NOT_FOUND_PAYMENT";

  private static final Set<String> UNKNOWN_4XX_ERROR_CODES =
      Set.of(
          "ALREADY_PROCESSED_PAYMENT",
          "ALREADY_CANCELED_PAYMENT",
          "PROVIDER_ERROR",
          "UNKNOWN_PAYMENT_ERROR",
          "FAILED_INTERNAL_SYSTEM_PROCESSING",
          "FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING");

  private final TossPaymentProperties properties;
  private final RestClient restClient;
  private final JsonMapper jsonMapper;

  @Autowired
  public HttpTossPaymentClient(TossPaymentProperties properties, JsonMapper jsonMapper) {
    this(properties, buildRestClient(properties), jsonMapper);
  }

  HttpTossPaymentClient(
      TossPaymentProperties properties, RestClient restClient, JsonMapper jsonMapper) {
    this.properties = properties;
    this.restClient = restClient;
    this.jsonMapper = jsonMapper;
  }

  @Override
  public TossConfirmResult confirmPayment(TossConfirmCommand command) {
    if (!properties.isConfigured()) {
      log.warn(
          "Toss confirm skipped because secret key or base URL is not configured: orderNumber={}",
          command.orderNumber());
      return TossConfirmResult.unknown("TOSS_NOT_CONFIGURED");
    }

    String requestBody =
        jsonMapper.writeValueAsString(
            new TossConfirmPayload(command.paymentKey(), command.orderNumber(), command.amount()));

    String rawBody;
    try {
      rawBody =
          restClient
              .post()
              .uri(properties.baseUrl() + ENDPOINT_CONFIRM)
              .header(HttpHeaders.AUTHORIZATION, buildBasicAuth(properties.secretKey()))
              .header(HEADER_IDEMPOTENCY_KEY, command.idempotencyKey())
              .contentType(MediaType.APPLICATION_JSON)
              .accept(MediaType.APPLICATION_JSON)
              .body(requestBody)
              .retrieve()
              .body(String.class);
    } catch (RestClientResponseException ex) {
      int statusCode = ex.getStatusCode().value();
      String errorCode = extractErrorCode(ex.getResponseBodyAsString());
      if (statusCode == 408 || statusCode == 429 || ex.getStatusCode().is5xxServerError()) {
        log.warn(
            "Toss confirm returned uncertain HTTP status: orderNumber={}, status={}, errorCode={}",
            command.orderNumber(),
            statusCode,
            errorCode);
        return TossConfirmResult.unknown(errorCode != null ? errorCode : "HTTP_" + statusCode);
      }
      if (ex.getStatusCode().is4xxClientError()) {
        if (errorCode != null && UNKNOWN_4XX_ERROR_CODES.contains(errorCode)) {
          log.warn(
              "Toss confirm returned ambiguous 4xx error code: orderNumber={}, status={}, errorCode={}",
              command.orderNumber(),
              statusCode,
              errorCode);
          return TossConfirmResult.unknown(errorCode);
        }
        log.info(
            "Toss confirm rejected: orderNumber={}, status={}, errorCode={}",
            command.orderNumber(),
            statusCode,
            errorCode);
        return TossConfirmResult.rejected(errorCode != null ? errorCode : "HTTP_" + statusCode);
      }
      log.warn(
          "Toss confirm returned unexpected HTTP status: orderNumber={}, status={}",
          command.orderNumber(),
          statusCode);
      return TossConfirmResult.unknown("HTTP_" + statusCode);
    } catch (RestClientException ex) {
      log.warn(
          "Toss confirm network/timeout error: orderNumber={}, exception={}",
          command.orderNumber(),
          ex.getClass().getSimpleName());
      return TossConfirmResult.unknown("NETWORK_ERROR");
    }

    if (rawBody == null || rawBody.isBlank()) {
      log.warn("Toss confirm returned empty response body: orderNumber={}", command.orderNumber());
      return TossConfirmResult.unknown("EMPTY_RESPONSE");
    }

    JsonNode root;
    try {
      root = jsonMapper.readTree(rawBody);
    } catch (JacksonException ex) {
      log.warn("Toss confirm returned invalid JSON: orderNumber={}", command.orderNumber());
      return TossConfirmResult.unknown("INVALID_JSON");
    }

    if (root == null || !root.isObject()) {
      return TossConfirmResult.unknown("INVALID_RESPONSE");
    }

    String status = readString(root, "status");
    String responseOrderId = readString(root, "orderId");
    Long totalAmount = readLong(root, "totalAmount");
    String responsePaymentKey = readString(root, "paymentKey");

    boolean paymentKeyMatches =
        responsePaymentKey == null || command.paymentKey().equals(responsePaymentKey);
    if (!"DONE".equals(status)
        || !command.orderNumber().equals(responseOrderId)
        || totalAmount == null
        || totalAmount != command.amount()
        || !paymentKeyMatches) {
      log.warn(
          "Toss confirm response did not strictly verify DONE approval: orderNumber={}, status={}",
          command.orderNumber(),
          status);
      return TossConfirmResult.unknown("UNVERIFIED_APPROVAL_RESPONSE");
    }

    LocalDateTime approvedAtUtc = parseApprovedAtUtc(readString(root, "approvedAt"));
    return TossConfirmResult.approved(approvedAtUtc);
  }

  @Override
  public TossPaymentLookupResult lookupPayment(TossPaymentLookupCommand command) {
    if (!properties.isConfigured()) {
      log.warn(
          "Toss lookup skipped because secret key or base URL is not configured: orderNumber={}",
          command.orderNumber());
      return TossPaymentLookupResult.unknown("TOSS_NOT_CONFIGURED");
    }

    URI uri = buildLookupUri(command);
    String rawBody;
    try {
      rawBody =
          restClient
              .get()
              .uri(uri)
              .header(HttpHeaders.AUTHORIZATION, buildBasicAuth(properties.secretKey()))
              .accept(MediaType.APPLICATION_JSON)
              .retrieve()
              .body(String.class);
    } catch (RestClientResponseException ex) {
      int statusCode = ex.getStatusCode().value();
      String errorCode = extractErrorCode(ex.getResponseBodyAsString());
      if (statusCode == 404 && NOT_FOUND_PAYMENT_CODE.equals(errorCode)) {
        log.info(
            "Toss lookup confirmed payment not found: orderNumber={}, errorCode={}",
            command.orderNumber(),
            errorCode);
        return TossPaymentLookupResult.notApproved(NOT_FOUND_PAYMENT_CODE);
      }
      log.warn(
          "Toss lookup returned uncertain HTTP status: orderNumber={}, status={}, errorCode={}",
          command.orderNumber(),
          statusCode,
          errorCode);
      return TossPaymentLookupResult.unknown(errorCode != null ? errorCode : "HTTP_" + statusCode);
    } catch (RestClientException ex) {
      log.warn(
          "Toss lookup network/timeout error: orderNumber={}, exception={}",
          command.orderNumber(),
          ex.getClass().getSimpleName());
      return TossPaymentLookupResult.unknown("NETWORK_ERROR");
    }

    if (rawBody == null || rawBody.isBlank()) {
      log.warn("Toss lookup returned empty response body: orderNumber={}", command.orderNumber());
      return TossPaymentLookupResult.unknown("EMPTY_RESPONSE");
    }

    JsonNode root;
    try {
      root = jsonMapper.readTree(rawBody);
    } catch (JacksonException ex) {
      log.warn("Toss lookup returned invalid JSON: orderNumber={}", command.orderNumber());
      return TossPaymentLookupResult.unknown("INVALID_JSON");
    }

    if (root == null || !root.isObject()) {
      return TossPaymentLookupResult.unknown("INVALID_RESPONSE");
    }

    String status = readString(root, "status");
    String responseOrderId = readString(root, "orderId");
    Long totalAmount = readLong(root, "totalAmount");
    String responsePaymentKey = readString(root, "paymentKey");

    boolean paymentKeyMatches =
        command.paymentKey() == null
            || command.paymentKey().isBlank()
            || responsePaymentKey == null
            || command.paymentKey().equals(responsePaymentKey);
    if (!command.orderNumber().equals(responseOrderId)
        || totalAmount == null
        || totalAmount != command.amount()
        || !paymentKeyMatches) {
      log.warn(
          "Toss lookup response did not match order metadata: orderNumber={}, status={}",
          command.orderNumber(),
          status);
      return TossPaymentLookupResult.unknown("UNVERIFIED_LOOKUP_RESPONSE");
    }

    String resolvedPaymentKey =
        responsePaymentKey != null && !responsePaymentKey.isBlank()
            ? responsePaymentKey
            : command.paymentKey();
    LocalDateTime approvedAtUtc = parseApprovedAtUtc(readString(root, "approvedAt"));

    if ("DONE".equals(status)) {
      if (resolvedPaymentKey == null || resolvedPaymentKey.isBlank()) {
        return TossPaymentLookupResult.unknown("MISSING_PAYMENT_KEY");
      }
      return TossPaymentLookupResult.approved(resolvedPaymentKey, approvedAtUtc);
    }

    if ("CANCELED".equals(status)) {
      Long balanceAmount = readLong(root, "balanceAmount");
      if (balanceAmount != null && balanceAmount != 0L) {
        log.warn(
            "Toss lookup returned CANCELED with non-zero balance: orderNumber={}, balance={}",
            command.orderNumber(),
            balanceAmount);
        return TossPaymentLookupResult.unknown("UNVERIFIED_CANCEL_RESPONSE");
      }
      LocalDateTime cancelledAtUtc = extractLatestCanceledAtUtc(root);
      return TossPaymentLookupResult.cancelled(resolvedPaymentKey, approvedAtUtc, cancelledAtUtc);
    }

    if ("ABORTED".equals(status) || "EXPIRED".equals(status)) {
      return TossPaymentLookupResult.notApproved(status);
    }

    log.info(
        "Toss lookup returned non-terminal status: orderNumber={}, status={}",
        command.orderNumber(),
        status);
    return TossPaymentLookupResult.unknown(
        status != null && !status.isBlank() ? status : "UNVERIFIED_LOOKUP_RESPONSE");
  }

  @Override
  public TossCancelResult cancelPayment(TossCancelCommand command) {
    if (!properties.isConfigured()) {
      log.warn(
          "Toss cancel skipped because secret key or base URL is not configured: orderNumber={}",
          command.orderNumber());
      return TossCancelResult.unknown("TOSS_NOT_CONFIGURED");
    }

    URI uri =
        UriComponentsBuilder.fromUriString(properties.baseUrl())
            .path(ENDPOINT_CANCEL)
            .buildAndExpand(command.paymentKey())
            .encode()
            .toUri();
    String requestBody =
        jsonMapper.writeValueAsString(
            new TossCancelPayload(command.cancelReason(), command.cancelAmount()));

    String rawBody;
    try {
      rawBody =
          restClient
              .post()
              .uri(uri)
              .header(HttpHeaders.AUTHORIZATION, buildBasicAuth(properties.secretKey()))
              .header(HEADER_IDEMPOTENCY_KEY, command.idempotencyKey())
              .contentType(MediaType.APPLICATION_JSON)
              .accept(MediaType.APPLICATION_JSON)
              .body(requestBody)
              .retrieve()
              .body(String.class);
    } catch (RestClientResponseException ex) {
      int statusCode = ex.getStatusCode().value();
      String errorCode = extractErrorCode(ex.getResponseBodyAsString());
      if (statusCode == 408 || statusCode == 429 || ex.getStatusCode().is5xxServerError()) {
        log.warn(
            "Toss cancel returned uncertain HTTP status: orderNumber={}, status={}, errorCode={}",
            command.orderNumber(),
            statusCode,
            errorCode);
        return TossCancelResult.unknown(errorCode != null ? errorCode : "HTTP_" + statusCode);
      }
      if (ex.getStatusCode().is4xxClientError()) {
        if (errorCode != null && UNKNOWN_4XX_ERROR_CODES.contains(errorCode)) {
          log.warn(
              "Toss cancel returned ambiguous 4xx error code: orderNumber={}, status={}, errorCode={}",
              command.orderNumber(),
              statusCode,
              errorCode);
          return TossCancelResult.unknown(errorCode);
        }
        log.info(
            "Toss cancel rejected: orderNumber={}, status={}, errorCode={}",
            command.orderNumber(),
            statusCode,
            errorCode);
        return TossCancelResult.rejected(errorCode != null ? errorCode : "HTTP_" + statusCode);
      }
      log.warn(
          "Toss cancel returned unexpected HTTP status: orderNumber={}, status={}",
          command.orderNumber(),
          statusCode);
      return TossCancelResult.unknown("HTTP_" + statusCode);
    } catch (RestClientException ex) {
      log.warn(
          "Toss cancel network/timeout error: orderNumber={}, exception={}",
          command.orderNumber(),
          ex.getClass().getSimpleName());
      return TossCancelResult.unknown("NETWORK_ERROR");
    }

    if (rawBody == null || rawBody.isBlank()) {
      log.warn("Toss cancel returned empty response body: orderNumber={}", command.orderNumber());
      return TossCancelResult.unknown("EMPTY_RESPONSE");
    }

    JsonNode root;
    try {
      root = jsonMapper.readTree(rawBody);
    } catch (JacksonException ex) {
      log.warn("Toss cancel returned invalid JSON: orderNumber={}", command.orderNumber());
      return TossCancelResult.unknown("INVALID_JSON");
    }

    if (root == null || !root.isObject()) {
      return TossCancelResult.unknown("INVALID_RESPONSE");
    }

    String status = readString(root, "status");
    String responseOrderId = readString(root, "orderId");
    Long totalAmount = readLong(root, "totalAmount");
    Long balanceAmount = readLong(root, "balanceAmount");
    if (!"CANCELED".equals(status)
        || !command.orderNumber().equals(responseOrderId)
        || totalAmount == null
        || totalAmount != command.cancelAmount()
        || (balanceAmount != null && balanceAmount != 0L)) {
      log.warn(
          "Toss cancel response did not strictly verify full cancellation: orderNumber={}, status={}",
          command.orderNumber(),
          status);
      return TossCancelResult.unknown("UNVERIFIED_CANCEL_RESPONSE");
    }

    LocalDateTime cancelledAtUtc = extractLatestCanceledAtUtc(root);
    return TossCancelResult.cancelled(cancelledAtUtc);
  }

  private URI buildLookupUri(TossPaymentLookupCommand command) {
    if (command.paymentKey() != null && !command.paymentKey().isBlank()) {
      return UriComponentsBuilder.fromUriString(properties.baseUrl())
          .path(ENDPOINT_LOOKUP_BY_KEY)
          .buildAndExpand(command.paymentKey())
          .encode()
          .toUri();
    }
    return UriComponentsBuilder.fromUriString(properties.baseUrl())
        .path(ENDPOINT_LOOKUP_BY_ORDER)
        .buildAndExpand(command.orderNumber())
        .encode()
        .toUri();
  }

  private static LocalDateTime extractLatestCanceledAtUtc(JsonNode root) {
    if (root == null || !root.isObject()) {
      return null;
    }
    JsonNode cancels = root.get("cancels");
    if (cancels != null && cancels.isArray() && !cancels.isEmpty()) {
      for (int i = cancels.size() - 1; i >= 0; i--) {
        LocalDateTime parsed = parseApprovedAtUtc(readString(cancels.get(i), "canceledAt"));
        if (parsed != null) {
          return parsed;
        }
      }
    }
    return parseApprovedAtUtc(readString(root, "canceledAt"));
  }

  private String extractErrorCode(String responseBody) {
    if (responseBody == null || responseBody.isBlank()) {
      return null;
    }
    try {
      JsonNode root = jsonMapper.readTree(responseBody);
      String code = readString(root, "code");
      if (code == null) {
        return null;
      }
      String trimmed = code.trim();
      if (trimmed.isEmpty()) {
        return null;
      }
      return trimmed.length() > MAX_ERROR_CODE_LENGTH
          ? trimmed.substring(0, MAX_ERROR_CODE_LENGTH)
          : trimmed;
    } catch (JacksonException ex) {
      return null;
    }
  }

  private static String buildBasicAuth(String secretKey) {
    String raw = secretKey + ":";
    return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  private static RestClient buildRestClient(TossPaymentProperties properties) {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(Duration.ofMillis(properties.connectTimeoutMs()));
    requestFactory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));
    return RestClient.builder().requestFactory(requestFactory).build();
  }

  private static String readString(JsonNode node, String fieldName) {
    if (node == null || !node.isObject()) {
      return null;
    }
    JsonNode child = node.get(fieldName);
    if (child == null || child.isNull() || !child.isString()) {
      return null;
    }
    String value = child.stringValue();
    return value == null ? null : value.trim();
  }

  private static Long readLong(JsonNode node, String fieldName) {
    if (node == null || !node.isObject()) {
      return null;
    }
    JsonNode child = node.get(fieldName);
    if (child == null || child.isNull() || !child.isIntegralNumber()) {
      return null;
    }
    return child.longValue();
  }

  private static LocalDateTime parseApprovedAtUtc(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return OffsetDateTime.parse(raw)
          .withOffsetSameInstant(ZoneOffset.UTC)
          .toLocalDateTime()
          .truncatedTo(ChronoUnit.MICROS);
    } catch (DateTimeParseException ex) {
      return null;
    }
  }

  private record TossConfirmPayload(
      @JsonProperty("paymentKey") String paymentKey,
      @JsonProperty("orderId") String orderId,
      @JsonProperty("amount") long amount) {}

  private record TossCancelPayload(
      @JsonProperty("cancelReason") String cancelReason,
      @JsonProperty("cancelAmount") long cancelAmount) {}
}
