package com.ssafy.market.auth.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!bootstrap")
public class SignedCsrfService {
  private static final byte[] PREFIX = "csrf-v1".getBytes(StandardCharsets.US_ASCII);
  private final byte[] key;
  private final SecureRandom random = new SecureRandom();

  public SignedCsrfService(MemberJwtService jwtService) {
    this.key = jwtService.signingKey();
  }

  public String issue(String credential) {
    byte[] nonce = new byte[16];
    random.nextBytes(nonce);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce)
        + "."
        + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(credential, nonce));
  }

  public boolean verify(String credential, String cookieValue, String headerValue) {
    if (credential == null
        || cookieValue == null
        || headerValue == null
        || cookieValue.length() > 128
        || !MessageDigest.isEqual(
            cookieValue.getBytes(StandardCharsets.US_ASCII),
            headerValue.getBytes(StandardCharsets.US_ASCII))) {
      return false;
    }
    String[] parts = cookieValue.split("\\.", -1);
    if (parts.length != 2) {
      return false;
    }
    try {
      byte[] nonce = Base64.getUrlDecoder().decode(parts[0]);
      byte[] signature = Base64.getUrlDecoder().decode(parts[1]);
      return nonce.length == 16
          && signature.length == 32
          && MessageDigest.isEqual(signature, sign(credential, nonce));
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  private byte[] sign(String credential, byte[] nonce) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      mac.update(PREFIX);
      mac.update((byte) 0);
      mac.update(credential.getBytes(StandardCharsets.UTF_8));
      mac.update((byte) 0);
      return mac.doFinal(nonce);
    } catch (Exception ex) {
      throw new IllegalStateException("CSRF signing failed", ex);
    }
  }
}
