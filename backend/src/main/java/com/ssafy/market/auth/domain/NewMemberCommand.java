package com.ssafy.market.auth.domain;

public class NewMemberCommand {

  private Long id;
  private final String naverSubject;
  private final String name;
  private final String email;
  private final String phone;
  private final String nickname;
  private final String profileImageUrl;
  private final String region;

  public NewMemberCommand(
      String naverSubject,
      String name,
      String email,
      String phone,
      String nickname,
      String profileImageUrl,
      String region) {
    this.naverSubject = naverSubject;
    this.name = name;
    this.email = email;
    this.phone = phone;
    this.nickname = nickname;
    this.profileImageUrl = profileImageUrl;
    this.region = region;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public String getNaverSubject() {
    return naverSubject;
  }

  public String getName() {
    return name;
  }

  public String getEmail() {
    return email;
  }

  public String getPhone() {
    return phone;
  }

  public String getNickname() {
    return nickname;
  }

  public String getProfileImageUrl() {
    return profileImageUrl;
  }

  public String getRegion() {
    return region;
  }
}
