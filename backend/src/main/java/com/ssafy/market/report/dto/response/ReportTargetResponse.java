package com.ssafy.market.report.dto.response;

public record ReportTargetResponse(String type, String id, String title) {

  public static final String TYPE_TRADE_POST = "TRADE_POST";
}
