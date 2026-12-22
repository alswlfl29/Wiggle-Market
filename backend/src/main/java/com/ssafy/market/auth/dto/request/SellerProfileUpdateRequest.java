package com.ssafy.market.auth.dto.request;

import com.ssafy.market.common.masking.PiiMasker;

/**
 * SELLER-02 내 업체 프로필 부분 수정 요청 DTO.
 *
 * <p>JSON 키의 생략(미전송)과 명시적 {@code null}을 구분하기 위해 각 필드별 {@code *Present} 플래그를 기록한다.
 */
public class SellerProfileUpdateRequest {

  private String legalName;
  private boolean legalNamePresent;

  private String birthDate;
  private boolean birthDatePresent;

  private String displayName;
  private boolean displayNamePresent;

  private String storeUrl;
  private boolean storeUrlPresent;

  private String introduction;
  private boolean introductionPresent;

  private String customerPhone;
  private boolean customerPhonePresent;

  private String postalCode;
  private boolean postalCodePresent;

  private String roadAddress;
  private boolean roadAddressPresent;

  private String detailAddress;
  private boolean detailAddressPresent;

  private String regionCode;
  private boolean regionCodePresent;

  private String regionLevel;
  private boolean regionLevelPresent;

  public SellerProfileUpdateRequest() {}

  public String getLegalName() {
    return legalName;
  }

  public boolean isLegalNamePresent() {
    return legalNamePresent;
  }

  public void setLegalName(String legalName) {
    this.legalName = legalName;
    this.legalNamePresent = true;
  }

  public String getBirthDate() {
    return birthDate;
  }

  public boolean isBirthDatePresent() {
    return birthDatePresent;
  }

  public void setBirthDate(String birthDate) {
    this.birthDate = birthDate;
    this.birthDatePresent = true;
  }

  public String getDisplayName() {
    return displayName;
  }

  public boolean isDisplayNamePresent() {
    return displayNamePresent;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
    this.displayNamePresent = true;
  }

  public String getStoreUrl() {
    return storeUrl;
  }

  public boolean isStoreUrlPresent() {
    return storeUrlPresent;
  }

  public void setStoreUrl(String storeUrl) {
    this.storeUrl = storeUrl;
    this.storeUrlPresent = true;
  }

  public String getIntroduction() {
    return introduction;
  }

  public boolean isIntroductionPresent() {
    return introductionPresent;
  }

  public void setIntroduction(String introduction) {
    this.introduction = introduction;
    this.introductionPresent = true;
  }

  public String getCustomerPhone() {
    return customerPhone;
  }

  public boolean isCustomerPhonePresent() {
    return customerPhonePresent;
  }

  public void setCustomerPhone(String customerPhone) {
    this.customerPhone = customerPhone;
    this.customerPhonePresent = true;
  }

  public String getPostalCode() {
    return postalCode;
  }

  public boolean isPostalCodePresent() {
    return postalCodePresent;
  }

  public void setPostalCode(String postalCode) {
    this.postalCode = postalCode;
    this.postalCodePresent = true;
  }

  public String getRoadAddress() {
    return roadAddress;
  }

  public boolean isRoadAddressPresent() {
    return roadAddressPresent;
  }

  public void setRoadAddress(String roadAddress) {
    this.roadAddress = roadAddress;
    this.roadAddressPresent = true;
  }

  public String getDetailAddress() {
    return detailAddress;
  }

  public boolean isDetailAddressPresent() {
    return detailAddressPresent;
  }

  public void setDetailAddress(String detailAddress) {
    this.detailAddress = detailAddress;
    this.detailAddressPresent = true;
  }

  public String getRegionCode() {
    return regionCode;
  }

  public boolean isRegionCodePresent() {
    return regionCodePresent;
  }

  public void setRegionCode(String regionCode) {
    this.regionCode = regionCode;
    this.regionCodePresent = true;
  }

  public String getRegionLevel() {
    return regionLevel;
  }

  public boolean isRegionLevelPresent() {
    return regionLevelPresent;
  }

  public void setRegionLevel(String regionLevel) {
    this.regionLevel = regionLevel;
    this.regionLevelPresent = true;
  }

  public boolean hasAnyField() {
    return legalNamePresent
        || birthDatePresent
        || displayNamePresent
        || storeUrlPresent
        || introductionPresent
        || customerPhonePresent
        || postalCodePresent
        || roadAddressPresent
        || detailAddressPresent
        || regionCodePresent
        || regionLevelPresent;
  }

  @Override
  public String toString() {
    return "SellerProfileUpdateRequest{legalNamePresent="
        + legalNamePresent
        + ", birthDatePresent="
        + birthDatePresent
        + ", displayName="
        + displayName
        + ", postalCodePresent="
        + postalCodePresent
        + ", roadAddress="
        + PiiMasker.maskRoadAddress(roadAddress)
        + ", detailAddress="
        + PiiMasker.maskDetailAddress(detailAddress)
        + ", regionCodePresent="
        + regionCodePresent
        + ", regionLevelPresent="
        + regionLevelPresent
        + "}";
  }
}
