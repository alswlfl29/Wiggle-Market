package com.ssafy.market.auth.mapper;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuthMemberMapper {
  Optional<AuthMemberRecord> findByNaverSubject(@Param("naverSubject") String naverSubject);

  Optional<String> findRegionById(@Param("memberId") long memberId);
}
