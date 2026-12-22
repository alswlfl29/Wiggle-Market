package com.ssafy.market.meta.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.meta.domain.Region;
import com.ssafy.market.meta.domain.RegionLevel;
import com.ssafy.market.meta.domain.ResolvedMemberRegion;
import com.ssafy.market.meta.dto.request.RegionResolveRequest;
import com.ssafy.market.meta.dto.response.RegionListResponse;
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.mapper.RegionMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class RegionService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final int MAX_REGION_CODE_LENGTH = 32;

  private final RegionMapper regionMapper;

  public RegionListResponse getRegions(String rawParentId) {
    if (rawParentId == null) {
      List<Region> sidos = regionMapper.findSidoRegions();
      List<RegionResponse> items =
          sidos.stream().map(region -> toRegionResponse(region, List.of(region))).toList();
      return new RegionListResponse(items);
    }

    Long parentId = parsePositiveId(rawParentId, "parent_id");
    List<Region> parentPath = regionMapper.findAncestorsOrderedFromRoot(parentId);
    if (parentPath.isEmpty()) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "상위 지역을 찾을 수 없습니다.");
    }

    List<Region> children = regionMapper.findChildrenByParentId(parentId);
    List<RegionResponse> items = new ArrayList<>(children.size());
    for (Region child : children) {
      List<Region> fullPath = new ArrayList<>(parentPath.size() + 1);
      fullPath.addAll(parentPath);
      fullPath.add(child);
      items.add(toRegionResponse(child, fullPath));
    }
    return new RegionListResponse(List.copyOf(items));
  }

  /** META-04: D02 등 기존 region_id 입력 경로용 외부 지역 코드 매핑. 회원 저장을 수행하지 않는다. */
  public RegionResponse resolveRegion(RegionResolveRequest request) {
    if (request == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "지역 코드와 단계를 입력해 주세요.");
    }

    ValidatedRegionInput input =
        validateCodeAndLevel(request.regionCode(), request.level(), "region_code", "level");
    Region matched = findVerifiedRegionOrNull(input.code(), input.level());
    if (matched == null) {
      throw new ApiException(MetaErrorCode.REGION_MAPPING_FAILED);
    }

    List<Region> path = loadPathFromRoot(matched);
    return toRegionResponse(matched, path);
  }

  /**
   * AUTH-04/05·SELLER-02 등 회원 가입·프로필 내부 코드 매핑용.
   *
   * <p>매핑 실패는 가입 계약(AUTH-04)에 따라 {@code 400 INVALID_INPUT}과 지역 필드 오류로 반환하며, 반환된 {@link
   * ResolvedMemberRegion#memberRegionName()}은 전체 주소가 아닌 최하위 지역명만 담는다.
   */
  public ResolvedMemberRegion resolveForMemberRegistration(
      String rawRegionCode, String rawRegionLevel) {
    ValidatedRegionInput input =
        validateCodeAndLevel(rawRegionCode, rawRegionLevel, "region_code", "region_level");
    Region matched = findVerifiedRegionOrNull(input.code(), input.level());
    if (matched == null) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "선택한 지역을 확인할 수 없습니다. 주소 검색에서 지역을 다시 선택해 주세요.",
          List.of(
              new FieldErrorItem(
                  "region_code", "REGION_MAPPING_FAILED", "등록되지 않은 지역 코드이거나 지역 단계가 일치하지 않습니다.")));
    }

    return new ResolvedMemberRegion(matched.id(), matched.name());
  }

  /**
   * AUTH-05 업체 회원 가입용 지역 코드 매핑.
   *
   * <p>형식·필수 오류는 {@code 400 INVALID_INPUT}({@code seller.region_code}/{@code
   * seller.region_level})으로, 미등록 코드 또는 단계 불일치는 AUTH-05 계약에 따라 {@code 422 REGION_MAPPING_FAILED}로
   * 반환한다.
   */
  public ResolvedMemberRegion resolveForSellerRegistration(
      String rawRegionCode, String rawRegionLevel) {
    return resolveForSeller(
        rawRegionCode, rawRegionLevel, "seller.region_code", "seller.region_level");
  }

  /**
   * SELLER-02 내 업체 프로필 수정용 지역 코드 매핑.
   *
   * <p>형식·필수 오류는 {@code 400 INVALID_INPUT}({@code region_code}/{@code region_level})으로, 미등록 코드 또는
   * 단계 불일치는 SELLER-02 계약에 따라 {@code 422 REGION_MAPPING_FAILED}로 반환한다.
   */
  public ResolvedMemberRegion resolveForSellerProfileUpdate(
      String rawRegionCode, String rawRegionLevel) {
    return resolveForSeller(rawRegionCode, rawRegionLevel, "region_code", "region_level");
  }

  private ResolvedMemberRegion resolveForSeller(
      String rawRegionCode, String rawRegionLevel, String codeField, String levelField) {
    ValidatedRegionInput input =
        validateCodeAndLevel(rawRegionCode, rawRegionLevel, codeField, levelField);
    Region matched = findVerifiedRegionOrNull(input.code(), input.level());
    if (matched == null) {
      throw new ApiException(
          MetaErrorCode.REGION_MAPPING_FAILED,
          MetaErrorCode.REGION_MAPPING_FAILED.defaultMessage(),
          List.of(
              new FieldErrorItem(
                  codeField, "REGION_MAPPING_FAILED", "등록되지 않은 지역 코드이거나 지역 단계가 일치하지 않습니다.")));
    }

    return new ResolvedMemberRegion(matched.id(), matched.name());
  }

  /** 선택 지역과 모든 하위 지역 ID 목록을 반환한다 (개인 거래 지역 필터의 하위 범위 포함 탐색용). */
  public List<Long> findDescendantRegionIds(Long regionId) {
    if (regionId == null || regionId <= 0) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "지역 ID가 올바르지 않습니다.",
          List.of(new FieldErrorItem("region_id", "INVALID_FORMAT", "양의 정수 지역 ID를 입력해 주세요.")));
    }
    List<Long> ids = regionMapper.findDescendantIds(regionId);
    if (ids.isEmpty()) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "지역을 찾을 수 없습니다.");
    }
    return List.copyOf(ids);
  }

  /** 선택 지역과 하위 지역 ID 목록을 반환하며, 미존재 지역이면 빈 목록을 반환한다 (목록 필터용). */
  public List<Long> findDescendantRegionIdsOrEmpty(long regionId) {
    if (regionId <= 0) {
      return List.of();
    }
    return List.copyOf(regionMapper.findDescendantIds(regionId));
  }

  /** 회원 활동지역명(동·시군구)과 일치하는 지역 및 하위 지역 ID 목록을 반환한다. */
  public List<Long> findDescendantRegionIdsByMemberRegionName(String regionName) {
    if (regionName == null || regionName.isBlank()) {
      return List.of();
    }
    return List.copyOf(regionMapper.findSelectableDescendantIdsByName(regionName.trim()));
  }

  /** 지역 ID로 부모 경로를 포함한 {@link RegionResponse}를 조회한다. */
  public RegionResponse findRegionResponseById(long regionId) {
    List<Region> path = regionMapper.findAncestorsOrderedFromRoot(regionId);
    if (path.isEmpty()) {
      return null;
    }
    return toRegionResponse(path.get(path.size() - 1), path);
  }

  private Region findVerifiedRegionOrNull(String code, RegionLevel expectedLevel) {
    Region region = regionMapper.findByCode(code).orElse(null);
    if (region == null) {
      return null;
    }
    if (region.level() != expectedLevel || !region.level().isSelectableActivityLevel()) {
      return null;
    }
    return region;
  }

  private List<Region> loadPathFromRoot(Region region) {
    List<Region> path = regionMapper.findAncestorsOrderedFromRoot(region.id());
    if (path.isEmpty()) {
      return List.of(region);
    }
    return path;
  }

  private ValidatedRegionInput validateCodeAndLevel(
      String rawCode, String rawLevel, String codeField, String levelField) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String trimmedCode = rawCode == null ? "" : rawCode.trim();
    if (trimmedCode.isEmpty()) {
      errors.add(new FieldErrorItem(codeField, "REQUIRED", "지역 코드는 필수입니다."));
    } else if (trimmedCode.codePointCount(0, trimmedCode.length()) > MAX_REGION_CODE_LENGTH) {
      errors.add(new FieldErrorItem(codeField, "INVALID_LENGTH", "지역 코드는 1자 이상 32자 이하로 입력해 주세요."));
    }

    String trimmedLevel = rawLevel == null ? "" : rawLevel.trim();
    RegionLevel parsedLevel = RegionLevel.fromCodeOrNull(trimmedLevel);
    if (trimmedLevel.isEmpty()) {
      errors.add(new FieldErrorItem(levelField, "REQUIRED", "지역 단계는 필수입니다."));
    } else if (parsedLevel == null || !parsedLevel.isSelectableActivityLevel()) {
      errors.add(new FieldErrorItem(levelField, "INVALID_VALUE", "지역 단계는 SIGUNGU 또는 DONG만 허용됩니다."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "지역 입력값을 확인해 주세요.", errors);
    }
    return new ValidatedRegionInput(trimmedCode, parsedLevel);
  }

  private Long parsePositiveId(String rawId, String fieldName) {
    String trimmed = rawId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요.")));
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", "허용 범위를 벗어난 ID입니다.")));
    }
  }

  private RegionResponse toRegionResponse(Region region, List<Region> path) {
    List<RegionPathItemResponse> pathItems =
        path.stream()
            .map(item ->
                new RegionPathItemResponse(
                    String.valueOf(item.id()), item.name(), item.level().name()))
            .toList();
    return new RegionResponse(
        String.valueOf(region.id()),
        region.parentId() == null ? null : String.valueOf(region.parentId()),
        region.code(),
        region.name(),
        region.level().name(),
        pathItems);
  }

  private record ValidatedRegionInput(String code, RegionLevel level) {}
}
