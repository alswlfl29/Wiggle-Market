package com.ssafy.market.auth.oauth;

import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.common.crypto.PiiNormalizer;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import java.net.URI;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("!bootstrap")
public class HttpNaverOAuthClient implements NaverOAuthClient {

  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  private final NaverOAuthProperties properties;
  private final RestClient restClient;
  private final JsonMapper jsonMapper;

  public HttpNaverOAuthClient(NaverOAuthProperties properties, JsonMapper jsonMapper) {
    this.properties = properties;
    this.jsonMapper = jsonMapper;
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(TIMEOUT);
    requestFactory.setReadTimeout(TIMEOUT);
    this.restClient = RestClient.builder().requestFactory(requestFactory).build();
  }

  @Override
  public boolean isConfigured() {
    return properties.isConfigured();
  }

  @Override
  public URI buildAuthorizeUri(String state) {
    if (!isConfigured()) {
      throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
    }
    return UriComponentsBuilder.fromUriString(properties.authorizeUrl())
        .queryParam("response_type", "code")
        .queryParam("client_id", properties.clientId())
        .queryParam("redirect_uri", properties.redirectUri())
        .queryParam("state", state)
        .encode()
        .build()
        .toUri();
  }

  @Override
  public NaverUserProfile fetchProfile(String authorizationCode, String state) {
    if (!isConfigured()) {
      throw new NaverOAuthException("OAUTH_PROVIDER_UNAVAILABLE");
    }
    String accessToken = requestAccessToken(authorizationCode, state);
    return requestUserProfile(accessToken);
  }

  private String requestAccessToken(String authorizationCode, String state) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "authorization_code");
    form.add("client_id", properties.clientId());
    form.add("client_secret", properties.clientSecret());
    form.add("code", authorizationCode);
    form.add("state", state);

    String rawBody;
    try {
      rawBody =
          restClient
              .post()
              .uri(properties.tokenUrl())
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .accept(MediaType.APPLICATION_JSON)
              .body(form)
              .retrieve()
              .body(String.class);
    } catch (RestClientException ex) {
      throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    }
    if (rawBody == null || rawBody.isBlank()) {
      throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    }
    try {
      JsonNode root = jsonMapper.readTree(rawBody);
      if (root.hasNonNull("error") && !root.get("error").asString("").isBlank()) {
        throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
      }
      String accessToken = PiiNormalizer.normalizeText(root.path("access_token").asString(null));
      if (accessToken == null) {
        throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
      }
      return accessToken;
    } catch (JacksonException ex) {
      throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    }
  }

  private NaverUserProfile requestUserProfile(String accessToken) {
    String rawBody;
    try {
      rawBody =
          restClient
              .get()
              .uri(properties.profileUrl())
              .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
              .accept(MediaType.APPLICATION_JSON)
              .retrieve()
              .body(String.class);
    } catch (RestClientException ex) {
      throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    }
    if (rawBody == null || rawBody.isBlank()) {
      throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    }
    try {
      JsonNode root = jsonMapper.readTree(rawBody);
      if (!"00".equals(root.path("resultcode").asString(null))) {
        throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
      }
      JsonNode profile = root.path("response");
      String subject = PiiNormalizer.normalizeText(profile.path("id").asString(null));
      if (subject == null || subject.length() > 255) {
        throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
      }
      String name = PiiNormalizer.normalizeText(profile.path("name").asString(null));
      String email = PiiNormalizer.normalizeText(profile.path("email").asString(null));
      String phone = normalizeNaverPhone(profile.path("mobile").asString(null));
      String profileImageUrl = normalizeHttpsUrl(profile.path("profile_image").asString(null));
      return new NaverUserProfile(subject, name, email, phone, profileImageUrl);
    } catch (JacksonException ex) {
      throw new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    }
  }

  private static String normalizeNaverPhone(String rawMobile) {
    String normalized = PiiNormalizer.normalizePhone(rawMobile);
    if (normalized == null || !normalized.matches("\\d{9,11}")) {
      return null;
    }
    return normalized;
  }

  private static String normalizeHttpsUrl(String rawUrl) {
    String normalized = PiiNormalizer.normalizeText(rawUrl);
    if (normalized == null || !normalized.startsWith("https://")) {
      return null;
    }
    return normalized;
  }
}
