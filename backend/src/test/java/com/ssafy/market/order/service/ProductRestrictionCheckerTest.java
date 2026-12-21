package com.ssafy.market.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.order.domain.ProductCheckSnapshot;
import com.ssafy.market.order.domain.ProductLockTarget;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductRestrictionCheckerTest {

  private final ProductRestrictionChecker checker = new ProductRestrictionChecker();

  @Test
  void allowsProductWhenCertificationMatchedAndRecallClean() {
    ProductLockTarget product =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", false, false, true);
    List<ProductCheckSnapshot> checks =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "SUCCESS", "MATCH", false),
            new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false));

    assertThat(checker.isRestricted(product, checks)).isFalse();
  }

  @Test
  void allowsProductWhenCertificationSuccessHasNullRestrictionAndRecallSuccessHasNoRestriction() {
    ProductLockTarget product =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", false, false, true);
    List<ProductCheckSnapshot> checks =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "SUCCESS", "MATCH", null),
            new ProductCheckSnapshot("RECALL", "SUCCESS", "NOT_APPLICABLE", false));

    assertThat(checker.isRestricted(product, checks)).isFalse();
  }

  @Test
  void blocksWhenCertificationIsErrorEvenIfRecallIsCleanEmpty() {
    ProductLockTarget product =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", true, true, false);
    List<ProductCheckSnapshot> checks =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "ERROR", "NOT_APPLICABLE", null),
            new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false));

    assertThat(checker.isRestricted(product, checks)).isTrue();
  }

  @Test
  void respectsPolicyFlagsForEmptyAndUnsupportedCertification() {
    ProductLockTarget strictPolicy =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", false, false, true);
    ProductLockTarget allowEmptyPolicy =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", true, false, true);
    ProductLockTarget allowUnsupportedPolicy =
        new ProductLockTarget(1L, 101L, "SUPPLIER_CONFORMITY", false, true, false);

    List<ProductCheckSnapshot> emptyCert =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "EMPTY", "NOT_APPLICABLE", false),
            new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false));
    List<ProductCheckSnapshot> unsupportedCert =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "UNSUPPORTED", "NOT_APPLICABLE", null),
            new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false));

    assertThat(checker.isRestricted(strictPolicy, emptyCert)).isTrue();
    assertThat(checker.isRestricted(allowEmptyPolicy, emptyCert)).isFalse();
    assertThat(checker.isRestricted(strictPolicy, unsupportedCert)).isTrue();
    assertThat(checker.isRestricted(allowUnsupportedPolicy, unsupportedCert)).isFalse();
  }

  @Test
  void blocksOnCertificationModelMismatchOrRequiredIndeterminate() {
    ProductLockTarget matchRequired =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", false, false, true);
    ProductLockTarget matchOptional =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", false, false, false);

    List<ProductCheckSnapshot> mismatch =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "SUCCESS", "MISMATCH", false),
            new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false));
    List<ProductCheckSnapshot> indeterminate =
        List.of(
            new ProductCheckSnapshot("CERTIFICATION", "SUCCESS", "INDETERMINATE", false),
            new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false));

    assertThat(checker.isRestricted(matchRequired, mismatch)).isTrue();
    assertThat(checker.isRestricted(matchOptional, mismatch)).isTrue();
    assertThat(checker.isRestricted(matchRequired, indeterminate)).isTrue();
    assertThat(checker.isRestricted(matchOptional, indeterminate)).isFalse();
  }

  @Test
  void blocksWhenRecallRestrictedOrErrorOrIndeterminateOrMissing() {
    ProductLockTarget product =
        new ProductLockTarget(1L, 101L, "SAFETY_CONFIRMATION", false, false, true);
    ProductCheckSnapshot validCert =
        new ProductCheckSnapshot("CERTIFICATION", "SUCCESS", "MATCH", false);

    assertThat(
            checker.isRestricted(
                product,
                List.of(validCert, new ProductCheckSnapshot("RECALL", "SUCCESS", "MATCH", true))))
        .isTrue();
    assertThat(
            checker.isRestricted(
                product,
                List.of(
                    validCert,
                    new ProductCheckSnapshot("RECALL", "SUCCESS", "INDETERMINATE", null))))
        .isTrue();
    assertThat(
            checker.isRestricted(
                product,
                List.of(
                    validCert,
                    new ProductCheckSnapshot("RECALL", "ERROR", "NOT_APPLICABLE", null))))
        .isTrue();
    assertThat(
            checker.isRestricted(
                product,
                List.of(
                    validCert,
                    new ProductCheckSnapshot("RECALL", "UNSUPPORTED", "NOT_APPLICABLE", null))))
        .isTrue();
    assertThat(checker.isRestricted(product, List.of(validCert))).isTrue();
  }
}
