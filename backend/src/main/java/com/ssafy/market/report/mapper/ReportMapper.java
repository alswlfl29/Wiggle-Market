package com.ssafy.market.report.mapper;

import com.ssafy.market.report.domain.MyReportRecord;
import com.ssafy.market.report.domain.NewReport;
import com.ssafy.market.report.domain.ReportConversationContext;
import com.ssafy.market.report.domain.ReportTradePostContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportMapper {

  Optional<ReportTradePostContext> findTradePostContext(@Param("postId") long postId);

  Optional<ReportConversationContext> findConversationContext(
      @Param("conversationId") long conversationId);

  boolean existsDuplicateReport(
      @Param("reporterId") long reporterId,
      @Param("tradePostId") long tradePostId,
      @Param("reportedMemberId") long reportedMemberId);

  int insertReport(NewReport newReport);

  Optional<LocalDateTime> findReportCreatedAt(@Param("reportId") long reportId);

  List<MyReportRecord> findMyReports(
      @Param("reporterId") long reporterId,
      @Param("fetchLimit") int fetchLimit,
      @Param("offset") int offset);

  Optional<MyReportRecord> findMyReportById(
      @Param("reportId") long reportId, @Param("reporterId") long reporterId);
}
