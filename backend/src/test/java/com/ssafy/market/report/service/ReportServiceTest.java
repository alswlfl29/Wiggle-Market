package com.ssafy.market.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorCode;
import com.ssafy.market.report.domain.MyReportRecord;
import com.ssafy.market.report.domain.NewReport;
import com.ssafy.market.report.domain.ReportConversationContext;
import com.ssafy.market.report.domain.ReportTradePostContext;
import com.ssafy.market.report.dto.request.CreateReportRequest;
import com.ssafy.market.report.dto.response.CreateReportResponse;
import com.ssafy.market.report.dto.response.MyReportResponse;
import com.ssafy.market.report.error.ReportErrorCode;
import com.ssafy.market.report.mapper.ReportMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

  private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 22, 1, 0, 0);
  private static final String CREATED_AT_UTC = "2026-12-22T01:00:00.000000Z";

  @Mock private ReportMapper reportMapper;
  @InjectMocks private ReportService reportService;

  @Test
  void createReportDirectlyForTradePostSucceedsWithUtcTimestamp() {
    when(reportMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new ReportTradePostContext(101L, 7L, null)));
    when(reportMapper.existsDuplicateReport(8L, 101L, 7L)).thenReturn(false);
    when(reportMapper.insertReport(any(NewReport.class)))
        .thenAnswer(inv -> {
          NewReport report = inv.getArgument(0);
          report.setId(901L);
          return 1;
        });
    when(reportMapper.findReportCreatedAt(901L)).thenReturn(Optional.of(CREATED_AT));

    CreateReportResponse response =
        reportService.createReport(
            8L, new CreateReportRequest("101", null, "CONDITION_MISMATCH", "  상품 상태가 다릅니다.  "));

    assertThat(response.id()).isEqualTo("901");
    assertThat(response.createdAt()).isEqualTo(CREATED_AT_UTC);
    verify(reportMapper)
        .insertReport(
            argThat(report ->
                report.getReporterId() == 8L
                    && report.getTradePostId() == 101L
                    && report.getConversationId() == null
                    && report.getReportedMemberId() == 7L
                    && "CONDITION_MISMATCH".equals(report.getReasonCode())
                    && "상품 상태가 다릅니다.".equals(report.getBody())));
  }

  @Test
  void createReportViaConversationSucceedsInBothDirections() {
    ReportConversationContext context = new ReportConversationContext(401L, 101L, 7L, 8L);
    when(reportMapper.findConversationContext(401L)).thenReturn(Optional.of(context));
    when(reportMapper.existsDuplicateReport(8L, 101L, 7L)).thenReturn(false);
    when(reportMapper.existsDuplicateReport(7L, 101L, 8L)).thenReturn(false);
    when(reportMapper.insertReport(any(NewReport.class)))
        .thenAnswer(inv -> {
          NewReport report = inv.getArgument(0);
          report.setId(report.getReporterId() == 8L ? 901L : 902L);
          return 1;
        });
    when(reportMapper.findReportCreatedAt(901L)).thenReturn(Optional.of(CREATED_AT));
    when(reportMapper.findReportCreatedAt(902L)).thenReturn(Optional.of(CREATED_AT));

    CreateReportResponse requesterReport =
        reportService.createReport(
            8L, new CreateReportRequest("101", "401", "NO_SHOW", "문의자가 작성자를 신고합니다."));
    CreateReportResponse authorReport =
        reportService.createReport(
            7L, new CreateReportRequest(null, "401", "NO_SHOW", "작성자가 문의자를 신고합니다."));

    assertThat(requesterReport.id()).isEqualTo("901");
    assertThat(authorReport.id()).isEqualTo("902");
    verify(reportMapper)
        .insertReport(
            argThat(r ->
                r.getReporterId() == 8L
                    && r.getTradePostId() == 101L
                    && Long.valueOf(401L).equals(r.getConversationId())
                    && r.getReportedMemberId() == 7L));
    verify(reportMapper)
        .insertReport(
            argThat(r ->
                r.getReporterId() == 7L
                    && r.getTradePostId() == 101L
                    && Long.valueOf(401L).equals(r.getConversationId())
                    && r.getReportedMemberId() == 8L));
  }

  @Test
  void createReportAllowsAuthorToReportTwoDifferentRequestersOnSamePost() {
    when(reportMapper.findConversationContext(401L))
        .thenReturn(Optional.of(new ReportConversationContext(401L, 101L, 7L, 8L)));
    when(reportMapper.findConversationContext(402L))
        .thenReturn(Optional.of(new ReportConversationContext(402L, 101L, 7L, 9L)));
    when(reportMapper.existsDuplicateReport(7L, 101L, 8L)).thenReturn(false);
    when(reportMapper.existsDuplicateReport(7L, 101L, 9L)).thenReturn(false);
    when(reportMapper.insertReport(any(NewReport.class)))
        .thenAnswer(inv -> {
          NewReport report = inv.getArgument(0);
          report.setId(report.getReportedMemberId() == 8L ? 901L : 902L);
          return 1;
        });
    when(reportMapper.findReportCreatedAt(901L)).thenReturn(Optional.of(CREATED_AT));
    when(reportMapper.findReportCreatedAt(902L)).thenReturn(Optional.of(CREATED_AT));

    CreateReportResponse first =
        reportService.createReport(
            7L, new CreateReportRequest("101", "401", "NO_SHOW", "첫 번째 문의자"));
    CreateReportResponse second =
        reportService.createReport(
            7L, new CreateReportRequest("101", "402", "NO_SHOW", "두 번째 문의자"));

    assertThat(first.id()).isEqualTo("901");
    assertThat(second.id()).isEqualTo("902");
  }

  @Test
  void createReportRejectsOwnTradePostWithForbidden() {
    when(reportMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new ReportTradePostContext(101L, 7L, null)));

    assertErrorCode(
        () ->
            reportService.createReport(
                7L, new CreateReportRequest("101", null, "OTHER", "본인 글 신고")),
        ReportErrorCode.OWN_REPORT_TARGET);
    verify(reportMapper, never()).insertReport(any());
  }

  @Test
  void createReportRejectsMissingOrSoftDeletedTradePostWithNotFound() {
    when(reportMapper.findTradePostContext(999L)).thenReturn(Optional.empty());
    when(reportMapper.findTradePostContext(102L))
        .thenReturn(Optional.of(new ReportTradePostContext(102L, 7L, CREATED_AT)));

    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest("999", null, "OTHER", "존재하지 않는 글")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertErrorCode(
        () ->
            reportService.createReport(8L, new CreateReportRequest("102", null, "OTHER", "삭제된 글")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(reportMapper, never()).insertReport(any());
  }

  @Test
  void createReportRejectsMissingOrNonParticipantConversationWithNotFound() {
    when(reportMapper.findConversationContext(999L)).thenReturn(Optional.empty());
    when(reportMapper.findConversationContext(401L))
        .thenReturn(Optional.of(new ReportConversationContext(401L, 101L, 7L, 8L)));

    assertErrorCode(
        () ->
            reportService.createReport(
                99L, new CreateReportRequest(null, "999", "NO_SHOW", "미존재 대화")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertErrorCode(
        () ->
            reportService.createReport(
                99L, new CreateReportRequest("101", "401", "NO_SHOW", "타인 대화")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(reportMapper, never()).insertReport(any());
  }

  @Test
  void createReportRejectsMismatchedTradePostAndConversationAfterParticipantCheck() {
    when(reportMapper.findConversationContext(401L))
        .thenReturn(Optional.of(new ReportConversationContext(401L, 101L, 7L, 8L)));

    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest("999", "401", "NO_SHOW", "글과 대화가 불일치")),
        CommonErrorCode.INVALID_INPUT);
    assertErrorCode(
        () ->
            reportService.createReport(
                99L, new CreateReportRequest("999", "401", "NO_SHOW", "비참여자는 불일치보다 404 우선")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    verify(reportMapper, never()).insertReport(any());
  }

  @Test
  void createReportRejectsMissingTargetAndInvalidBodyLengthAndAcceptsBoundary2000() {
    assertErrorCode(
        () -> reportService.createReport(8L, new CreateReportRequest(null, null, "OTHER", "대상 누락")),
        CommonErrorCode.INVALID_INPUT);
    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest("101", null, "OTHER", "가".repeat(2001))),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(reportMapper);

    when(reportMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new ReportTradePostContext(101L, 7L, null)));
    when(reportMapper.existsDuplicateReport(8L, 101L, 7L)).thenReturn(false);
    when(reportMapper.insertReport(any(NewReport.class)))
        .thenAnswer(inv -> {
          NewReport report = inv.getArgument(0);
          report.setId(905L);
          return 1;
        });
    when(reportMapper.findReportCreatedAt(905L)).thenReturn(Optional.of(CREATED_AT));

    CreateReportResponse response =
        reportService.createReport(
            8L, new CreateReportRequest("101", null, "OTHER", "가".repeat(2000)));
    assertThat(response.id()).isEqualTo("905");
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "01", "abc", "9223372036854775808"})
  void createReportRejectsInvalidIdFormats(String invalidId) {
    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest(invalidId, null, "OTHER", "신고 내용")),
        CommonErrorCode.INVALID_INPUT);
    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest(null, invalidId, "OTHER", "신고 내용")),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(reportMapper);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "UNKNOWN_REASON"})
  void createReportRejectsInvalidReasonCode(String reasonCode) {
    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest("101", null, reasonCode, "신고 내용")),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(reportMapper);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t\n"})
  void createReportRejectsBlankBody(String body) {
    assertErrorCode(
        () -> reportService.createReport(8L, new CreateReportRequest("101", null, "OTHER", body)),
        CommonErrorCode.INVALID_INPUT);
    verifyNoInteractions(reportMapper);
  }

  @Test
  void createReportRejectsDuplicateFromPrecheckAndDuplicateKeyException() {
    when(reportMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new ReportTradePostContext(101L, 7L, null)));
    when(reportMapper.existsDuplicateReport(8L, 101L, 7L)).thenReturn(true);

    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest("101", null, "OTHER", "중복 사전 감지")),
        ReportErrorCode.DUPLICATE_REPORT);
    verify(reportMapper, never()).insertReport(any());

    when(reportMapper.existsDuplicateReport(8L, 101L, 7L)).thenReturn(false);
    when(reportMapper.insertReport(any(NewReport.class)))
        .thenThrow(new DuplicateKeyException("uk_reports_reporter_post_reported"));

    assertErrorCode(
        () ->
            reportService.createReport(
                8L, new CreateReportRequest("101", null, "OTHER", "동시성 중복 감지")),
        ReportErrorCode.DUPLICATE_REPORT);
  }

  @Test
  void getMyReportsPaginatesWithHasNextAndValidatesPageAndSize() {
    MyReportRecord first =
        new MyReportRecord(902L, 101L, "유모차 판매", 401L, "NO_SHOW", "노쇼 신고", CREATED_AT);
    MyReportRecord second =
        new MyReportRecord(901L, 100L, "아기띠 판매", null, "OTHER", "기타 신고", CREATED_AT);
    when(reportMapper.findMyReports(8L, 2, 0)).thenReturn(List.of(first, second));

    var pageWithNext = reportService.getMyReports(8L, 1, 1);
    assertThat(pageWithNext.hasNext()).isTrue();
    assertThat(pageWithNext.items()).hasSize(1);
    assertThat(pageWithNext.items().getFirst().id()).isEqualTo("902");
    assertThat(pageWithNext.items().getFirst().createdAt()).isEqualTo(CREATED_AT_UTC);

    when(reportMapper.findMyReports(8L, 21, 0)).thenReturn(List.of(first));
    var lastPage = reportService.getMyReports(8L, null, null);
    assertThat(lastPage.hasNext()).isFalse();
    assertThat(lastPage.page()).isEqualTo(1);
    assertThat(lastPage.size()).isEqualTo(20);

    assertErrorCode(() -> reportService.getMyReports(8L, 0, 20), CommonErrorCode.INVALID_INPUT);
    assertErrorCode(() -> reportService.getMyReports(8L, 1, 0), CommonErrorCode.INVALID_INPUT);
    assertErrorCode(() -> reportService.getMyReports(8L, 1, 101), CommonErrorCode.INVALID_INPUT);
  }

  @Test
  void getMyReportDetailReturnsRecordAndRejectsMissingOrOtherMembersReport() {
    MyReportRecord record =
        new MyReportRecord(901L, 101L, "유모차 판매", 401L, "ADVANCE_PAYMENT", "선입금 요구", CREATED_AT);
    when(reportMapper.findMyReportById(901L, 8L)).thenReturn(Optional.of(record));
    when(reportMapper.findMyReportById(901L, 99L)).thenReturn(Optional.empty());

    MyReportResponse detail = reportService.getMyReportDetail(8L, "901");
    assertThat(detail.id()).isEqualTo("901");
    assertThat(detail.target().type()).isEqualTo("TRADE_POST");
    assertThat(detail.target().id()).isEqualTo("101");
    assertThat(detail.target().title()).isEqualTo("유모차 판매");
    assertThat(detail.conversationId()).isEqualTo("401");
    assertThat(detail.reasonCode()).isEqualTo("ADVANCE_PAYMENT");
    assertThat(detail.createdAt()).isEqualTo(CREATED_AT_UTC);

    assertErrorCode(
        () -> reportService.getMyReportDetail(99L, "901"), CommonErrorCode.RESOURCE_NOT_FOUND);
    assertErrorCode(
        () -> reportService.getMyReportDetail(8L, "invalid"), CommonErrorCode.INVALID_INPUT);
  }

  private void assertErrorCode(Runnable action, ErrorCode expected) {
    assertThatThrownBy(action::run)
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).errorCode()).isEqualTo(expected));
  }
}
