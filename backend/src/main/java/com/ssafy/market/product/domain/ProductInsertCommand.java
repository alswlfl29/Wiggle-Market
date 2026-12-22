package com.ssafy.market.product.domain;

import java.time.LocalDate;

public class ProductInsertCommand {

  private Long id;
  private final long sellerId;
  private final long categoryId;
  private final String name;
  private final String modelName;
  private final String derivativeModel;
  private final String sellerSku;
  private final String brand;
  private final String manufacturer;
  private final LocalDate manufacturedOn;
  private final String manufactureDatePrecision;
  private final String attributeValuesJson;
  private final String noticeValuesJson;
  private final String qualityAssurance;
  private final String descriptionDocJson;
  private final String certificationType;
  private final String certificationNumber;

  public ProductInsertCommand(
      long sellerId,
      long categoryId,
      String name,
      String modelName,
      String derivativeModel,
      String sellerSku,
      String brand,
      String manufacturer,
      LocalDate manufacturedOn,
      String manufactureDatePrecision,
      String attributeValuesJson,
      String noticeValuesJson,
      String qualityAssurance,
      String descriptionDocJson,
      String certificationType,
      String certificationNumber) {
    this.sellerId = sellerId;
    this.categoryId = categoryId;
    this.name = name;
    this.modelName = modelName;
    this.derivativeModel = derivativeModel;
    this.sellerSku = sellerSku;
    this.brand = brand;
    this.manufacturer = manufacturer;
    this.manufacturedOn = manufacturedOn;
    this.manufactureDatePrecision = manufactureDatePrecision;
    this.attributeValuesJson = attributeValuesJson;
    this.noticeValuesJson = noticeValuesJson;
    this.qualityAssurance = qualityAssurance;
    this.descriptionDocJson = descriptionDocJson;
    this.certificationType = certificationType;
    this.certificationNumber = certificationNumber;
  }

  public Long getId() {
    return id;
  }

  public void setId(Long id) {
    this.id = id;
  }

  public long getSellerId() {
    return sellerId;
  }

  public long getCategoryId() {
    return categoryId;
  }

  public String getName() {
    return name;
  }

  public String getModelName() {
    return modelName;
  }

  public String getDerivativeModel() {
    return derivativeModel;
  }

  public String getSellerSku() {
    return sellerSku;
  }

  public String getBrand() {
    return brand;
  }

  public String getManufacturer() {
    return manufacturer;
  }

  public LocalDate getManufacturedOn() {
    return manufacturedOn;
  }

  public String getManufactureDatePrecision() {
    return manufactureDatePrecision;
  }

  public String getAttributeValuesJson() {
    return attributeValuesJson;
  }

  public String getNoticeValuesJson() {
    return noticeValuesJson;
  }

  public String getQualityAssurance() {
    return qualityAssurance;
  }

  public String getDescriptionDocJson() {
    return descriptionDocJson;
  }

  public String getCertificationType() {
    return certificationType;
  }

  public String getCertificationNumber() {
    return certificationNumber;
  }
}
