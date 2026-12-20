package com.ssafy.market.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import com.ssafy.market.common.crypto.AesGcmPiiCipher;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class SensitiveDataMaskerTest {

  @Test
  void masksTokensSecretsAndPersonalInformation() {
    String raw =
        "Authorization: Bearer abc.def.ghi "
            + "jwt=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NSJ9.signature123 "
            + "{\"password\":\"mySecret123!\",\"road_address\":\"서울특별시 강남구 테헤란로 123\","
            + "\"phone\":\"010-1234-5678\",\"email\":\"parent@example.com\"} "
            + "배송지 경기도 성남시 분당구 판교역로 235 101호 연락처 010-9876-5432";

    String masked = SensitiveDataMasker.mask(raw);

    assertThat(masked)
        .doesNotContain("abc.def.ghi")
        .doesNotContain("eyJhbGciOiJIUzI1NiJ9")
        .doesNotContain("mySecret123!")
        .doesNotContain("테헤란로 123")
        .doesNotContain("판교역로 235")
        .doesNotContain("010-1234-5678")
        .doesNotContain("010-9876-5432")
        .doesNotContain("parent@example.com")
        .contains("Bearer [REDACTED]")
        .contains("[REDACTED]");
  }

  @Test
  void masksEncryptionKeysCiphertextsAndCamelCasePiiFields() {
    byte[] keyBytes = new byte[32];
    new SecureRandom().nextBytes(keyBytes);
    String key = Base64.getEncoder().encodeToString(keyBytes);
    String ciphertext = new AesGcmPiiCipher(key, true).encrypt("김예시");

    String raw =
        "PII_ENCRYPTION_KEY="
            + key
            + " encryptionKey="
            + key
            + " recipientName=김예시 birthDate=1990-01-01 deliveryRequest=문앞에"
            + " naverSubject=naver-sub-001 road_address_enc="
            + ciphertext
            + " rawCipher="
            + ciphertext;

    String masked = SensitiveDataMasker.mask(raw);

    assertThat(masked)
        .doesNotContain(key)
        .doesNotContain(ciphertext)
        .doesNotContain("김예시")
        .doesNotContain("1990-01-01")
        .doesNotContain("문앞에")
        .doesNotContain("naver-sub-001")
        .contains("[REDACTED]")
        .contains("[REDACTED_CIPHERTEXT]");
  }

  @Test
  void logbackConvertersMaskSensitiveDataInMessagesAndExceptions() {
    LoggerContext loggerContext = (LoggerContext) LoggerFactory.getILoggerFactory();
    Logger logger = loggerContext.getLogger("com.ssafy.market.test.SensitiveLogAudit");

    ByteArrayOutputStream output = new ByteArrayOutputStream();
    PatternLayoutEncoder encoder = new PatternLayoutEncoder();
    encoder.setContext(loggerContext);
    encoder.setPattern("%maskMsg%n%maskEx");
    encoder.start();

    OutputStreamAppender<ILoggingEvent> appender = new OutputStreamAppender<>();
    appender.setContext(loggerContext);
    appender.setEncoder(encoder);
    appender.setOutputStream(output);
    appender.start();

    logger.addAppender(appender);
    logger.setAdditive(false);
    try {
      byte[] keyBytes = new byte[32];
      new SecureRandom().nextBytes(keyBytes);
      String key = Base64.getEncoder().encodeToString(keyBytes);
      String ciphertext = new AesGcmPiiCipher(key, true).encrypt("서울특별시 강남구 테스트로 100");

      RuntimeException exception =
          new RuntimeException(
              "Failed with PII_ENCRYPTION_KEY="
                  + key
                  + " phone=010-1234-5678 email=test@example.com");
      logger.error(
          "Order sync failed: recipientName=김예시 road_address_enc={} auth=Bearer secret-jwt-val",
          ciphertext,
          exception);

      String rendered = output.toString(StandardCharsets.UTF_8);
      assertThat(rendered)
          .doesNotContain(key)
          .doesNotContain(ciphertext)
          .doesNotContain("김예시")
          .doesNotContain("010-1234-5678")
          .doesNotContain("test@example.com")
          .doesNotContain("secret-jwt-val")
          .contains("[REDACTED]");
    } finally {
      logger.detachAppender(appender);
      appender.stop();
      encoder.stop();
    }
  }

  @Test
  void preservesSafeDiagnosticText() {
    String safe = "API client error: requestId=req-12345, status=400, code=INVALID_INPUT";

    assertThat(SensitiveDataMasker.mask(safe)).isEqualTo(safe);
  }
}
