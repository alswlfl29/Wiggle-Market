package com.ssafy.market.auth.security;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MemberRoleMapper {
  Optional<String> findCurrentRole(@Param("memberId") long memberId);

  int insertRole(@Param("memberId") long memberId, @Param("roleCode") String roleCode);
}
