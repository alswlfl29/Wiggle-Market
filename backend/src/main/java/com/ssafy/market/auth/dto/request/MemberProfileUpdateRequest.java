package com.ssafy.market.auth.dto.request;

/** AUTH-08 부분 수정. 생략과 명시적 null을 구분한다. */
public class MemberProfileUpdateRequest {
  private String nickname;
  private boolean nicknamePresent;
  private String regionCode;
  private boolean regionCodePresent;
  private String regionLevel;
  private boolean regionLevelPresent;

  public String getNickname() {
    return nickname;
  }

  public boolean nicknamePresent() {
    return nicknamePresent;
  }

  public void setNickname(String nickname) {
    this.nickname = nickname;
    this.nicknamePresent = true;
  }

  public String getRegionCode() {
    return regionCode;
  }

  public boolean regionCodePresent() {
    return regionCodePresent;
  }

  public void setRegionCode(String regionCode) {
    this.regionCode = regionCode;
    this.regionCodePresent = true;
  }

  public String getRegionLevel() {
    return regionLevel;
  }

  public boolean regionLevelPresent() {
    return regionLevelPresent;
  }

  public void setRegionLevel(String regionLevel) {
    this.regionLevel = regionLevel;
    this.regionLevelPresent = true;
  }
}
