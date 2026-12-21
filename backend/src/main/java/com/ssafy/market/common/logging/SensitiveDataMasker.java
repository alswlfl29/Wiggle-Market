package com.ssafy.market.common.logging;

import java.util.regex.Pattern;

public final class SensitiveDataMasker {

  private static final String REDACTED = "[REDACTED]";
  private static final String REDACTED_TOKEN = "[REDACTED_TOKEN]";
  private static final String REDACTED_CIPHERTEXT = "[REDACTED_CIPHERTEXT]";
  private static final String REDACTED_EMAIL = "[REDACTED_EMAIL]";
  private static final String REDACTED_PHONE = "[REDACTED_PHONE]";
  private static final String REDACTED_ADDRESS = "[REDACTED_ADDRESS]";

  private static final String SENSITIVE_FIELD_NAMES =
      "(?:authorization|access_?token|refresh_?token|id_?token|token|secret|"
          + "exchange_?code|signup_?ticket|oauth_?state|"
          + "client_?secret|jwt_?secret|secret_?key|signing_?key|pii_?encryption_?key|"
          + "encryption_?key|aes_?key|auth_?key|safety_?korea_?auth_?key|"
          + "password|passwd|db_?password|api_?key|payment_?key|billing_?key|"
          + "naver_?subject|legal_?name|phone_?enc|phone_?number|phone|mobile|email|"
          + "road_?address_?enc|road_?address|detail_?address_?enc|detail_?address|"
          + "jibun_?address|address|postal_?code|zip_?code|birth_?date_?enc|birth_?date|"
          + "receiver_?name|recipient_?name_?enc|recipient_?name|"
          + "delivery_?request_?enc|delivery_?request|account_?number)";

  private static final Pattern BEARER_PATTERN =
      Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+");

  private static final Pattern JWT_PATTERN =
      Pattern.compile("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b");

  private static final Pattern CIPHERTEXT_PATTERN =
      Pattern.compile("\\bv1:[A-Za-z0-9+/]{32,}={0,2}");

  private static final Pattern JSON_SENSITIVE_FIELD_PATTERN =
      Pattern.compile("(?i)(\"" + SENSITIVE_FIELD_NAMES + "\"\\s*:\\s*\")([^\"]*)(\")");

  private static final Pattern KV_SENSITIVE_FIELD_PATTERN =
      Pattern.compile(
          "(?i)(\\b"
              + SENSITIVE_FIELD_NAMES
              + "\\s*[=:]\\s*)(?!Bearer\\b|\\[REDACTED)([^\\s,;\\r\\n\\]}\"]+)");

  private static final Pattern EMAIL_PATTERN =
      Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

  private static final Pattern KOREAN_PHONE_PATTERN =
      Pattern.compile("\\b(?:01[016789]|02|0[3-6][1-5])-?\\d{3,4}-?\\d{4}\\b");

  private static final Pattern KOREAN_ADDRESS_PATTERN =
      Pattern.compile(
          "(?:서울특별시|부산광역시|대구광역시|인천광역시|광주광역시|대전광역시|울산광역시|세종특별자치시|"
              + "경기도|강원특별자치도|강원도|충청북도|충청남도|전북특별자치도|전라북도|전라남도|"
              + "경상북도|경상남도|제주특별자치도|서울시?|부산시?|대구시?|인천시?|광주시?|대전시?|울산시?)"
              + "\\s+[가-힣0-9]+(?:시|군|구)\\s+[^\\r\\n,;\"'}\\]\\[]+");

  private SensitiveDataMasker() {}

  public static String mask(String input) {
    if (input == null || input.isEmpty()) {
      return input;
    }
    String masked = BEARER_PATTERN.matcher(input).replaceAll("Bearer " + REDACTED);
    masked = JWT_PATTERN.matcher(masked).replaceAll(REDACTED_TOKEN);
    masked = CIPHERTEXT_PATTERN.matcher(masked).replaceAll(REDACTED_CIPHERTEXT);
    masked = JSON_SENSITIVE_FIELD_PATTERN.matcher(masked).replaceAll("$1" + REDACTED + "$3");
    masked = KV_SENSITIVE_FIELD_PATTERN.matcher(masked).replaceAll("$1" + REDACTED);
    masked = EMAIL_PATTERN.matcher(masked).replaceAll(REDACTED_EMAIL);
    masked = KOREAN_PHONE_PATTERN.matcher(masked).replaceAll(REDACTED_PHONE);
    masked = KOREAN_ADDRESS_PATTERN.matcher(masked).replaceAll(REDACTED_ADDRESS);
    return masked;
  }
}
