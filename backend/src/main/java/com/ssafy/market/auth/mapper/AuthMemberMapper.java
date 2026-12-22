package com.ssafy.market.auth.mapper;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.domain.NewMemberCommand;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuthMemberMapper {
  Optional<AuthMemberRecord> findByNaverSubject(@Param("naverSubject") String naverSubject);

  Optional<AuthMemberRecord> findById(@Param("memberId") long memberId);

  Optional<String> findRegionById(@Param("memberId") long memberId);

  boolean existsByNaverSubject(@Param("naverSubject") String naverSubject);

  boolean existsByEmail(@Param("email") String email);

  boolean existsByPhone(@Param("phone") String phone);

  boolean existsByNickname(@Param("nickname") String nickname);

  boolean existsByNicknameExcludingMember(
      @Param("nickname") String nickname, @Param("memberId") long memberId);

  int updateProfile(
      @Param("memberId") long memberId,
      @Param("nickname") String nickname,
      @Param("region") String region);

  int insertMember(NewMemberCommand command);

  int updateRegion(@Param("memberId") long memberId, @Param("region") String region);
}
