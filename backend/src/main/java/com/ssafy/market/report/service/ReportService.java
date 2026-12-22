package com.ssafy.market.report.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.report.domain.MyReportRecord;
import com.ssafy.market.report.domain.NewReport;
import com.ssafy.market.report.domain.ReportConversationContext;
import com.ssafy.market.report.domain.ReportReasonCode;
import com.ssafy.market.report.domain.ReportTradePostContext;
import com.ssafy.market.report.dto.request.CreateReportRequest;
import com.ssafy.market.report.dto.response.CreateReportResponse;
import com.ssafy.market.report.dto.response.MyReportResponse;
import com.ssafy.market.report.dto.response.ReportTargetResponse;
import com.ssafy.market.report.error.ReportErrorCode;
import com.ssafy.market.report.mapper.ReportMapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ReportService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final int DEFAULT_PAGE = 1;
  private static final int DEFAULT_SIZE = 20;
  private static final int MAX_SIZE = 100;
  private static final int MAX_BODY_LENGTH = 2000;

  private final ReportMapper reportMapper;

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public CreateReportResponse createReport(long reporterId, CreateReportRequest request) {
    if (request == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "신고 요청 본문을 입력해 주세요.");
    }

    List<FieldErrorItem> fieldErrors = new ArrayList<>();
    Long tradePostId = parseOptionalPositiveId(request.tradePostId(), "trade_post_id", fieldErrors);
    Long conversationId =
        parseOptionalPositiveId(request.conversationId(), "conversation_id", fieldErrors);

    if (request.tradePostId() == null && request.conversationId() == null) {
      fieldErrors.add(new FieldErrorItem("trade_post_id", "REQUIRED", "신고할 거래글 또는 대화를 선택해 주세요."));
    }

    Optional<ReportReasonCode> parsedReason = ReportReasonCode.fromRaw(request.reasonCode());
    if (parsedReason.isEmpty()) {
      fieldErrors.add(new FieldErrorItem("reason_code", "INVALID_VALUE", "올바른 신고 사유를 선택해 주세요."));
    }

    String normalizedBody = normalizeBody(request.body(), fieldErrors);

    if (!fieldErrors.isEmpty()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          fieldErrors);
    }

    ResolvedReportTarget target = resolveTarget(reporterId, tradePostId, conversationId);

    boolean duplicated;
    try {
      duplicated =
          reportMapper.existsDuplicateReport(
              reporterId, target.tradePostId(), target.reportedMemberId());
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "신고를 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
    if (duplicated) {
      throw new ApiException(ReportErrorCode.DUPLICATE_REPORT);
    }

    NewReport newReport =
        new NewReport(
            reporterId,
            target.tradePostId(),
            target.conversationId(),
            target.reportedMemberId(),
            parsedReason.get().name(),
            normalizedBody);

    try {
      reportMapper.insertReport(newReport);
    } catch (DuplicateKeyException ex) {
      throw new ApiException(ReportErrorCode.DUPLICATE_REPORT);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "신고를 접수할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    LocalDateTime createdAt;
    try {
      createdAt = reportMapper.findReportCreatedAt(newReport.getId()).orElse(null);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "접수된 신고 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    String formattedCreatedAt =
        createdAt != null ? formatUtc(createdAt) : ServerTime.format(Instant.now());
    return new CreateReportResponse(String.valueOf(newReport.getId()), formattedCreatedAt);
  }

  public PageResponse<MyReportResponse> getMyReports(
      long reporterId, Integer rawPage, Integer rawSize) {
    int page = normalizePage(rawPage);
    int size = normalizeSize(rawSize);

    long offsetLong = (long) (page - 1) * size;
    if (offsetLong > Integer.MAX_VALUE) {
      return new PageResponse<>(List.of(), page, size, false);
    }
    int offset = (int) offsetLong;
    int fetchLimit = size + 1;

    List<MyReportRecord> records;
    try {
      records = reportMapper.findMyReports(reporterId, fetchLimit, offset);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "신고 목록을 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    boolean hasNext = records.size() > size;
    List<MyReportRecord> pageRecords = hasNext ? records.subList(0, size) : records;
    List<MyReportResponse> items = pageRecords.stream().map(this::toMyReportResponse).toList();
    return new PageResponse<>(items, page, size, hasNext);
  }

  public MyReportResponse getMyReportDetail(long reporterId, String rawReportId) {
    long reportId = parsePositiveId(rawReportId, "report_id");

    MyReportRecord record;
    try {
      record =
          reportMapper
              .findMyReportById(reportId, reporterId)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    } catch (ApiException ex) {
      throw ex;
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "신고 상세 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    return toMyReportResponse(record);
  }

  private ResolvedReportTarget resolveTarget(
      long reporterId, Long tradePostId, Long conversationId) {
    if (conversationId != null) {
      ReportConversationContext conversation;
      try {
        conversation =
            reportMapper
                .findConversationContext(conversationId)
                .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
      } catch (ApiException ex) {
        throw ex;
      } catch (DataAccessException ex) {
        throw new ApiException(
            CommonErrorCode.SERVICE_UNAVAILABLE, "대화 정보를 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");
      }

      if (!conversation.isParticipant(reporterId)) {
        throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
      }

      if (tradePostId != null && tradePostId.longValue() != conversation.postId()) {
        throw new ApiException(
            CommonErrorCode.INVALID_INPUT,
            CommonErrorCode.INVALID_INPUT.defaultMessage(),
            List.of(new FieldErrorItem("trade_post_id", "MISMATCH", "선택한 대화와 거래글이 일치하지 않습니다.")));
      }

      long reportedMemberId = conversation.resolveCounterpartyId(reporterId);
      if (reportedMemberId == reporterId) {
        throw new ApiException(ReportErrorCode.OWN_REPORT_TARGET);
      }

      return new ResolvedReportTarget(
          conversation.postId(), conversation.conversationId(), reportedMemberId);
    }

    ReportTradePostContext post;
    try {
      post =
          reportMapper
              .findTradePostContext(tradePostId)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    } catch (ApiException ex) {
      throw ex;
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "거래글 정보를 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    if (post.isDeleted()) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }

    if (post.authorId() == reporterId) {
      throw new ApiException(ReportErrorCode.OWN_REPORT_TARGET);
    }

    return new ResolvedReportTarget(post.id(), null, post.authorId());
  }

  private MyReportResponse toMyReportResponse(MyReportRecord record) {
    ReportTargetResponse target = null;
    if (record.tradePostId() != null) {
      target =
          new ReportTargetResponse(
              ReportTargetResponse.TYPE_TRADE_POST,
              String.valueOf(record.tradePostId()),
              record.tradePostTitle());
    }
    return new MyReportResponse(
        String.valueOf(record.id()),
        target,
        record.conversationId() != null ? String.valueOf(record.conversationId()) : null,
        record.reasonCode(),
        record.body(),
        formatUtc(record.createdAt()));
  }

  private Long parseOptionalPositiveId(
      String raw, String fieldName, List<FieldErrorItem> fieldErrors) {
    if (raw == null) {
      return null;
    }
    if (!POSITIVE_ID_PATTERN.matcher(raw).matches()) {
      fieldErrors.add(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요."));
      return null;
    }
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException ex) {
      fieldErrors.add(new FieldErrorItem(fieldName, "OUT_OF_RANGE", "양의 정수 ID 범위를 벗어났습니다."));
      return null;
    }
  }

  private long parsePositiveId(String raw, String fieldName) {
    if (raw == null || !POSITIVE_ID_PATTERN.matcher(raw).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요.")));
    }
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem(fieldName, "OUT_OF_RANGE", "양의 정수 ID 범위를 벗어났습니다.")));
    }
  }

  private String normalizeBody(String rawBody, List<FieldErrorItem> fieldErrors) {
    if (rawBody == null || rawBody.isBlank()) {
      fieldErrors.add(new FieldErrorItem("body", "REQUIRED", "신고 상세 내용을 입력해 주세요."));
      return null;
    }
    String trimmed = rawBody.trim();
    int length = trimmed.codePointCount(0, trimmed.length());
    if (length < 1 || length > MAX_BODY_LENGTH) {
      fieldErrors.add(
          new FieldErrorItem("body", "OUT_OF_RANGE", "신고 상세 내용은 1자 이상 2000자 이하로 입력해 주세요."));
      return null;
    }
    return trimmed;
  }

  private int normalizePage(Integer rawPage) {
    if (rawPage == null) {
      return DEFAULT_PAGE;
    }
    if (rawPage < 1) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("page", "OUT_OF_RANGE", "페이지는 1 이상이어야 합니다.")));
    }
    return rawPage;
  }

  private int normalizeSize(Integer rawSize) {
    if (rawSize == null) {
      return DEFAULT_SIZE;
    }
    if (rawSize < 1 || rawSize > MAX_SIZE) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(new FieldErrorItem("size", "OUT_OF_RANGE", "조회 크기는 1 이상 100 이하여야 합니다.")));
    }
    return rawSize;
  }

  private String formatUtc(LocalDateTime dateTime) {
    if (dateTime == null) {
      return null;
    }
    return ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private record ResolvedReportTarget(
      long tradePostId, Long conversationId, long reportedMemberId) {}
}
