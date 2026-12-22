package com.ssafy.market.trade.dto.request;

import tools.jackson.databind.JsonNode;

/**
 * TRADE-04 개인 거래 글 수정 요청 DTO.
 *
 * <p>JSON 키의 생략(미전송)과 명시적 {@code null}을 구분하기 위해 각 필드별 {@code *Present} 플래그를 기록한다.
 */
public class TradePostUpdateRequest {

  private String tradeType;
  private boolean tradeTypePresent;

  private String title;
  private boolean titlePresent;

  private String body;
  private boolean bodyPresent;

  private JsonNode categoryId;
  private boolean categoryIdPresent;

  private JsonNode regionId;
  private boolean regionIdPresent;

  private JsonNode price;
  private boolean pricePresent;

  private String meetingPlace;
  private boolean meetingPlacePresent;

  private JsonNode imageIds;
  private boolean imageIdsPresent;

  public TradePostUpdateRequest() {}

  public String getTradeType() {
    return tradeType;
  }

  public boolean isTradeTypePresent() {
    return tradeTypePresent;
  }

  public void setTradeType(String tradeType) {
    this.tradeType = tradeType;
    this.tradeTypePresent = true;
  }

  public String getTitle() {
    return title;
  }

  public boolean isTitlePresent() {
    return titlePresent;
  }

  public void setTitle(String title) {
    this.title = title;
    this.titlePresent = true;
  }

  public String getBody() {
    return body;
  }

  public boolean isBodyPresent() {
    return bodyPresent;
  }

  public void setBody(String body) {
    this.body = body;
    this.bodyPresent = true;
  }

  public JsonNode getCategoryId() {
    return categoryId;
  }

  public boolean isCategoryIdPresent() {
    return categoryIdPresent;
  }

  public void setCategoryId(JsonNode categoryId) {
    this.categoryId = categoryId;
    this.categoryIdPresent = true;
  }

  public JsonNode getRegionId() {
    return regionId;
  }

  public boolean isRegionIdPresent() {
    return regionIdPresent;
  }

  public void setRegionId(JsonNode regionId) {
    this.regionId = regionId;
    this.regionIdPresent = true;
  }

  public JsonNode getPrice() {
    return price;
  }

  public boolean isPricePresent() {
    return pricePresent;
  }

  public void setPrice(JsonNode price) {
    this.price = price;
    this.pricePresent = true;
  }

  public String getMeetingPlace() {
    return meetingPlace;
  }

  public boolean isMeetingPlacePresent() {
    return meetingPlacePresent;
  }

  public void setMeetingPlace(String meetingPlace) {
    this.meetingPlace = meetingPlace;
    this.meetingPlacePresent = true;
  }

  public JsonNode getImageIds() {
    return imageIds;
  }

  public boolean isImageIdsPresent() {
    return imageIdsPresent;
  }

  public void setImageIds(JsonNode imageIds) {
    this.imageIds = imageIds;
    this.imageIdsPresent = true;
  }

  public boolean hasAnyField() {
    return tradeTypePresent
        || titlePresent
        || bodyPresent
        || categoryIdPresent
        || regionIdPresent
        || pricePresent
        || meetingPlacePresent
        || imageIdsPresent;
  }
}
