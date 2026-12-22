package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.dto.request.MemberProfileUpdateRequest;
import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.meta.service.RegionService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class MemberProfileService {

  private final AuthMemberMapper authMemberMapper;
  private final PiiViewMapper piiViewMapper;
  private final RegionService regionService;

  public MemberSelfProfileView getMyProfile(long memberId) {
    AuthMemberRecord member =
        authMemberMapper
            .findById(memberId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.UNAUTHENTICATED));
    MemberRole role = parseRole(member.roleCode());
    return piiViewMapper.toMemberSelfProfile(
        Long.toString(member.id()),
        role.name(),
        member.name(),
        member.email(),
        member.phone(),
        member.nickname(),
        member.profileImageUrl(),
        member.region());
  }

  @Transactional
  public MemberSelfProfileView updateMyProfile(long memberId, MemberProfileUpdateRequest request) {
    AuthMemberRecord current =
        authMemberMapper
            .findById(memberId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.UNAUTHENTICATED));
    if (parseRole(current.roleCode()) != MemberRole.MEMBER) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
    if (request == null
        || !(request.nicknamePresent()
            || request.regionCodePresent()
            || request.regionLevelPresent())) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "수정할 항목을 입력해 주세요.");
    }
    String nickname = null;
    if (request.nicknamePresent()) {
      nickname = request.getNickname();
      if (nickname == null
          || nickname.codePointCount(0, nickname.length()) < 2
          || nickname.codePointCount(0, nickname.length()) > 20
          || !nickname.matches("[가-힣ㄱ-ㅎㅏ-ㅣA-Za-z0-9_]+")
          || nickname.matches("[0-9]+")) {
        throw new ApiException(
            CommonErrorCode.INVALID_INPUT,
            "닉네임을 확인해 주세요.",
            List.of(
                new FieldErrorItem(
                    "nickname", "INVALID_VALUE", "닉네임은 한글·영문·숫자·밑줄 2~20자이며 숫자만 사용할 수 없습니다.")));
      }
      if (authMemberMapper.existsByNicknameExcludingMember(nickname, memberId)) {
        throw duplicateNickname();
      }
    }
    boolean regionPresent = request.regionCodePresent() || request.regionLevelPresent();
    String region =
        regionPresent
            ? regionService
                .resolveForMemberRegistration(request.getRegionCode(), request.getRegionLevel())
                .memberRegionName()
            : null;
    try {
      authMemberMapper.updateProfile(memberId, nickname, region);
    } catch (DuplicateKeyException ex) {
      throw duplicateNickname();
    }
    return getMyProfile(memberId);
  }

  private ApiException duplicateNickname() {
    return new ApiException(
        AuthErrorCode.DUPLICATE_NICKNAME,
        "이미 사용 중인 닉네임입니다.",
        List.of(new FieldErrorItem("nickname", "DUPLICATE", "이미 사용 중인 닉네임입니다.")));
  }

  private MemberRole parseRole(String roleCode) {
    try {
      return MemberRole.valueOf(roleCode);
    } catch (IllegalArgumentException | NullPointerException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }
}
