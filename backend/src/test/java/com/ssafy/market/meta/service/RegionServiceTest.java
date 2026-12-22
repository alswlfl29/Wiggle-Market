package com.ssafy.market.meta.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.Region;
import com.ssafy.market.meta.domain.RegionLevel;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.dto.request.RegionResolveRequest;
import com.ssafy.market.meta.dto.response.RegionListResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.mapper.RegionMapper;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RegionServiceTest {

  private static final Region SEOUL = new Region(1L, null, "1100000000", "서울특별시", RegionLevel.SIDO);
  private static final Region GANGNAM =
      new Region(110L, 1L, "1168000000", "강남구", RegionLevel.SIGUNGU);
  private static final Region YEOKSAM =
      new Region(1101L, 110L, "1168010100", "역삼동", RegionLevel.DONG);
  private static final Region SEJONG_SIDO =
      new Region(3L, null, "3600000000", "세종특별자치시", RegionLevel.SIDO);
  private static final Region SEJONG_SIGUNGU =
      new Region(310L, 3L, "3611000000", "세종특별자치시", RegionLevel.SIGUNGU);

  @Mock private RegionMapper regionMapper;

  private RegionService regionService;

  @BeforeEach
  void setUp() {
    regionService = new RegionService(regionMapper);
  }

  @Test
  void listsTopLevelSidoRegionsWhenParentIdIsOmitted() {
    when(regionMapper.findSidoRegions()).thenReturn(List.of(SEOUL, SEJONG_SIDO));

    RegionListResponse response = regionService.getRegions(null);

    assertThat(response.items()).hasSize(2);
    RegionResponse first = response.items().get(0);
    assertThat(first.id()).isEqualTo("1");
    assertThat(first.parentId()).isNull();
    assertThat(first.code()).isEqualTo("1100000000");
    assertThat(first.level()).isEqualTo("SIDO");
    assertThat(first.path()).hasSize(1);
    assertThat(first.path().get(0).name()).isEqualTo("서울특별시");
  }

  @Test
  void listsChildRegionsWithFullAncestorPath() {
    when(regionMapper.findAncestorsOrderedFromRoot(110L)).thenReturn(List.of(SEOUL, GANGNAM));
    when(regionMapper.findChildrenByParentId(110L)).thenReturn(List.of(YEOKSAM));

    RegionListResponse response = regionService.getRegions("110");

    assertThat(response.items()).hasSize(1);
    RegionResponse item = response.items().get(0);
    assertThat(item.id()).isEqualTo("1101");
    assertThat(item.parentId()).isEqualTo("110");
    assertThat(item.name()).isEqualTo("역삼동");
    assertThat(item.level()).isEqualTo("DONG");
    assertThat(item.path())
        .extracting("id", "name", "level")
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("1", "서울특별시", "SIDO"),
            org.assertj.core.groups.Tuple.tuple("110", "강남구", "SIGUNGU"),
            org.assertj.core.groups.Tuple.tuple("1101", "역삼동", "DONG"));
  }

  @Test
  void returnsEmptyListWhenSigunguHasNoChildDongs() {
    when(regionMapper.findAncestorsOrderedFromRoot(310L))
        .thenReturn(List.of(SEJONG_SIDO, SEJONG_SIGUNGU));
    when(regionMapper.findChildrenByParentId(310L)).thenReturn(List.of());

    RegionListResponse response = regionService.getRegions("310");

    assertThat(response.items()).isEmpty();
  }

  @Test
  void throwsNotFoundWhenParentRegionDoesNotExist() {
    when(regionMapper.findAncestorsOrderedFromRoot(9999L)).thenReturn(List.of());

    assertThatThrownBy(() -> regionService.getRegions("9999"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
  }

  @Test
  void rejectsInvalidParentIdFormat() {
    assertThatThrownBy(() -> regionService.getRegions("0"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("parent_id");
        });
  }

  @Test
  void resolvesKnownDongCodeAndSigunguFallbackCode() {
    when(regionMapper.findByCode("1168010100")).thenReturn(Optional.of(YEOKSAM));
    when(regionMapper.findAncestorsOrderedFromRoot(1101L))
        .thenReturn(List.of(SEOUL, GANGNAM, YEOKSAM));

    RegionResponse dongResult =
        regionService.resolveRegion(new RegionResolveRequest("1168010100", "DONG"));
    assertThat(dongResult.id()).isEqualTo("1101");
    assertThat(dongResult.level()).isEqualTo("DONG");
    assertThat(dongResult.path()).hasSize(3);

    when(regionMapper.findByCode("3611000000")).thenReturn(Optional.of(SEJONG_SIGUNGU));
    when(regionMapper.findAncestorsOrderedFromRoot(310L))
        .thenReturn(List.of(SEJONG_SIDO, SEJONG_SIGUNGU));

    RegionResponse sigunguResult =
        regionService.resolveRegion(new RegionResolveRequest("3611000000", "SIGUNGU"));
    assertThat(sigunguResult.id()).isEqualTo("310");
    assertThat(sigunguResult.level()).isEqualTo("SIGUNGU");
    assertThat(sigunguResult.name()).isEqualTo("세종특별자치시");
    assertThat(sigunguResult.path()).hasSize(2);
  }

  @Test
  void rejectsUnknownCodeAndLevelMismatchWith422OnResolve() {
    when(regionMapper.findByCode("9999999999")).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> regionService.resolveRegion(new RegionResolveRequest("9999999999", "DONG")))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(MetaErrorCode.REGION_MAPPING_FAILED));

    when(regionMapper.findByCode("1168000000")).thenReturn(Optional.of(GANGNAM));

    assertThatThrownBy(
            () -> regionService.resolveRegion(new RegionResolveRequest("1168000000", "DONG")))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(MetaErrorCode.REGION_MAPPING_FAILED));
  }

  @Test
  void rejectsSidoSelectionOnResolve() {
    assertThatThrownBy(
            () -> regionService.resolveRegion(new RegionResolveRequest("1100000000", "SIDO")))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("level");
        });
  }

  @Test
  void separatesMemberRegistrationPathAndReturnsLeafRegionNameOnly() {
    when(regionMapper.findByCode("1168010100")).thenReturn(Optional.of(YEOKSAM));

    ResolvedMemberRegion resolved =
        regionService.resolveForMemberRegistration("1168010100", "DONG");

    assertThat(resolved.regionId()).isEqualTo(1101L);
    assertThat(resolved.memberRegionName()).isEqualTo("역삼동");
    assertThat(resolved.memberRegionName()).doesNotContain("서울특별시").doesNotContain("강남구");

    when(regionMapper.findByCode("0000000000")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> regionService.resolveForMemberRegistration("0000000000", "DONG"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("region_code");
        });

    assertThatThrownBy(() -> regionService.resolveForMemberRegistration("1100000000", "SIDO"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("region_level");
        });
  }

  @Test
  void resolvesSellerRegistrationRegionAndReturns422OnUnmappedCode() {
    when(regionMapper.findByCode("1168010100")).thenReturn(Optional.of(YEOKSAM));

    ResolvedMemberRegion resolved =
        regionService.resolveForSellerRegistration("1168010100", "DONG");
    assertThat(resolved.regionId()).isEqualTo(1101L);
    assertThat(resolved.memberRegionName()).isEqualTo("역삼동");

    when(regionMapper.findByCode("0000000000")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> regionService.resolveForSellerRegistration("0000000000", "DONG"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(MetaErrorCode.REGION_MAPPING_FAILED);
          assertThat(apiEx.fields()).extracting("field").containsExactly("seller.region_code");
        });

    assertThatThrownBy(() -> regionService.resolveForSellerRegistration("1100000000", "SIDO"))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields()).extracting("field").containsExactly("seller.region_level");
        });
  }

  @Test
  void findsDescendantRegionIdsForSubtreeFiltering() {
    when(regionMapper.findDescendantIds(1L)).thenReturn(List.of(1L, 110L, 1101L, 1102L));

    List<Long> ids = regionService.findDescendantRegionIds(1L);

    assertThat(ids).containsExactly(1L, 110L, 1101L, 1102L);

    when(regionMapper.findDescendantIds(999L)).thenReturn(List.of());
    assertThatThrownBy(() -> regionService.findDescendantRegionIds(999L))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
  }
}
