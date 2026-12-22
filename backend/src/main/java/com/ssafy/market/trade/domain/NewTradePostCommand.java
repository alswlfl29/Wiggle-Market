package com.ssafy.market.trade.domain;

public class NewTradePostCommand {

  private Long id;
  private final long authorId;
  private final long categoryId;
  private final long regionId;
  private final TradeType tradeType;
  private final String title;
  private final String body;
  private final long price;
  private final String meetingPlace;

  public NewTradePostCommand(
      long authorId,
      long categoryId,
      long regionId,
      TradeType tradeType,
      String title,
      String body,
      long price,
      String meetingPlace) {
    this.authorId = authorId;
    this.categoryId = categoryId;
    this.regionId = regionId;
    this.tradeType = tradeType;
    this.title = title;
    this.body = body;
    this.price = price;
    this.meetingPlace = meetingPlace;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getAuthorId() {
    return authorId;
  }

  public long getCategoryId() {
    return categoryId;
  }

  public long getRegionId() {
    return regionId;
  }

  public TradeType getTradeType() {
    return tradeType;
  }

  public String getTitle() {
    return title;
  }

  public String getBody() {
    return body;
  }

  public long getPrice() {
    return price;
  }

  public String getMeetingPlace() {
    return meetingPlace;
  }
}
