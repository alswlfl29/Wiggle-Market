package com.ssafy.market.trade.service;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.trade.domain.TradeDetailRow;
import com.ssafy.market.trade.domain.TradeImageRow;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.dto.response.TradeDetailResponse;
import com.ssafy.market.trade.dto.response.TradeDetailViewerResponse;
import com.ssafy.market.trade.dto.response.TradeMemberResponse;
import com.ssafy.market.trade.mapper.TradeDetailMapper;
import java.time.ZoneOffset;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class TradeDetailService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");

  private final TradeDetailMapper tradeDetailMapper;
  private final RegionService regionService;

  /** TRADE-02: 공개 개인 거래 글 상세 조회. 삭제된 글은 404를 반환하며 예약 상대 신원은 노출하지 않는다. */
  public TradeDetailResponse getTradeDetail(String rawPostId, AuthenticatedMember member) {
    long postId = parsePositivePostId(rawPostId);

    TradeDetailRow detail;
    List<TradeImageRow> imageRows;
    try {
      detail =
          tradeDetailMapper
              .findPublicTradeDetailById(postId)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
      imageRows = tradeDetailMapper.findTradePostImages(postId);
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "개인 거래 글 상세 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    RegionResponse region = regionService.findRegionResponseById(detail.regionId());
    List<FileSummaryResponse> images =
        imageRows.stream()
            .map(row ->
                FileSummaryResponse.of(
                    row.fileId(), row.purpose(), row.mimeType(), row.byteSize(), row.createdAt()))
            .toList();
    FileSummaryResponse representativeImage = images.isEmpty() ? null : images.getFirst();

    TradeMemberResponse author =
        new TradeMemberResponse(Long.toString(detail.authorId()), detail.authorNickname());
    TradeDetailViewerResponse viewer = resolveViewer(detail, member);

    return new TradeDetailResponse(
        Long.toString(detail.id()),
        detail.title(),
        detail.tradeType().name(),
        detail.price(),
        detail.status().name(),
        region,
        Long.toString(detail.categoryId()),
        representativeImage,
        ServerTime.format(detail.createdAt().toInstant(ZoneOffset.UTC)),
        ServerTime.format(detail.updatedAt().toInstant(ZoneOffset.UTC)),
        detail.body(),
        detail.meetingPlace(),
        images,
        author,
        viewer);
  }

  private TradeDetailViewerResponse resolveViewer(
      TradeDetailRow detail, AuthenticatedMember member) {
    if (member == null || member.role() != MemberRole.MEMBER) {
      return new TradeDetailViewerResponse(false, false, false, false);
    }
    if (member.id() == detail.authorId()) {
      boolean editable = detail.status() == TradeStatus.AVAILABLE;
      return new TradeDetailViewerResponse(true, editable, editable, false);
    }
    boolean canMessage = detail.status() != TradeStatus.COMPLETED;
    return new TradeDetailViewerResponse(false, false, false, canMessage);
  }

  private long parsePositivePostId(String rawPostId) {
    if (rawPostId == null || rawPostId.isBlank()) {
      throw invalidPostId("post_id를 입력해 주세요.");
    }
    String trimmed = rawPostId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw invalidPostId("양의 정수 ID를 입력해 주세요.");
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw invalidPostId("허용 범위를 벗어난 ID입니다.");
    }
  }

  private ApiException invalidPostId(String message) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem("post_id", "INVALID_FORMAT", message)));
  }
}
