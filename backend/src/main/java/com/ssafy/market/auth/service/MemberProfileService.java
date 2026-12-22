package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.PiiViewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class MemberProfileService {

  private final AuthMemberMapper authMemberMapper;
  private final PiiViewMapper piiViewMapper;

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

  private MemberRole parseRole(String roleCode) {
    try {
      return MemberRole.valueOf(roleCode);
    } catch (IllegalArgumentException | NullPointerException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }
}
