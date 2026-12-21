package com.ssafy.market.auth.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!bootstrap")
public class MemberJwtService {
  private static final Duration LIFETIME = Duration.ofHours(12);
  private static final String ISSUER = "wiggle-market";
  private static final String AUDIENCE = "wiggle-market-api";
  private static final String KIND = "member_access";
  private static final JOSEObjectType TOKEN_TYPE = new JOSEObjectType("at+jwt");

  private final byte[] signingKey;
  private final Clock clock;

  public MemberJwtService(
      @Value("${app.security.jwt.signing-key:}") String encodedKey, Clock clock) {
    try {
      signingKey = Base64.getDecoder().decode(encodedKey);
    } catch (IllegalArgumentException ex) {
      throw new IllegalStateException("JWT_SIGNING_KEY must be Base64 encoded", ex);
    }
    if (signingKey.length < 32) {
      throw new IllegalStateException("JWT_SIGNING_KEY must contain at least 32 bytes");
    }
    this.clock = clock;
  }

  public String issue(long memberId) {
    if (memberId <= 0) {
      throw new IllegalArgumentException("memberId must be positive");
    }
    Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
    JWTClaimsSet claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .audience(AUDIENCE)
            .subject(Long.toString(memberId))
            .issueTime(Date.from(issuedAt))
            .expirationTime(Date.from(issuedAt.plus(LIFETIME)))
            .jwtID(UUID.randomUUID().toString())
            .claim("kind", KIND)
            .build();
    SignedJWT jwt =
        new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(TOKEN_TYPE).build(), claims);
    try {
      jwt.sign(new MACSigner(signingKey));
      return jwt.serialize();
    } catch (JOSEException ex) {
      throw new IllegalStateException("JWT signing failed", ex);
    }
  }

  public long verify(String token) {
    if (token == null || token.length() > 4096 || token.isBlank()) {
      throw new InvalidMemberTokenException(false);
    }
    try {
      SignedJWT jwt = SignedJWT.parse(token);
      if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())
          || !TOKEN_TYPE.equals(jwt.getHeader().getType())
          || !jwt.verify(new MACVerifier(signingKey))) {
        throw new InvalidMemberTokenException(false);
      }
      JWTClaimsSet claims = jwt.getJWTClaimsSet();
      Date issuedAt = claims.getIssueTime();
      Date expiresAt = claims.getExpirationTime();
      Instant now = clock.instant();
      if (issuedAt == null
          || expiresAt == null
          || !ISSUER.equals(claims.getIssuer())
          || !List.of(AUDIENCE).equals(claims.getAudience())
          || !KIND.equals(claims.getClaim("kind"))
          || issuedAt.toInstant().isAfter(now)
          || !expiresAt.after(issuedAt)
          || Duration.between(issuedAt.toInstant(), expiresAt.toInstant()).compareTo(LIFETIME) > 0
          || (claims.getNotBeforeTime() != null
              && claims.getNotBeforeTime().toInstant().isAfter(now))) {
        throw new InvalidMemberTokenException(false);
      }
      if (!expiresAt.toInstant().isAfter(now)) {
        throw new InvalidMemberTokenException(true);
      }
      String subject = claims.getSubject();
      if (subject == null || !subject.matches("[1-9][0-9]*")) {
        throw new InvalidMemberTokenException(false);
      }
      long memberId = Long.parseLong(subject);
      if (memberId <= 0) {
        throw new InvalidMemberTokenException(false);
      }
      return memberId;
    } catch (ParseException | JOSEException | IllegalArgumentException ex) {
      throw new InvalidMemberTokenException(false);
    }
  }

  byte[] signingKey() {
    return signingKey.clone();
  }
}
