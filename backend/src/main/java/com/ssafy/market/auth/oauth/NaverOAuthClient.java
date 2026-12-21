package com.ssafy.market.auth.oauth;

import com.ssafy.market.auth.domain.NaverUserProfile;
import java.net.URI;

public interface NaverOAuthClient {

  boolean isConfigured();

  URI buildAuthorizeUri(String state);

  NaverUserProfile fetchProfile(String authorizationCode, String state);
}
