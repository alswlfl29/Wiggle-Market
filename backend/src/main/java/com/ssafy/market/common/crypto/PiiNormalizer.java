package com.ssafy.market.common.crypto;

import java.util.Objects;

public final class PiiNormalizer {

  private PiiNormalizer() {}

  public static String normalizeText(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  public static String normalizePhone(String value) {
    if (value == null) {
      return null;
    }
    String stripped = value.replaceAll("[\\s-]+", "");
    return stripped.isEmpty() ? null : stripped;
  }

  public static boolean matchesNormalizedText(
      PiiCipher cipher, String storedCiphertext, String rawCandidate) {
    String storedPlain = cipher.decrypt(storedCiphertext);
    return Objects.equals(normalizeText(storedPlain), normalizeText(rawCandidate));
  }

  public static boolean matchesNormalizedPhone(
      PiiCipher cipher, String storedCiphertext, String rawCandidate) {
    String storedPlain = cipher.decrypt(storedCiphertext);
    return Objects.equals(normalizePhone(storedPlain), normalizePhone(rawCandidate));
  }
}
