package com.ssafy.market.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AesGcmPiiCipherTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner().withUserConfiguration(PiiCryptoConfig.class);

  private static String randomBase64Key(int byteLength) {
    byte[] key = new byte[byteLength];
    new SecureRandom().nextBytes(key);
    return Base64.getEncoder().encodeToString(key);
  }

  @Test
  void encryptsAndDecryptsRoundTripPreservingPlaintext() {
    String key = randomBase64Key(32);
    AesGcmPiiCipher cipher = new AesGcmPiiCipher(key, true);

    String[] samples = {
      "김예시", "01012345678", "1990-01-01", "서울특별시 강남구 테스트로 100", "101동 1001호 (문 앞 보관)", ""
    };

    for (String sample : samples) {
      String encrypted = cipher.encrypt(sample);
      assertThat(encrypted).startsWith(AesGcmPiiCipher.CIPHERTEXT_PREFIX);
      assertThat(encrypted).doesNotContain(key);
      if (!sample.isEmpty()) {
        assertThat(encrypted).doesNotContain(sample);
      }
      assertThat(cipher.decrypt(encrypted)).isEqualTo(sample);
    }
  }

  @Test
  void handlesNullPlaintextAndCiphertext() {
    AesGcmPiiCipher cipher = new AesGcmPiiCipher(randomBase64Key(32), true);

    assertThat(cipher.encrypt(null)).isNull();
    assertThat(cipher.decrypt(null)).isNull();
  }

  @Test
  void producesDistinctCiphertextsForSamePlaintextUsingRandomIv() {
    AesGcmPiiCipher cipher = new AesGcmPiiCipher(randomBase64Key(32), true);

    String first = cipher.encrypt("서울특별시 강남구 테스트로 100");
    String second = cipher.encrypt("서울특별시 강남구 테스트로 100");

    assertThat(first).isNotEqualTo(second);
    assertThat(cipher.decrypt(first)).isEqualTo("서울특별시 강남구 테스트로 100");
    assertThat(cipher.decrypt(second)).isEqualTo("서울특별시 강남구 테스트로 100");
  }

  @Test
  void rejectsTamperedWrongKeyOrMalformedCiphertextWithoutLeakingSecrets() {
    String keyA = randomBase64Key(32);
    String keyB = randomBase64Key(32);
    AesGcmPiiCipher cipherA = new AesGcmPiiCipher(keyA, true);
    AesGcmPiiCipher cipherB = new AesGcmPiiCipher(keyB, true);

    String plaintext = "서울특별시 강남구 테스트로 100";
    String ciphertext = cipherA.encrypt(plaintext);
    String tampered = ciphertext.substring(0, ciphertext.length() - 2) + "AA";

    assertThatThrownBy(() -> cipherB.decrypt(ciphertext))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining(keyB)
        .hasMessageNotContaining(plaintext)
        .hasMessageNotContaining(ciphertext);

    assertThatThrownBy(() -> cipherA.decrypt(tampered))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining(tampered);

    assertThatThrownBy(() -> cipherA.decrypt("plain-text-without-prefix"))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining("plain-text-without-prefix");

    assertThatThrownBy(() -> cipherA.decrypt("v1:%%%invalid-base64%%%"))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining("invalid-base64");
  }

  @Test
  void failsFastWhenKeyIsMissingOrInvalid() {
    assertThatThrownBy(() -> new AesGcmPiiCipher(null, true))
        .isInstanceOf(PiiCryptoException.class);
    assertThatThrownBy(() -> new AesGcmPiiCipher("   ", true))
        .isInstanceOf(PiiCryptoException.class);
    assertThatThrownBy(() -> new AesGcmPiiCipher("not-valid-base64!!!", true))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining("not-valid-base64");
    String shortKey = randomBase64Key(16);
    assertThatThrownBy(() -> new AesGcmPiiCipher(shortKey, true))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining(shortKey);
  }

  @Test
  void failsOnCryptoOperationWhenBootstrapModeHasNoKey() {
    AesGcmPiiCipher cipher = new AesGcmPiiCipher("", false);

    assertThatThrownBy(() -> cipher.encrypt("김예시"))
        .isInstanceOf(PiiCryptoException.class)
        .hasMessageNotContaining("김예시");
    assertThatThrownBy(() -> cipher.decrypt("v1:AAAA")).isInstanceOf(PiiCryptoException.class);
  }

  @Test
  void redactsKeyInPropertiesToString() {
    String key = randomBase64Key(32);
    PiiEncryptionProperties properties = new PiiEncryptionProperties();
    properties.setEncryptionKey(key);

    assertThat(properties.toString()).doesNotContain(key).contains("encryptionKey=[REDACTED]");
  }

  @Test
  void comparesEncryptedValuesByNormalizedPlaintext() {
    AesGcmPiiCipher cipher = new AesGcmPiiCipher(randomBase64Key(32), true);

    String encryptedPhone = cipher.encrypt(PiiNormalizer.normalizePhone("010-1234-5678"));
    String encryptedRequest = cipher.encrypt(PiiNormalizer.normalizeText("  문 앞에 놓아주세요  "));
    String encryptedEmpty = cipher.encrypt(PiiNormalizer.normalizeText("   "));

    assertThat(encryptedEmpty).isNull();
    assertThat(PiiNormalizer.matchesNormalizedPhone(cipher, encryptedPhone, "010 1234-5678"))
        .isTrue();
    assertThat(PiiNormalizer.matchesNormalizedPhone(cipher, encryptedPhone, "010-9999-0000"))
        .isFalse();
    assertThat(PiiNormalizer.matchesNormalizedText(cipher, encryptedRequest, "문 앞에 놓아주세요"))
        .isTrue();
    assertThat(PiiNormalizer.matchesNormalizedText(cipher, encryptedEmpty, "   ")).isTrue();
  }

  @Test
  void springContextFailsWhenRequiredKeyIsMissingAndStartsWhenConfigured() {
    contextRunner
        .withPropertyValues("app.security.pii.require-key-on-startup=true")
        .run(context -> {
          assertThat(context).hasFailed();
          assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(PiiCryptoException.class);
        });

    String validKey = randomBase64Key(32);
    contextRunner
        .withPropertyValues(
            "app.security.pii.require-key-on-startup=true",
            "app.security.pii.encryption-key=" + validKey)
        .run(context -> {
          assertThat(context).hasNotFailed();
          PiiCipher cipher = context.getBean(PiiCipher.class);
          String encrypted = cipher.encrypt("김예시");
          assertThat(cipher.decrypt(encrypted)).isEqualTo("김예시");
        });

    contextRunner
        .withPropertyValues("app.security.pii.require-key-on-startup=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          PiiCipher cipher = context.getBean(PiiCipher.class);
          assertThatThrownBy(() -> cipher.encrypt("김예시")).isInstanceOf(PiiCryptoException.class);
        });
  }
}
