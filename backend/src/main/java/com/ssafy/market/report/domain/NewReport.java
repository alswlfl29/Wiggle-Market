package com.ssafy.market.report.domain;

public class NewReport {

  private Long id;
  private final long reporterId;
  private final long tradePostId;
  private final Long conversationId;
  private final long reportedMemberId;
  private final String reasonCode;
  private final String body;

  public NewReport(
      long reporterId,
      long tradePostId,
      Long conversationId,
      long reportedMemberId,
      String reasonCode,
      String body) {
    this.reporterId = reporterId;
    this.tradePostId = tradePostId;
    this.conversationId = conversationId;
    this.reportedMemberId = reportedMemberId;
    this.reasonCode = reasonCode;
    this.body = body;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getReporterId() {
    return reporterId;
  }

  public long getTradePostId() {
    return tradePostId;
  }

  public Long getConversationId() {
    return conversationId;
  }

  public long getReportedMemberId() {
    return reportedMemberId;
  }

  public String getReasonCode() {
    return reasonCode;
  }

  public String getBody() {
    return body;
  }
}
