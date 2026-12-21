package com.ssafy.market.meta.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.auth.security.MemberRoleMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Explicit opt-in read-only MyBatis XML/SQL verification against local MySQL 8.4. */
@SpringBootTest(properties = "app.security.pii.require-key-on-startup=false")
@ActiveProfiles("db")
@Transactional(readOnly = true)
class MetaMapperReadOnlyIT {

  @Autowired private CategoryMapper categoryMapper;
  @Autowired private CategoryPolicyMapper categoryPolicyMapper;
  @Autowired private RegionMapper regionMapper;
  @Autowired private MemberRoleMapper memberRoleMapper;

  @Test
  void executesCategoryRegionAndMemberRoleReadOnlyQueriesOnRealMySql() {
    assertThat(categoryMapper.findAllOrdered()).isNotNull();
    assertThat(categoryMapper.findById(1L)).isNotNull();
    assertThat(categoryPolicyMapper.findProductFieldsByCategoryId(101L)).isNotNull();
    assertThat(categoryPolicyMapper.findNoticeFieldsByCategoryId(101L)).isNotNull();
    assertThat(categoryPolicyMapper.findCertificationTypesByCategoryId(101L)).isNotNull();
    assertThat(regionMapper.findSidoRegions()).isNotNull();
    assertThat(regionMapper.findChildrenByParentId(1L)).isNotNull();
    assertThat(regionMapper.findById(1L)).isNotNull();
    assertThat(regionMapper.findByCode("1168010100")).isNotNull();
    assertThat(regionMapper.findAncestorsOrderedFromRoot(1L)).isNotNull();
    assertThat(regionMapper.findDescendantIds(1L)).isNotNull();
    assertThat(memberRoleMapper.findCurrentRole(0L)).isEmpty();
  }
}
