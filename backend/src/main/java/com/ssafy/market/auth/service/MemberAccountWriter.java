package com.ssafy.market.auth.service;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.domain.NewMemberCommand;
import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.FieldErrorItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("!bootstrap")
@RequiredArgsConstructor
public class MemberAccountWriter {

  private final AuthMemberMapper authMemberMapper;
  private final MemberRoleMapper memberRoleMapper;

  /** 회원과 단일 역할을 하나의 트랜잭션으로 원자 저장한다. */
  @Transactional
  public AuthMemberRecord createMemberWithRole(NewMemberCommand command, MemberRole role) {
    if (authMemberMapper.existsByNaverSubject(command.getNaverSubject())) {
      throw new ApiException(
          AuthErrorCode.DUPLICATE_ACCOUNT,
          "이미 가입된 네이버 계정입니다. 로그인해 주세요.",
          List.of(),
          ErrorAction.LOGIN,
          Map.of());
    }

    List<FieldErrorItem> duplicateFields = new ArrayList<>();
    if (authMemberMapper.existsByEmail(command.getEmail())) {
      duplicateFields.add(new FieldErrorItem("basic.email", "DUPLICATE", "이미 사용 중인 이메일입니다."));
    }
    if (authMemberMapper.existsByPhone(command.getPhone())) {
      duplicateFields.add(new FieldErrorItem("basic.phone", "DUPLICATE", "이미 사용 중인 휴대전화 번호입니다."));
    }
    if (authMemberMapper.existsByNickname(command.getNickname())) {
      duplicateFields.add(new FieldErrorItem("nickname", "DUPLICATE", "이미 사용 중인 닉네임입니다."));
    }
    if (!duplicateFields.isEmpty()) {
      throw new ApiException(
          AuthErrorCode.DUPLICATE_ACCOUNT,
          AuthErrorCode.DUPLICATE_ACCOUNT.defaultMessage(),
          List.copyOf(duplicateFields),
          ErrorAction.EDIT_INPUT,
          Map.of());
    }

    try {
      int insertedMembers = authMemberMapper.insertMember(command);
      if (insertedMembers != 1 || command.getId() == null || command.getId() <= 0) {
        throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
      }
      int insertedRoles = memberRoleMapper.insertRole(command.getId(), role.name());
      if (insertedRoles != 1) {
        throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
      }
    } catch (DuplicateKeyException ex) {
      throw translateDuplicateKey(ex);
    }

    return new AuthMemberRecord(
        command.getId(),
        role.name(),
        command.getName(),
        command.getEmail(),
        command.getPhone(),
        command.getNickname(),
        command.getProfileImageUrl(),
        command.getRegion());
  }

  private ApiException translateDuplicateKey(DuplicateKeyException ex) {
    String detail = ex.getMostSpecificCause() != null ? ex.getMostSpecificCause().getMessage() : "";
    if (detail != null) {
      if (detail.contains("uq_members_1")) {
        return new ApiException(
            AuthErrorCode.DUPLICATE_ACCOUNT,
            "이미 가입된 네이버 계정입니다. 로그인해 주세요.",
            List.of(),
            ErrorAction.LOGIN,
            Map.of());
      }
      if (detail.contains("uq_members_2")) {
        return new ApiException(
            AuthErrorCode.DUPLICATE_ACCOUNT,
            AuthErrorCode.DUPLICATE_ACCOUNT.defaultMessage(),
            List.of(new FieldErrorItem("basic.email", "DUPLICATE", "이미 사용 중인 이메일입니다.")),
            ErrorAction.EDIT_INPUT,
            Map.of());
      }
      if (detail.contains("uq_members_3")) {
        return new ApiException(
            AuthErrorCode.DUPLICATE_ACCOUNT,
            AuthErrorCode.DUPLICATE_ACCOUNT.defaultMessage(),
            List.of(new FieldErrorItem("basic.phone", "DUPLICATE", "이미 사용 중인 휴대전화 번호입니다.")),
            ErrorAction.EDIT_INPUT,
            Map.of());
      }
      if (detail.contains("uq_members_4")) {
        return new ApiException(
            AuthErrorCode.DUPLICATE_ACCOUNT,
            AuthErrorCode.DUPLICATE_ACCOUNT.defaultMessage(),
            List.of(new FieldErrorItem("nickname", "DUPLICATE", "이미 사용 중인 닉네임입니다.")),
            ErrorAction.EDIT_INPUT,
            Map.of());
      }
    }
    return new ApiException(AuthErrorCode.DUPLICATE_ACCOUNT);
  }
}
