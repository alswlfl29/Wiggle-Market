package com.ssafy.market.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class AesGcmPiiCipher implements PiiCipher {

  public static final String CIPHERTEXT_PREFIX = "v1:";
  private static final String ALGORITHM = "AES";
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int KEY_LENGTH_BYTES = 32;
  private static final int IV_LENGTH_BYTES = 12;
  private static final int TAG_LENGTH_BITS = 128;

  private final SecretKey secretKey;
  private final SecureRandom secureRandom;

  public AesGcmPiiCipher(String base64Key, boolean requireKey) {
    this.secretKey = parseAndValidateKey(base64Key, requireKey);
    this.secureRandom = new SecureRandom();
  }

  @Override
  public String encrypt(String plaintext) {
    if (plaintext == null) {
      return null;
    }
    SecretKey key = requireConfiguredKey();
    byte[] iv = new byte[IV_LENGTH_BYTES];
    secureRandom.nextBytes(iv);
    try {
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
      byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      byte[] payload = new byte[IV_LENGTH_BYTES + encrypted.length];
      System.arraycopy(iv, 0, payload, 0, IV_LENGTH_BYTES);
      System.arraycopy(encrypted, 0, payload, IV_LENGTH_BYTES, encrypted.length);
      return CIPHERTEXT_PREFIX + Base64.getEncoder().encodeToString(payload);
    } catch (GeneralSecurityException ex) {
      throw new PiiCryptoException("Failed to encrypt personal data", ex);
    }
  }

  @Override
  public String decrypt(String ciphertext) {
    if (ciphertext == null) {
      return null;
    }
    SecretKey key = requireConfiguredKey();
    if (!ciphertext.startsWith(CIPHERTEXT_PREFIX)) {
      throw new PiiCryptoException("Unsupported ciphertext format");
    }
    String encodedPayload = ciphertext.substring(CIPHERTEXT_PREFIX.length());
    byte[] payload;
    try {
      payload = Base64.getDecoder().decode(encodedPayload);
    } catch (IllegalArgumentException ex) {
      throw new PiiCryptoException("Malformed ciphertext payload", ex);
    }
    if (payload.length < IV_LENGTH_BYTES + (TAG_LENGTH_BITS / 8)) {
      throw new PiiCryptoException("Malformed ciphertext payload length");
    }
    byte[] iv = Arrays.copyOfRange(payload, 0, IV_LENGTH_BYTES);
    byte[] encrypted = Arrays.copyOfRange(payload, IV_LENGTH_BYTES, payload.length);
    try {
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
      byte[] decrypted = cipher.doFinal(encrypted);
      return new String(decrypted, StandardCharsets.UTF_8);
    } catch (GeneralSecurityException ex) {
      throw new PiiCryptoException("Failed to decrypt personal data", ex);
    }
  }

  private SecretKey requireConfiguredKey() {
    if (secretKey == null) {
      throw new PiiCryptoException("PII encryption key is not configured (set PII_ENCRYPTION_KEY)");
    }
    return secretKey;
  }

  private static SecretKey parseAndValidateKey(String base64Key, boolean requireKey) {
    if (base64Key == null || base64Key.isBlank()) {
      if (requireKey) {
        throw new PiiCryptoException("PII encryption key is required (set PII_ENCRYPTION_KEY)");
      }
      return null;
    }
    byte[] keyBytes;
    try {
      keyBytes = Base64.getDecoder().decode(base64Key.trim());
    } catch (IllegalArgumentException ex) {
      throw new PiiCryptoException("PII encryption key must be valid Base64");
    }
    if (keyBytes.length != KEY_LENGTH_BYTES) {
      throw new PiiCryptoException("PII encryption key must decode to 32 bytes (AES-256)");
    }
    return new SecretKeySpec(keyBytes, ALGORITHM);
  }
}
