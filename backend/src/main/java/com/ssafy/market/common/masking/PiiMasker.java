package com.ssafy.market.common.masking;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PiiMasker {

  private static final Pattern BIRTH_DATE_PATTERN = Pattern.compile("^(\\d{4})-\\d{2}-\\d{2}$");
  private static final Pattern ROAD_SUFFIX_PATTERN = Pattern.compile(".*(?:대로|로|길)$");

  private PiiMasker() {}

  public static String maskName(String name) {
    if (name == null) {
      return null;
    }
    String trimmed = name.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    int length = trimmed.codePointCount(0, trimmed.length());
    if (length == 1) {
      return "*";
    }
    if (length == 2) {
      int secondIndex = trimmed.offsetByCodePoints(0, 1);
      return trimmed.substring(0, secondIndex) + "*";
    }
    int firstEnd = trimmed.offsetByCodePoints(0, 1);
    int lastStart = trimmed.offsetByCodePoints(0, length - 1);
    return trimmed.substring(0, firstEnd) + "*".repeat(length - 2) + trimmed.substring(lastStart);
  }

  public static String maskPhone(String phone) {
    if (phone == null) {
      return null;
    }
    String digits = phone.replaceAll("\\D", "");
    if (digits.isEmpty()) {
      return null;
    }
    int len = digits.length();
    if (len == 11) {
      return digits.substring(0, 3) + "-****-" + digits.substring(7);
    }
    if (len == 10) {
      if (digits.startsWith("02")) {
        return "02-****-" + digits.substring(6);
      }
      return digits.substring(0, 3) + "-***-" + digits.substring(6);
    }
    if (len == 9) {
      if (digits.startsWith("02")) {
        return "02-***-" + digits.substring(5);
      }
      return digits.substring(0, 3) + "-**-" + digits.substring(5);
    }
    if (len >= 5) {
      return digits.substring(0, 2) + "****" + digits.substring(len - 2);
    }
    return "*".repeat(len);
  }

  public static String maskEmail(String email) {
    if (email == null) {
      return null;
    }
    String trimmed = email.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    int atIndex = trimmed.indexOf('@');
    if (atIndex <= 0 || atIndex == trimmed.length() - 1) {
      return "***";
    }
    String local = trimmed.substring(0, atIndex);
    String domain = trimmed.substring(atIndex + 1);
    if (local.length() == 1) {
      return "*@" + domain;
    }
    if (local.length() == 2) {
      return local.charAt(0) + "*@" + domain;
    }
    return local.substring(0, 2) + "*".repeat(local.length() - 2) + "@" + domain;
  }

  public static String maskBirthDate(String birthDate) {
    if (birthDate == null) {
      return null;
    }
    String trimmed = birthDate.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    Matcher matcher = BIRTH_DATE_PATTERN.matcher(trimmed);
    if (matcher.matches()) {
      return matcher.group(1) + "-**-**";
    }
    return "****-**-**";
  }

  public static String maskBirthDate(LocalDate birthDate) {
    if (birthDate == null) {
      return null;
    }
    return String.format("%04d-**-**", birthDate.getYear());
  }

  public static String maskRoadAddress(String roadAddress) {
    if (roadAddress == null) {
      return null;
    }
    String trimmed = roadAddress.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    String[] tokens = trimmed.split("\\s+");
    if (tokens.length == 1) {
      return "***";
    }
    int roadTokenIndex = -1;
    for (int i = 0; i < tokens.length; i++) {
      if (ROAD_SUFFIX_PATTERN.matcher(tokens[i]).matches()) {
        roadTokenIndex = i;
      }
    }
    if (roadTokenIndex >= 0) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i <= roadTokenIndex; i++) {
        if (i > 0) {
          sb.append(' ');
        }
        sb.append(tokens[i]);
      }
      return sb.append(" ***").toString();
    }
    int keepCount = Math.min(2, tokens.length - 1);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < keepCount; i++) {
      if (i > 0) {
        sb.append(' ');
      }
      sb.append(tokens[i]);
    }
    return sb.append(" ***").toString();
  }

  public static String maskDetailAddress(String detailAddress) {
    if (detailAddress == null || detailAddress.isBlank()) {
      return null;
    }
    return "***";
  }
}
