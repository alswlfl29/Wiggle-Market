package com.ssafy.market.meta.domain;

import java.util.List;

/**
 * 가입(AUTH-04/05) 및 업체 프로필 수정(SELLER-02) 등 내부 지역 매핑 경로에서 사용하는 결과 모델.
 *
 * <p>DB ver6(decisions.md) 기준에 따라 회원 활동지역({@code members.region})에는 전체 도로명·상세주소가 아닌 최하위 지역명({@link
 * #memberRegionName()})만 저장한다.
 */
public record ResolvedMemberRegion(
    Long regionId,
    String regionCode,
    RegionLevel level,
    String memberRegionName,
    List<Region> path) {}
