package com.ssafy.market.auth.mapper;

import com.ssafy.market.auth.domain.NewSellerProfileCommand;
import com.ssafy.market.auth.domain.SellerProfileRecord;
import com.ssafy.market.auth.domain.UpdateSellerProfileCommand;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SellerProfileMapper {

  int insertSellerProfile(NewSellerProfileCommand command);

  Optional<SellerProfileRecord> findByMemberId(@Param("memberId") long memberId);

  int updateSellerProfile(UpdateSellerProfileCommand command);
}
