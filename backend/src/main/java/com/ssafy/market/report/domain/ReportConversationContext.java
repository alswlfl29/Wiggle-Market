package com.ssafy.market.report.domain;

public record ReportConversationContext(
    long conversationId, long postId, long postAuthorId, long requesterId) {

  public boolean isParticipant(long memberId) {
    return postAuthorId == memberId || requesterId == memberId;
  }

  public long resolveCounterpartyId(long reporterId) {
    return postAuthorId == reporterId ? requesterId : postAuthorId;
  }
}
