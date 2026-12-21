package com.ssafy.market.auth.service;

import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AuthReturnToValidator {

  private static final int MAX_LENGTH = 512;

  public String validateOrNull(String rawReturnTo) {
    if (rawReturnTo == null || rawReturnTo.isBlank()) {
      return null;
    }
    String trimmed = rawReturnTo.trim();
    if (!isSafeRelativePath(trimmed)) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("return_to", "INVALID_VALUE", "허용된 내부 경로만 지정할 수 있습니다.")));
    }
    return trimmed;
  }

  public String resolveForRole(MemberRole role, String requestedReturnTo) {
    String safe =
        (requestedReturnTo != null && isSafeRelativePath(requestedReturnTo))
            ? requestedReturnTo
            : null;
    return switch (role) {
      case MEMBER -> {
        if (safe == null || isRolePrefix(safe, "/seller") || isRolePrefix(safe, "/admin")) {
          yield "/";
        }
        yield safe;
      }
      case SELLER -> {
        if (safe != null && isRolePrefix(safe, "/seller")) {
          yield safe;
        }
        yield "/seller";
      }
      case ADMIN -> {
        if (safe != null && isRolePrefix(safe, "/admin")) {
          yield safe;
        }
        yield "/admin";
      }
    };
  }

  public String resolveForSignup(String requestedReturnTo) {
    if (requestedReturnTo != null && isSafeRelativePath(requestedReturnTo)) {
      return requestedReturnTo;
    }
    return "/";
  }

  private boolean isSafeRelativePath(String candidate) {
    if (candidate.isEmpty() || candidate.length() > MAX_LENGTH) {
      return false;
    }
    if (!candidate.startsWith("/") || candidate.startsWith("//")) {
      return false;
    }
    for (int i = 0; i < candidate.length(); i++) {
      char ch = candidate.charAt(i);
      if (ch <= 0x1F || ch == 0x7F || ch == '\\') {
        return false;
      }
    }
    int queryOrFragment = findQueryOrFragmentIndex(candidate);
    String pathOnly = queryOrFragment >= 0 ? candidate.substring(0, queryOrFragment) : candidate;
    return !pathOnly.contains("://") && !pathOnly.contains(":");
  }

  private int findQueryOrFragmentIndex(String candidate) {
    int q = candidate.indexOf('?');
    int h = candidate.indexOf('#');
    if (q < 0) {
      return h;
    }
    if (h < 0) {
      return q;
    }
    return Math.min(q, h);
  }

  private boolean isRolePrefix(String path, String prefix) {
    return path.equals(prefix)
        || path.startsWith(prefix + "/")
        || path.startsWith(prefix + "?")
        || path.startsWith(prefix + "#");
  }
}
