package com.ssafy.market.order.service;

import com.ssafy.market.order.domain.ProductCheckSnapshot;
import com.ssafy.market.order.domain.ProductLockTarget;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ProductRestrictionChecker {

  private static final String KIND_CERTIFICATION = "CERTIFICATION";
  private static final String KIND_RECALL = "RECALL";

  private static final String STATUS_SUCCESS = "SUCCESS";
  private static final String STATUS_EMPTY = "EMPTY";
  private static final String STATUS_UNSUPPORTED = "UNSUPPORTED";
  private static final String STATUS_ERROR = "ERROR";

  private static final String MATCH_MATCH = "MATCH";
  private static final String MATCH_MISMATCH = "MISMATCH";

  public boolean isRestricted(ProductLockTarget product, List<ProductCheckSnapshot> checks) {
    if (product == null || checks == null) {
      return true;
    }
    if (product.allowCertEmpty() == null
        || product.allowUnsupported() == null
        || product.matchRequired() == null) {
      return true;
    }

    ProductCheckSnapshot certification = null;
    ProductCheckSnapshot recall = null;
    for (ProductCheckSnapshot check : checks) {
      if (KIND_CERTIFICATION.equals(check.checkKind())) {
        certification = check;
      } else if (KIND_RECALL.equals(check.checkKind())) {
        recall = check;
      }
    }

    if (certification == null || recall == null) {
      return true;
    }

    if (isRecallRestricted(recall)) {
      return true;
    }

    return isCertificationRestricted(product, certification);
  }

  private boolean isRecallRestricted(ProductCheckSnapshot recall) {
    String status = recall.resultStatus();
    if (!STATUS_SUCCESS.equals(status) && !STATUS_EMPTY.equals(status)) {
      return true;
    }
    return !Boolean.FALSE.equals(recall.restrictionFound());
  }

  private boolean isCertificationRestricted(
      ProductLockTarget product, ProductCheckSnapshot certification) {
    if (Boolean.TRUE.equals(certification.restrictionFound())) {
      return true;
    }
    String status = certification.resultStatus();
    if (STATUS_ERROR.equals(status)) {
      return true;
    }
    if (MATCH_MISMATCH.equals(certification.matchStatus())) {
      return true;
    }
    if (STATUS_EMPTY.equals(status)) {
      return !Boolean.TRUE.equals(product.allowCertEmpty());
    }
    if (STATUS_UNSUPPORTED.equals(status)) {
      return !Boolean.TRUE.equals(product.allowUnsupported());
    }
    if (STATUS_SUCCESS.equals(status)) {
      if (Boolean.TRUE.equals(product.matchRequired())
          && !MATCH_MATCH.equals(certification.matchStatus())) {
        return true;
      }
      return false;
    }
    return true;
  }
}
