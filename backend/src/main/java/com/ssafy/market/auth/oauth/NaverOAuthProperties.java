package com.ssafy.market.auth.oauth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
public class NaverOAuthProperties {

  private final String clientId;
  private final String clientSecret;
  private final String redirectUri;
  private final String authorizeUrl;
  private final String tokenUrl;
  private final String profileUrl;
  private final String appCallbackUrl;

  public NaverOAuthProperties(
      @Value("${app.oauth.naver.client-id:}") String clientId,
      @Value("${app.oauth.naver.client-secret:}") String clientSecret,
      @Value("${app.oauth.naver.redirect-uri:http://127.0.0.1:8080/api/v1/auth/naver/callback}")
          String redirectUri,
      @Value("${app.oauth.naver.authorize-url:https://nid.naver.com/oauth2.0/authorize}")
          String authorizeUrl,
      @Value("${app.oauth.naver.token-url:https://nid.naver.com/oauth2.0/token}") String tokenUrl,
      @Value("${app.oauth.naver.profile-url:https://openapi.naver.com/v1/nid/me}")
          String profileUrl,
      @Value("${app.oauth.naver.app-callback-url:http://127.0.0.1:5173/auth/callback}")
          String appCallbackUrl) {
    this.clientId = trimToEmpty(clientId);
    this.clientSecret = trimToEmpty(clientSecret);
    this.redirectUri = trimToEmpty(redirectUri);
    this.authorizeUrl = trimToEmpty(authorizeUrl);
    this.tokenUrl = trimToEmpty(tokenUrl);
    this.profileUrl = trimToEmpty(profileUrl);
    this.appCallbackUrl = trimToEmpty(appCallbackUrl);
  }

  public boolean isConfigured() {
    return !clientId.isEmpty()
        && !clientSecret.isEmpty()
        && !redirectUri.isEmpty()
        && !authorizeUrl.isEmpty()
        && !tokenUrl.isEmpty()
        && !profileUrl.isEmpty();
  }

  public String clientId() {
    return clientId;
  }

  public String clientSecret() {
    return clientSecret;
  }

  public String redirectUri() {
    return redirectUri;
  }

  public String authorizeUrl() {
    return authorizeUrl;
  }

  public String tokenUrl() {
    return tokenUrl;
  }

  public String profileUrl() {
    return profileUrl;
  }

  public String appCallbackUrl() {
    return appCallbackUrl;
  }

  private static String trimToEmpty(String value) {
    return value == null ? "" : value.trim();
  }
}
