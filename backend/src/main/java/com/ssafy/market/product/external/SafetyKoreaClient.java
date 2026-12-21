package com.ssafy.market.product.external;

public interface SafetyKoreaClient {

  SafetyKoreaApiResult fetchCertificationDetail(String certNum);

  SafetyKoreaApiResult fetchDomesticRecalls(String conditionKey, String conditionValue);

  SafetyKoreaApiResult fetchForeignRecalls(String conditionKey, String conditionValue);
}
