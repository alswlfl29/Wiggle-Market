package com.ssafy.market.trade.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.Region;
import com.ssafy.market.meta.domain.RegionLevel;
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.mapper.CategoryMapper;
import com.ssafy.market.meta.mapper.RegionMapper;
import com.ssafy.market.trade.domain.NewTradePostCommand;
import com.ssafy.market.trade.domain.TradePostImageLink;
import com.ssafy.market.trade.domain.TradePostLockRow;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.domain.UpdateTradePostCommand;
import com.ssafy.market.trade.dto.request.TradePostCreateRequest;
import com.ssafy.market.trade.dto.request.TradePostUpdateRequest;
import com.ssafy.market.trade.dto.response.TradeDetailResponse;
import com.ssafy.market.trade.dto.response.TradeDetailViewerResponse;
import com.ssafy.market.trade.dto.response.TradeMemberResponse;
import com.ssafy.market.trade.error.TradeErrorCode;
import com.ssafy.market.trade.mapper.TradePostMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.DecimalNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.LongNode;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.StringNode;

@ExtendWith(MockitoExtension.class)
class TradePostServiceTest {

  private static final AuthenticatedMember AUTHOR = new AuthenticatedMember(7L, MemberRole.MEMBER);
  private static final AuthenticatedMember OTHER = new AuthenticatedMember(8L, MemberRole.MEMBER);
  private static final Instant NOW = Instant.parse("2026-12-22T07:00:00.123456Z");
  private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

  @Mock private TradePostMapper tradePostMapper;
  @Mock private TradeDetailService tradeDetailService;
  @Mock private CategoryMapper categoryMapper;
  @Mock private RegionMapper regionMapper;
  @Mock private FileMapper fileMapper;

  private TradePostService service;

  @BeforeEach
  void setUp() {
    service =
        new TradePostService(
            tradePostMapper,
            tradeDetailService,
            categoryMapper,
            regionMapper,
            fileMapper,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void createsUsedTradePostAtMaxLengthAndImageBoundaries() {
    String emoji100 = "\uD83D\uDE00".repeat(100);
    String body750 = "가".repeat(750);
    ArrayNode tenImages = JsonNodeFactory.instance.arrayNode();
    List<StoredFileRecord> files =
        java.util.stream.LongStream.rangeClosed(501L, 510L)
            .peek(id -> tenImages.add(Long.toString(id)))
            .mapToObj(id ->
                new StoredFileRecord(
                    id,
                    7L,
                    "TRADE_IMAGE",
                    "2026/12/22/" + id + ".jpg",
                    "image/jpeg",
                    1024L,
                    NOW_UTC))
            .toList();

    TradePostCreateRequest request = new TradePostCreateRequest();
    request.setTradeType("USED");
    request.setTitle("  " + emoji100 + "  ");
    request.setBody(" " + body750 + " ");
    request.setCategoryId(StringNode.valueOf("11"));
    request.setRegionId(StringNode.valueOf("1101"));
    request.setPrice(LongNode.valueOf(9_007_199_254_740_991L));
    request.setMeetingPlace("   ");
    request.setImageIds(tenImages);

    stubCategoryAndRegion(11L, 1101L);
    when(fileMapper.findByIds(anyList())).thenReturn(files);
    doAnswer(
            inv -> {
              NewTradePostCommand cmd = inv.getArgument(0);
              cmd.setId(101L);
              return 1;
            })
        .when(tradePostMapper)
        .insertTradePost(any(NewTradePostCommand.class));
    when(tradeDetailService.getTradeDetail("101", AUTHOR)).thenReturn(sampleDetail("101"));

    TradeDetailResponse response = service.create(AUTHOR, request);

    assertThat(response.id()).isEqualTo("101");
    ArgumentCaptor<NewTradePostCommand> cmdCaptor =
        ArgumentCaptor.forClass(NewTradePostCommand.class);
    verify(tradePostMapper).insertTradePost(cmdCaptor.capture());
    assertThat(cmdCaptor.getValue().getTitle()).isEqualTo(emoji100);
    assertThat(cmdCaptor.getValue().getBody()).isEqualTo(body750);
    assertThat(cmdCaptor.getValue().getPrice()).isEqualTo(9_007_199_254_740_991L);
    assertThat(cmdCaptor.getValue().getMeetingPlace()).isNull();

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<TradePostImageLink>> imgCaptor = ArgumentCaptor.forClass(List.class);
    verify(tradePostMapper).insertTradePostImages(imgCaptor.capture());
    assertThat(imgCaptor.getValue()).hasSize(10);
    assertThat(imgCaptor.getValue().getFirst()).isEqualTo(new TradePostImageLink(101L, 501L, 0));
    assertThat(imgCaptor.getValue().getLast()).isEqualTo(new TradePostImageLink(101L, 510L, 9));
  }

  @Test
  void createsGiveawayPostWithoutImagesWhenImageUploadFailedBeforeSubmit() {
    TradePostCreateRequest request = validCreateRequest();
    request.setTradeType("GIVEAWAY");
    request.setPrice(LongNode.valueOf(0L));
    request.setImageIds(JsonNodeFactory.instance.arrayNode());

    stubCategoryAndRegion(11L, 1101L);
    doAnswer(
            inv -> {
              NewTradePostCommand cmd = inv.getArgument(0);
              cmd.setId(102L);
              return 1;
            })
        .when(tradePostMapper)
        .insertTradePost(any(NewTradePostCommand.class));
    when(tradeDetailService.getTradeDetail("102", AUTHOR)).thenReturn(sampleDetail("102"));

    TradeDetailResponse response = service.create(AUTHOR, request);

    assertThat(response.id()).isEqualTo("102");
    verify(tradePostMapper, never()).insertTradePostImages(anyList());
    verifyNoInteractions(fileMapper);
  }

  @Test
  void rejectsInvalidTextPriceAndImageBoundariesOnCreate() {
    TradePostCreateRequest request = new TradePostCreateRequest();
    request.setTradeType("GIVEAWAY");
    request.setTitle("가".repeat(101));
    request.setBody("나".repeat(751));
    request.setCategoryId(LongNode.valueOf(11L));
    request.setRegionId(StringNode.valueOf("0"));
    request.setPrice(DecimalNode.valueOf(new java.math.BigDecimal("100.5")));
    ArrayNode elevenImages = JsonNodeFactory.instance.arrayNode();
    for (int i = 1; i <= 11; i++) {
      elevenImages.add(Integer.toString(i));
    }
    request.setImageIds(elevenImages);

    assertThatThrownBy(() -> service.create(AUTHOR, request))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting("field")
              .contains("title", "body", "category_id", "region_id", "price", "image_ids");
        });

    verifyNoInteractions(tradePostMapper, categoryMapper, regionMapper, fileMapper);
  }

  @Test
  void rejectsGiveawayWithPositivePriceAndOutOfSafeIntegerRange() {
    TradePostCreateRequest giveawayPositive = validCreateRequest();
    giveawayPositive.setTradeType("GIVEAWAY");
    giveawayPositive.setPrice(LongNode.valueOf(1000L));

    assertThatThrownBy(() -> service.create(AUTHOR, giveawayPositive))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("price");
        });

    TradePostCreateRequest unsafePrice = validCreateRequest();
    unsafePrice.setPrice(LongNode.valueOf(9_007_199_254_740_992L));

    assertThatThrownBy(() -> service.create(AUTHOR, unsafePrice))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("price");
        });
  }

  @Test
  void rejectsTopLevelCategorySidoRegionAndUnownedOrWrongPurposeImages() {
    TradePostCreateRequest topCategoryReq = validCreateRequest();
    when(categoryMapper.findById(11L))
        .thenReturn(Optional.of(new Category(11L, null, "TOY", "완구", 1)));

    assertThatThrownBy(() -> service.create(AUTHOR, topCategoryReq))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID));

    TradePostCreateRequest sidoRegionReq = validCreateRequest();
    when(categoryMapper.findById(11L))
        .thenReturn(Optional.of(new Category(11L, 1L, "BLOCK", "블록", 1)));
    when(regionMapper.findById(1101L))
        .thenReturn(Optional.of(new Region(1101L, null, "11", "서울특별시", RegionLevel.SIDO)));

    assertThatThrownBy(() -> service.create(AUTHOR, sidoRegionReq))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("region_id");
        });

    TradePostCreateRequest wrongOwnerImageReq = validCreateRequest();
    ArrayNode imgs = JsonNodeFactory.instance.arrayNode();
    imgs.add("502");
    wrongOwnerImageReq.setImageIds(imgs);
    stubCategoryAndRegion(11L, 1101L);
    when(fileMapper.findByIds(List.of(502L)))
        .thenReturn(
            List.of(
                new StoredFileRecord(502L, 99L, "TRADE_IMAGE", "k", "image/jpeg", 100L, NOW_UTC)));

    assertThatThrownBy(() -> service.create(AUTHOR, wrongOwnerImageReq))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.FILE_ACCESS_DENIED));

    when(fileMapper.findByIds(List.of(502L)))
        .thenReturn(
            List.of(
                new StoredFileRecord(
                    502L, 7L, "PRODUCT_GALLERY", "k", "image/jpeg", 100L, NOW_UTC)));

    assertThatThrownBy(() -> service.create(AUTHOR, wrongOwnerImageReq))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.FILE_ACCESS_DENIED));
  }

  @Test
  void updatesOwnAvailablePostPreservingExistingImagesWhenImageIdsOmitted() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradePostMapper.updateTradePost(any(UpdateTradePostCommand.class))).thenReturn(1);
    when(tradeDetailService.getTradeDetail("101", AUTHOR)).thenReturn(sampleDetail("101"));

    TradePostUpdateRequest patch = new TradePostUpdateRequest();
    patch.setPrice(LongNode.valueOf(25000L));
    patch.setMeetingPlace(null);

    TradeDetailResponse updated = service.update(AUTHOR, "101", patch);

    assertThat(updated.id()).isEqualTo("101");
    ArgumentCaptor<UpdateTradePostCommand> captor =
        ArgumentCaptor.forClass(UpdateTradePostCommand.class);
    verify(tradePostMapper).updateTradePost(captor.capture());
    assertThat(captor.getValue().price()).isEqualTo(25000L);
    assertThat(captor.getValue().meetingPlace()).isNull();
    verify(tradePostMapper, never()).deleteTradePostImages(101L);
    verify(tradePostMapper, never()).insertTradePostImages(anyList());
  }

  @Test
  void rejectsUpdateWhenPostReservedCompletedDeletedOrOwnedByOther() {
    TradePostUpdateRequest patch = new TradePostUpdateRequest();
    patch.setTitle("가격 내립니다");

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.RESERVED, null)));
    assertThatThrownBy(() -> service.update(AUTHOR, "101", patch))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(TradeErrorCode.TRADE_NOT_EDITABLE));

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.COMPLETED, null)));
    assertThatThrownBy(() -> service.update(AUTHOR, "101", patch))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(TradeErrorCode.TRADE_NOT_EDITABLE));

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.AVAILABLE, NOW_UTC)));
    assertThatThrownBy(() -> service.update(AUTHOR, "101", patch))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.AVAILABLE, null)));
    assertThatThrownBy(() -> service.update(OTHER, "101", patch))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));

    verify(tradePostMapper, never()).updateTradePost(any());
  }

  @Test
  void rejectsUpdateSwitchingUsedToGiveawayWithoutSettingPriceZeroAndExplicitNullRequiredFields() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.AVAILABLE, null)));

    TradePostUpdateRequest switchTypeOnly = new TradePostUpdateRequest();
    switchTypeOnly.setTradeType("GIVEAWAY");
    assertThatThrownBy(() -> service.update(AUTHOR, "101", switchTypeOnly))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("price");
        });

    TradePostUpdateRequest nullRequired = new TradePostUpdateRequest();
    nullRequired.setBody(null);
    nullRequired.setRegionId(NullNode.getInstance());
    assertThatThrownBy(() -> service.update(AUTHOR, "101", nullRequired))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("body", "region_id");
        });
  }

  @Test
  void softDeletesAvailablePostIsIdempotentOnRepeatAndRejectsReservedCompletedOrOther() {
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(lockedRow(101L, 7L, TradeStatus.AVAILABLE, null)));
    when(tradePostMapper.softDeleteTradePost(101L, NOW_UTC)).thenReturn(1);

    service.delete(AUTHOR, "101");

    verify(tradePostMapper).softDeleteTradePost(101L, NOW_UTC);
    verify(tradePostMapper, never()).deleteTradePostImages(101L);

    when(tradePostMapper.lockTradePostById(102L))
        .thenReturn(Optional.of(lockedRow(102L, 7L, TradeStatus.AVAILABLE, NOW_UTC)));
    service.delete(AUTHOR, "102");
    verify(tradePostMapper, never()).softDeleteTradePost(eq(102L), any());

    when(tradePostMapper.lockTradePostById(103L))
        .thenReturn(Optional.of(lockedRow(103L, 7L, TradeStatus.RESERVED, null)));
    assertThatThrownBy(() -> service.delete(AUTHOR, "103"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(TradeErrorCode.TRADE_NOT_EDITABLE));

    when(tradePostMapper.lockTradePostById(104L))
        .thenReturn(Optional.of(lockedRow(104L, 7L, TradeStatus.AVAILABLE, null)));
    assertThatThrownBy(() -> service.delete(OTHER, "104"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
  }

  private void stubCategoryAndRegion(long categoryId, long regionId) {
    when(categoryMapper.findById(categoryId))
        .thenReturn(Optional.of(new Category(categoryId, 1L, "BLOCK", "블록", 1)));
    when(regionMapper.findById(regionId))
        .thenReturn(Optional.of(new Region(regionId, 110L, "1168010100", "역삼동", RegionLevel.DONG)));
  }

  private TradePostCreateRequest validCreateRequest() {
    TradePostCreateRequest request = new TradePostCreateRequest();
    request.setTradeType("USED");
    request.setTitle("유아 원목 블록 판매합니다");
    request.setBody("사용 기간 3개월이며 보관 상태가 좋습니다.");
    request.setCategoryId(StringNode.valueOf("11"));
    request.setRegionId(StringNode.valueOf("1101"));
    request.setPrice(LongNode.valueOf(30000L));
    request.setMeetingPlace("역삼역 3번 출구 앞");
    return request;
  }

  private TradePostLockRow lockedRow(
      long postId, long authorId, TradeStatus status, LocalDateTime deletedAt) {
    return new TradePostLockRow(
        postId,
        authorId,
        11L,
        1101L,
        TradeType.USED,
        "유아 원목 블록 판매합니다",
        "사용 기간 3개월이며 보관 상태가 좋습니다.",
        30000L,
        "역삼역 3번 출구 앞",
        status,
        deletedAt);
  }

  private TradeDetailResponse sampleDetail(String id) {
    return new TradeDetailResponse(
        id,
        "유아 원목 블록 판매합니다",
        "USED",
        30000L,
        "AVAILABLE",
        new RegionResponse(
            "1101",
            "110",
            "1168010100",
            "역삼동",
            "DONG",
            List.of(new RegionPathItemResponse("1101", "역삼동", "DONG"))),
        "11",
        null,
        "2026-12-22T07:00:00.123456Z",
        "2026-12-22T07:00:00.123456Z",
        "사용 기간 3개월이며 보관 상태가 좋습니다.",
        "역삼역 3번 출구 앞",
        List.of(),
        new TradeMemberResponse("7", "육아친구"),
        new TradeDetailViewerResponse(true, true, true, false));
  }
}
