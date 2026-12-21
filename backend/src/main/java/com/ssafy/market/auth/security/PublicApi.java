package com.ssafy.market.auth.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface PublicApi {
  /** 공개 API 중 유효한 인증 쿠키가 있을 때만 선택적으로 회원 문맥을 해석한다. */
  boolean optionalAuth() default false;
}
