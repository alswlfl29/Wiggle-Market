package com.ssafy.market.auth.domain;

import java.time.LocalDateTime;

public class NewSellerProfileCommand {

  private Long memberId;
  private final String legalName;
  private final String birthDateEnc;
  private final String postalCode;
  private final String roadAddressEnc;
  private final String detailAddressEnc;
  private final String displayName;
  private final String storeUrl;
  private final String introduction;
  private final String customerPhone;
  private final LocalDateTime createdAt;
  private final LocalDateTime updatedAt;

  public NewSellerProfileCommand(
      String legalName,
      String birthDateEnc,
      String postalCode,
      String roadAddressEnc,
      String detailAddressEnc,
      String displayName,
      String storeUrl,
      String introduction,
      String customerPhone,
      LocalDateTime createdAt,
      LocalDateTime updatedAt) {
    this.legalName = legalName;
    this.birthDateEnc = birthDateEnc;
    this.postalCode = postalCode;
    this.roadAddressEnc = roadAddressEnc;
    this.detailAddressEnc = detailAddressEnc;
    this.displayName = displayName;
    this.storeUrl = storeUrl;
    this.introduction = introduction;
    this.customerPhone = customerPhone;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public Long getMemberId() {
    return memberId;
  }

  public void setMemberId(Long memberId) {
    this.memberId = memberId;
  }

  public String getLegalName() {
    return legalName;
  }

  public String getBirthDateEnc() {
    return birthDateEnc;
  }

  public String getPostalCode() {
    return postalCode;
  }

  public String getRoadAddressEnc() {
    return roadAddressEnc;
  }

  public String getDetailAddressEnc() {
    return detailAddressEnc;
  }

  public String getDisplayName() {
    return displayName;
  }

  public String getStoreUrl() {
    return storeUrl;
  }

  public String getIntroduction() {
    return introduction;
  }

  public String getCustomerPhone() {
    return customerPhone;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }

  public LocalDateTime getUpdatedAt() {
    return updatedAt;
  }
}
