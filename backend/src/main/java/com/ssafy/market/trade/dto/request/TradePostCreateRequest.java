package com.ssafy.market.trade.dto.request;

import tools.jackson.databind.JsonNode;

/** TRADE-03 개인 거래 글 등록 요청 DTO. */
public class TradePostCreateRequest {

  private String tradeType;
  private String title;
  private String body;
  private JsonNode categoryId;
  private JsonNode regionId;
  private JsonNode price;
  private String meetingPlace;
  private JsonNode imageIds;
  private boolean imageIdsPresent;

  public TradePostCreateRequest() {}

  public String getTradeType() {
    return tradeType;
  }

  public void setTradeType(String tradeType) {
    this.tradeType = tradeType;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getBody() {
    return body;
  }

  public void setBody(String body) {
    this.body = body;
  }

  public JsonNode getCategoryId() {
    return categoryId;
  }

  public void setCategoryId(JsonNode categoryId) {
    this.categoryId = categoryId;
  }

  public JsonNode getRegionId() {
    return regionId;
  }

  public void setRegionId(JsonNode regionId) {
    this.regionId = regionId;
  }

  public JsonNode getPrice() {
    return price;
  }

  public void setPrice(JsonNode price) {
    this.price = price;
  }

  public String getMeetingPlace() {
    return meetingPlace;
  }

  public void setMeetingPlace(String meetingPlace) {
    this.meetingPlace = meetingPlace;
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
}
